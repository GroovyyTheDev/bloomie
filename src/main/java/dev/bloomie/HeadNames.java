package dev.bloomie;

import dev.bloomie.style.Colors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Colours the names above the heads of players. The game takes the colour from the team of a player and knows only 16 of
 * them, so this uses the nearest one. Folia has no teams.
 */
final class HeadNames {

    private static final String TEAM = "bloomie_";

    private final @Nullable Scoreboard board;

    HeadNames() {
        board = isFolia() ? null : Bukkit.getScoreboardManager().getMainScoreboard();
        clear(); // the world remembers teams, also those of a server that crashed
    }

    private static boolean isFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    void show(Player player, @Nullable NamedTextColor color) {
        if (board == null) return;
        Team now = board.getEntryTeam(player.getName());
        // a team of another plugin or of the server owner is there for a reason
        if (now != null && !now.getName().startsWith(TEAM)) return;
        String id = TEAM + color;
        if (now != null) {
            if (now.getName().equals(id)) return;
            now.removeEntry(player.getName());
        }
        if (color == null) return;
        Team team = board.getTeam(id);
        if (team == null) {
            team = board.registerNewTeam(id);
            team.color(color);
            // or players could see an invisible one by using the same colour
            team.setCanSeeFriendlyInvisibles(false);
        }
        team.addEntry(player.getName());
    }

    void clear() {
        if (board == null) return;
        for (Team team : List.copyOf(board.getTeams())) {
            if (team.getName().startsWith(TEAM)) team.unregister();
        }
    }

    /** The one of the 16 colours that is nearest to the middle of a name. */
    static @Nullable NamedTextColor color(Component name) {
        List<TextColor> colors = Colors.in(name);
        return colors.isEmpty() ? null : Colors.nearest(colors.get(colors.size() / 2), NamedTextColor.NAMES.values(), color -> color);
    }
}
