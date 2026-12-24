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

/** The settings of config.yml together with the styles of styles.yml. A reload makes a new one. */
public final class Config {

    /** The styles of everyone with a permission. An empty permission is everyone. */
    private record Group(String permission, Map<Kind, Style> styles) {
    }

    public final boolean needPermission;
    public final boolean nameInChat;
    public final boolean nameInTab;
    final boolean nameOverHead;
    final @Nullable Database.Login database;
    public final String giveCommand;
    public final String takeCommand;
    private final Map<String, Style> styles;
    private final List<Group> groups = new ArrayList<>();

    /** @param problems gets a line for everything that is wrong */
    Config(YamlConfiguration file, Map<String, Style> styles, List<String> problems) {
        this.styles = styles;
        needPermission = file.getBoolean("need-permission", true);
        nameInChat = file.getBoolean("names.chat", true);
        nameInTab = file.getBoolean("names.tab", true);
        nameOverHead = file.getBoolean("names.head", true);
        database = Database.Login.read(file.getConfigurationSection("database"));
        giveCommand = file.getString("commands.give", "");
        takeCommand = file.getString("commands.take", "");

        ConfigurationSection named = file.getConfigurationSection("groups");
        if (named != null) {
            for (String name : named.getKeys(false)) {
                readGroup("groups." + name, "bloomie.group." + name, file, problems);
            }
        }
        readGroup("default", "", file, problems);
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

    public boolean mayUse(Player player, Kind kind, Style style) {
        return !needPermission || player.hasPermission(style.permission(kind)) || player.hasPermission(kind.all);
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
