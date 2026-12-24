package dev.bloomie.command;

import dev.bloomie.BloomiePlugin;
import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import dev.bloomie.style.StyleReader;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** {@code /chatcolor} and {@code /namecolor}: a menu, a style, {@code off}, or colours to make a new style of. */
public final class StyleCommand implements TabExecutor {

    private final BloomiePlugin plugin;
    private final Kind kind;

    public StyleCommand(BloomiePlugin plugin, Kind kind) {
        this.plugin = plugin;
        this.kind = kind;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("bloomie.use")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        if (args.length == 0) {
            StyleMenu.open(plugin, player, plugin.menu(kind.key));
            return true;
        }

        String typed = String.join(" ", args).toLowerCase(Locale.ROOT);
        Style style = plugin.config().style(typed);
        if (typed.equals("off") || typed.equals("none")) {
            plugin.pick(player, kind, null);
        } else if (style != null && style.fits(kind)) {
            plugin.pick(player, kind, style);
        } else {
            Style custom = StyleReader.custom(typed);
            if (custom == null) plugin.messages().send(player, "unknown-style", "id", typed);
            else if (!player.hasPermission(kind.custom)) plugin.messages().send(player, "no-custom");
            else plugin.wear(player, kind, custom);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("bloomie.use")) return List.of();
        List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.add("off");
            for (Style style : plugin.config().styles(kind)) {
                if (plugin.config().mayUse(player, kind, style)) options.add(style.id());
            }
        }
        if (player.hasPermission(kind.custom)) {
            if (args.length == 1) options.add("#ff7aa8");
            else options.addAll(List.of("#7cc7ff", "bold", "italic", "underlined", "strikethrough"));
            options.addAll(NamedTextColor.NAMES.keys());
        }
        return StringUtil.copyPartialMatches(args[args.length - 1], options.stream().distinct().toList(), new ArrayList<>());
    }
}
