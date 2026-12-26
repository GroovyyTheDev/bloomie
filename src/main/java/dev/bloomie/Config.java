package dev.bloomie;

import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The settings of config.yml together with the styles of styles.yml. A reload makes a new one. */
public final class Config {

    /** The styles of everyone with a permission. An empty permission is everyone. */
    private record Group(String permission, Map<Kind, Style> styles) {
    }

    private static final Set<String> KINDS = Set.of("chat", "name");

    public final boolean needPermission;
    public final boolean nameInChat;
    public final boolean nameInTab;
    final boolean nameOverHead;
    final @Nullable Database.Login database;
    final boolean stats;
    public final String giveCommand;
    public final String takeCommand;
    private final Map<String, Style> styles;
    private final List<Group> groups = new ArrayList<>();

    /** @param problems gets a line for everything that is wrong */
    Config(YamlConfiguration file, Map<String, Style> styles, List<String> problems) {
        this.styles = styles;
        check(file, "", Set.of("need-permission", "names", "default", "groups", "database", "commands", "stats"), problems);
        check(file, "names", Set.of("chat", "tab", "head"), problems);
        check(file, "default", KINDS, problems);
        check(file, "database", Set.of("enabled", "host", "port", "name", "user", "password"), problems);
        check(file, "commands", Set.of("give", "take"), problems);
        needPermission = isOn(file, "need-permission", true, problems);
        nameInChat = isOn(file, "names.chat", true, problems);
        nameInTab = isOn(file, "names.tab", true, problems);
        nameOverHead = isOn(file, "names.head", true, problems);
        stats = isOn(file, "stats", true, problems);
        isOn(file, "database.enabled", false, problems);
        if (file.isSet("database.port") && !file.isInt("database.port")) problems.add("database.port has to be a number without quotes, not '" + file.get("database.port") + "'");
        database = Database.Login.read(file.getConfigurationSection("database"));
        giveCommand = command(file, "commands.give", "lp user <player> permission set <permission> true");
        takeCommand = command(file, "commands.take", "lp user <player> permission unset <permission>");

        ConfigurationSection named = file.getConfigurationSection("groups");
        if (file.isSet("groups") && named == null) check(file, "groups", KINDS, problems);
        if (named != null) {
            for (String name : named.getKeys(false)) {
                check(file, "groups." + name, KINDS, problems);
                readGroup("groups." + name, "bloomie.group." + name, file, problems);
            }
        }
        readGroup("default", "", file, problems);
    }

    /** Names what is misspelled or in the wrong place. */
    private static void check(YamlConfiguration file, String path, Set<String> known, List<String> problems) {
        ConfigurationSection section = path.isEmpty() ? file : file.getConfigurationSection(path);
        if (section == null) {
            if (file.isSet(path)) problems.add(path + ": this does nothing, its settings go on lines of their own below it");
            return;
        }
        for (String key : section.getKeys(false)) {
            if (!known.contains(key)) problems.add((path.isEmpty() ? "" : path + ": ") + "there is no setting called '" + key + "'");
        }
    }

    private static boolean isOn(YamlConfiguration file, String path, boolean otherwise, List<String> problems) {
        if (file.isSet(path) && !file.isBoolean(path)) problems.add(path + " has to be true or false without quotes, not '" + file.get(path) + "'");
        return file.getBoolean(path, otherwise);
    }

    private static String command(YamlConfiguration file, String path, String standard) {
        String command = file.getString(path, standard);
        return command.startsWith("/") ? command.substring(1) : command;
    }

    private void readGroup(String path, String permission, YamlConfiguration file, List<String> problems) {
        Map<Kind, Style> picked = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) {
            String id = file.getString(path + "." + kind.key, "none");
            if (id.isEmpty() || id.equalsIgnoreCase("none") || id.equals("false")) continue; // a bare off is false in YAML
            Style style = style(id);
            if (style == null || !style.fits(kind)) problems.add(path + "." + kind.key + ": there is no style called '" + id + "' for this");
            else picked.put(kind, style);
        }
        if (!picked.isEmpty()) groups.add(new Group(permission, picked));
    }

    public @Nullable Style style(String id) {
        return styles.get(id.toLowerCase(Locale.ROOT));
    }

    /** The styles for messages or names, in the order of the file. */
    public List<Style> styles(Kind kind) {
        return styles.values().stream().filter(style -> style.fits(kind)).toList();
    }

    public int size() {
        return styles.size();
    }

    /** A permission that is taken away from a player counts more than the one for all styles. */
    public boolean mayUse(Player player, Kind kind, Style style) {
        String permission = style.permission(kind);
        return !needPermission || player.hasPermission(permission) || !player.isPermissionSet(permission) && player.hasPermission(kind.all)
                || style.equals(standard(player, kind));
    }

    /** What a player has without picking something. */
    @Nullable Style standard(Player player, Kind kind) {
        for (Group group : groups) {
            Style style = group.styles.get(kind);
            if (style != null && (group.permission.isEmpty() || player.hasPermission(group.permission))) return style;
        }
        return null;
    }
}
