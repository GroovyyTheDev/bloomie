package dev.bloomie.command;

import dev.bloomie.BloomiePlugin;
import dev.bloomie.menu.Layout;
import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import dev.bloomie.style.StyleReader;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandException;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** {@code /bloomie create|give|take|reset|menu|reload}, for admins, ranks and crates. */
public final class BloomieCommand implements TabExecutor {

    /** More would fill the whole chat. */
    private static final int MOST_PROBLEMS = 8;
    private static final List<String> LOOKS = Stream.concat(Stream.of("#ff7aa8", "#7cc7ff", "rainbow", "bold", "italic", "underlined",
            "strikethrough", "glow", "repeat", "random"), NamedTextColor.NAMES.keys().stream()).toList();

    private final BloomiePlugin plugin;

    public BloomieCommand(BloomiePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        switch (args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> create(sender, args);
            case "give" -> change(sender, args, true);
            case "take" -> change(sender, args, false);
            case "reset" -> reset(sender, args);
            case "menu" -> menu(sender, args);
            case "reload" -> reload(sender);
            default -> help(sender);
        }
        return true;
    }

    private void reload(CommandSender sender) {
        if (!plugin.reload()) {
            plugin.messages().send(sender, "reload-failed");
        } else if (plugin.problems().isEmpty()) {
            plugin.messages().send(sender, "reloaded", "count", plugin.config().size());
        } else {
            plugin.messages().send(sender, "reloaded-with-problems", "count", plugin.config().size(),
                    "problems", plugin.problems().size(), "problem", plugin.problems().getFirst());
        }
        list(sender, plugin.problems());
    }

    private void list(CommandSender sender, List<String> problems) {
        problems.stream().limit(MOST_PROBLEMS).forEach(problem -> plugin.messages().line(sender, "problem", "problem", problem));
        if (problems.size() > MOST_PROBLEMS) plugin.messages().line(sender, "more-problems", "count", problems.size() - MOST_PROBLEMS);
    }

    private void create(CommandSender sender, String[] args) {
        if (args.length < 3) {
            help(sender);
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        String line = StyleReader.line(id, Arrays.asList(args).subList(2, args.length));
        if (!StyleReader.isName(id)) {
            plugin.messages().send(sender, "wrong-name", "id", args[1]);
        } else if (plugin.config().style(id) != null) {
            plugin.messages().send(sender, "style-exists", "id", id);
        } else if (line == null) {
            plugin.messages().send(sender, "wrong-colors");
        } else if (!plugin.addStyle(id, line)) {
            plugin.messages().send(sender, "not-created");
        } else if (!plugin.reload()) {
            plugin.messages().send(sender, "reload-failed");
            list(sender, plugin.problems());
        } else {
            Style style = plugin.config().style(id);
            if (style != null) plugin.messages().send(sender, "created", "id", id, "style", style.title());
        }
    }

    private void help(CommandSender sender) {
        line(sender, "Bloomie", plugin.getPluginMeta().getVersion());
        line(sender, "/chatcolor, /namecolor", "open the menu");
        line(sender, "/bloomie create <name> <colours>", "make a style, for example sunset #ff512f #ffd200 bold");
        line(sender, "/bloomie give <player> <chat|name> <style>", "give someone the permission for a style");
        line(sender, "/bloomie take <player> <chat|name> <style>", "take it away again");
        line(sender, "/bloomie reset <player>", "remove the colours someone picked");
        line(sender, "/bloomie menu <menu> [player]", "open a menu");
        line(sender, "/bloomie reload", "read the files again");
        if (plugin.config().needPermission && sender instanceof Player && sender.hasPermission(Kind.CHAT.all)) {
            line(sender, "You", "have every style, other players need a permission for each");
        }
    }

    private void line(CommandSender to, String name, String value) {
        to.sendMessage(plugin.messages().parse("<gray><name>: <white><value>", "name", name, "value", value));
    }

    private void change(CommandSender sender, String[] args, boolean give) {
        if (args.length < 4 || !args[2].equalsIgnoreCase("chat") && !args[2].equalsIgnoreCase("name")) {
            help(sender);
            return;
        }
        // the name becomes part of a console command, so it has to be a real one
        OfflinePlayer online = Bukkit.getPlayerExact(args[1]);
        OfflinePlayer known = online != null ? online : Bukkit.getOfflinePlayerIfCached(args[1]);
        String player = known == null ? null : known.getName();
        if (player == null) {
            plugin.messages().send(sender, "player-not-found", "player", args[1]);
            return;
        }
        Kind kind = Kind.valueOf(args[2].toUpperCase(Locale.ROOT));
        Style style = plugin.config().style(args[3]);
        if (style == null || !style.fits(kind)) {
            plugin.messages().send(sender, "unknown-style", "id", args[3]);
            return;
        }
        String command = (give ? plugin.config().giveCommand : plugin.config().takeCommand)
                .replace("<player>", player).replace("<permission>", style.permission(kind));
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> plugin.messages().send(sender,
                !run(command) ? "no-command" : give ? "gave" : "took", "player", player, "style", style.title(),
                "command", command.isBlank() ? "-" : command));
    }

