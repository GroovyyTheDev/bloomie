package dev.bloomie;

import dev.bloomie.command.BloomieCommand;
import dev.bloomie.command.StyleCommand;
import dev.bloomie.hooks.Placeholders;
import dev.bloomie.menu.Layout;
import dev.bloomie.menu.ReadyItems;
import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import dev.bloomie.style.StyleReader;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.error.MarkedYAMLException;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Bloomie: colours for messages and names. */
public class BloomiePlugin extends JavaPlugin {

    private volatile Config config;
    private volatile Map<String, Layout> menus = Map.of();
    private volatile ReadyItems readyItems = new ReadyItems();
    private Messages messages;
    private Wardrobe wardrobe;
    private SentChat sent;
    private final Set<UUID> clicking = ConcurrentHashMap.newKeySet();
    /** What was wrong in the files when they were last read. */
    private List<String> problems = List.of();

    @Override
    public void onEnable() {
        messages = new Messages(this);
        wardrobe = new Wardrobe(this);
        if (!reload()) {
            getLogger().severe("Bloomie is not starting. Fix the file and restart the server.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        sent = new SentChat(this);
        register("chatcolor", new StyleCommand(this, Kind.CHAT));
        register("namecolor", new StyleCommand(this, Kind.NAME));
        register("bloomie", new BloomieCommand(this));
        getServer().getPluginManager().registerEvents(new BloomieListener(this, sent), this);
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders(this).register();
        Bukkit.getOnlinePlayers().forEach(wardrobe::join);
        Bukkit.getOnlinePlayers().forEach(sent::join);
        new Stats(this, () -> config.stats, this::uses).start();
    }

    /** For the statistics. */
    private List<String> uses() {
        List<String> uses = new ArrayList<>();
        for (String plugin : List.of("PlaceholderAPI", "LuckPerms", "Essentials")) {
            if (getServer().getPluginManager().isPluginEnabled(plugin)) uses.add(plugin.toLowerCase(Locale.ROOT));
        }
        if (config.database != null) uses.add("database");
        if (!config.needPermission) uses.add("no-permissions");
        if (menus.size() > Kind.values().length) uses.add("own-menus");
        return uses;
    }

    private void register(String name, TabExecutor executor) {
        PluginCommand command = getCommand(name);
        if (command == null) throw new IllegalStateException("plugin.yml has no command " + name);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    @Override
    public void onDisable() {
        // nobody would stop them from taking the items any more
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (Bukkit.isOwnedByCurrentRegion(player) && StyleMenu.isOpen(player)) player.closeInventory();
        }
        if (sent != null) Bukkit.getOnlinePlayers().forEach(sent::leave);
        if (wardrobe != null) wardrobe.clear();
    }

    /**
     * Reads the files. What players wear follows within a second.
     *
     * @return false if one of them is not valid YAML. Nothing changes then, and {@link #problems} says where the mistake is.
     */
    public boolean reload() {
        problems = new ArrayList<>();
        YamlConfiguration newConfig = read("config.yml");
        YamlConfiguration newStyles = read("styles.yml");
        YamlConfiguration newMessages = read("messages.yml");
        Map<String, YamlConfiguration> newMenus = readMenus();
        if (newConfig == null || newStyles == null || newMessages == null || newMenus == null) return false;

        List<String> found = new ArrayList<>();
        Map<String, Style> styles = new StyleReader(found).read(newStyles);
        report("styles.yml", found);
        config = new Config(newConfig, styles, found);
        report("config.yml", found);
        Map<String, Layout> layouts = new TreeMap<>();
        newMenus.forEach((name, yaml) -> {
            Layout layout = Layout.read(yaml, name.equals(Kind.NAME.key) ? Kind.NAME : Kind.CHAT, config, found);
            for (String other : layout.opens()) {
                if (!newMenus.containsKey(other.toLowerCase(Locale.ROOT))) found.add("there is no menu called '" + other + "' for [menu]");
            }
            layouts.put(name, layout);
            report(file(name), found);
        });
        menus = layouts;
        messages.use(newMessages);
        readyItems = new ReadyItems();
        wardrobe.use(config.database);
        return true;
    }

    /**
     * Adds a line to styles.yml. Everything else in the file stays as it was written.
     *
     * @return false if that is not possible, which the console explains
     */
    public synchronized boolean addStyle(String id, String line) {
        try {
            Path file = getDataPath().resolve("styles.yml").toRealPath(); // it can be a link
            String text = Files.readString(file);
            String more = text + (text.isEmpty() || text.endsWith("\n") ? "" : "\n") + line + "\n";
            YamlConfiguration before = new YamlConfiguration();
            before.loadFromString(text);
            YamlConfiguration after = new YamlConfiguration();
            after.loadFromString(more);
            if (before.getKeys(false).stream().anyMatch(id::equalsIgnoreCase) || !after.getKeys(false).contains(id)) {
                getLogger().severe("styles.yml is as it was. It already has a style called " + id + ", so use /bloomie reload.");
                return false;
            }
            // all or nothing, so a full disk does not leave half a file
            Path half = file.resolveSibling("styles.yml.tmp");
            Files.writeString(half, more);
            Files.move(half, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            getLogger().severe("styles.yml could not be written, and is as it was: " + e);
        } catch (InvalidConfigurationException e) {
            getLogger().severe("styles.yml has a mistake, so nothing was added. /bloomie reload says where it is.");
        }
        return false;
    }

    private static String file(String menu) {
        return "menus/" + menu + ".yml";
    }

    /** Null if one of them cannot be read. */
    private @Nullable Map<String, YamlConfiguration> readMenus() {
        Map<String, YamlConfiguration> read = new TreeMap<>();
        // these two are always there
        for (Kind kind : Kind.values()) read.put(kind.key, read(file(kind.key)));
        String[] files = new File(getDataFolder(), "menus").list((folder, name) -> name.endsWith(".yml"));
        for (String file : files == null ? new String[0] : files) {
            String name = file.substring(0, file.length() - ".yml".length()).toLowerCase(Locale.ROOT);
            if (!read.containsKey(name)) read.put(name, read("menus/" + file));
        }
        return read.containsValue(null) ? null : read;
    }

    private void report(String file, List<String> found) {
        found.stream().distinct().map(problem -> file + ": " + problem).forEach(problem -> {
            getLogger().warning(problem);
            problems.add(problem);
        });
        found.clear();
    }

    private @Nullable YamlConfiguration read(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResource(name, false);
        YamlConfiguration yaml = new YamlConfiguration();
        int before = problems.size();
        try {
            List<String> found = new ArrayList<>();
            StyleReader.findUnquoted(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), found);
            report(name, found);
            yaml.load(file);
            return yaml;
        } catch (IOException e) {
            broken(name + " cannot be read: " + e);
        } catch (InvalidConfigurationException e) {
            if (problems.size() > before) {
                getLogger().severe(name + " cannot be read, because colours need quotes");
            } else if (e.getCause() instanceof MarkedYAMLException mistake && mistake.getProblemMark() != null) {
                broken(name + " cannot be read: " + mistake.getProblem() + ". The mistake is in line " + (mistake.getProblemMark().getLine() + 1)
                        + " or just above, often a missing quote or wrong spaces");
            } else {
                broken(name + " cannot be read. Texts and colours with a # in them need quotes");
            }
        }
        return null;
    }

    private void broken(String problem) {
        getLogger().severe(problem);
        problems.add(problem);
    }

    /** The settings in use. A reload replaces them, so take them once and use that for everything that belongs together. */
    public Config config() {
        return config;
    }

    /** A menu by the name of its file, or null. */
    public @Nullable Layout menu(String name) {
        return menus.get(name.toLowerCase(Locale.ROOT));
    }

    public ReadyItems readyItems() {
        return readyItems;
    }

    public List<String> menus() {
        return List.copyOf(menus.keySet());
    }

    public List<String> problems() {
        return problems;
    }

    /** Players whose click in a menu is not finished yet. */
    public Set<UUID> clicking() {
        return clicking;
    }

    public Messages messages() {
        return messages;
    }

    public Wardrobe wardrobe() {
        return wardrobe;
    }

    /** Uses a style if the player has it, and tells them. */
    public void pick(Player player, Kind kind, @Nullable Style style) {
        if (style == null) {
            wardrobe.pick(player, kind, null);
            messages.send(player, kind.key + ".off");
        } else if (!config.mayUse(player, kind, style)) {
            messages.send(player, kind.key + ".locked", "style", style.title());
        } else {
            wear(player, kind, style);
        }
    }

    /** Uses a style without looking whether the player has it. */
    public void wear(Player player, Kind kind, Style style) {
        wardrobe.pick(player, kind, style);
        messages.send(player, kind.key + ".picked",
                "style", kind == Kind.NAME ? style.paint(wardrobe.plainName(player)) : style.title());
    }
}
