package dev.bloomie;

import dev.bloomie.command.BloomieCommand;
import dev.bloomie.command.StyleCommand;
import dev.bloomie.hooks.Placeholders;
import dev.bloomie.menu.Layout;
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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Bloomie: colours for messages and names. This class starts the parts and hands them to each other. */
public class BloomiePlugin extends JavaPlugin {

    private volatile Config config;
    private volatile Map<String, Layout> menus = Map.of();
    private Messages messages;
    private Wardrobe wardrobe;
    private SentChat sent;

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
     * @return false if one of them is not valid YAML. Nothing changes then, and the console says where the mistake is.
     */
    public boolean reload() {
        YamlConfiguration newConfig = read("config.yml");
        YamlConfiguration newStyles = read("styles.yml");
        YamlConfiguration newMessages = read("messages.yml");
        Map<String, YamlConfiguration> newMenus = readMenus();
        if (newConfig == null || newStyles == null || newMessages == null || newMenus == null) return false;

        List<String> problems = new ArrayList<>();
        StyleReader reader = new StyleReader(problems);
        Map<String, Style> styles = reader.read(newStyles);
        findUnquoted("styles.yml", problems);
        report("styles.yml", problems);
        config = new Config(newConfig, styles, problems);
        report("config.yml", problems);
        Map<String, Layout> layouts = new TreeMap<>();
        newMenus.forEach((name, yaml) -> {
            layouts.put(name, Layout.read(yaml, name.equals(Kind.NAME.key) ? Kind.NAME : Kind.CHAT, config, problems));
            findUnquoted(file(name), problems);
            report(file(name), problems);
        });
        menus = layouts;
        messages.use(newMessages);
        wardrobe.use(config.database);
        return true;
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

    private void findUnquoted(String name, List<String> problems) {
        try {
            StyleReader.findUnquoted(Files.readString(getDataPath().resolve(name)), problems);
        } catch (IOException e) {
            getLogger().warning(name + " could not be checked for missing quotes: " + e.getMessage());
        }
    }

    private void report(String file, List<String> problems) {
        problems.stream().distinct().forEach(problem -> getLogger().warning(file + ": " + problem));
        problems.clear();
    }

    private @Nullable YamlConfiguration read(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResource(name, false);
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
            return yaml;
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe(name + " cannot be read: " + e.getMessage());
            return null;
        }
    }

    /** The settings in use. A reload replaces them, so take them once and use that for everything that belongs together. */
    public Config config() {
        return config;
    }

    /** A menu by the name of its file, or null. */
    public @Nullable Layout menu(String name) {
        return menus.get(name.toLowerCase(Locale.ROOT));
    }

    public List<String> menus() {
        return List.copyOf(menus.keySet());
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