    private boolean run(String command) {
        if (command.isBlank() || Bukkit.getCommandMap().getCommand(command.split(" ")[0]) == null) return false;
        try {
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        } catch (CommandException e) {
            plugin.getLogger().warning("'" + command + "' does not work: " + e.getMessage());
            return false;
        }
    }

    private void reset(CommandSender sender, String[] args) {
        if (args.length < 2) {
            help(sender);
            return;
        }
        Player player = online(sender, args[1]);
        if (player == null) return;
        player.getScheduler().execute(plugin, () -> plugin.wardrobe().reset(player), null, 1);
        plugin.messages().send(sender, "reset", "player", player.getName());
    }

    /** Null if they are not on the server, and then the sender knows. */
    private @Nullable Player online(CommandSender sender, String name) {
        Player player = Bukkit.getPlayerExact(name);
        if (player == null) {
            plugin.messages().send(sender, Bukkit.getOfflinePlayerIfCached(name) == null ? "player-not-found" : "player-away", "player", name);
        }
        return player;
    }

    private void menu(CommandSender sender, String[] args) {
        Layout menu = args.length < 2 ? null : plugin.menu(args[1]);
        if (args.length < 2) {
            help(sender);
        } else if (menu == null) {
            plugin.messages().send(sender, "no-menu", "id", args[1]);
        } else if (args.length < 3 && !(sender instanceof Player)) {
            plugin.messages().send(sender, "players-only");
        } else {
            Player player = args.length < 3 ? (Player) sender : online(sender, args[2]);
            if (player != null) player.getScheduler().execute(plugin, () -> StyleMenu.open(plugin, player, menu), null, 1);
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        String first = args[0].toLowerCase(Locale.ROOT);
        boolean change = first.equals("give") || first.equals("take");
        List<String> options = List.of();
        if (args.length == 1) {
            options = List.of("create", "give", "take", "reset", "menu", "reload");
        } else if (first.equals("create")) {
            if (args.length > 2) options = LOOKS;
        } else if (first.equals("menu")) {
            if (args.length == 2) options = plugin.menus();
            else if (args.length == 3) options = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        } else if (args.length == 2 && (change || first.equals("reset"))) {
            options = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        } else if (args.length == 3 && change) {
            options = List.of("chat", "name");
        } else if (args.length == 4 && change) {
            Kind kind = args[2].equalsIgnoreCase("name") ? Kind.NAME : Kind.CHAT;
            options = plugin.config().styles(kind).stream().map(Style::id).toList();
        }
        return StringUtil.copyPartialMatches(args[args.length - 1], options, new ArrayList<>());
    }
}
