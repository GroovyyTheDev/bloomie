package dev.bloomie.bench;

import com.sun.management.ThreadMXBean;
import dev.bloomie.BloomiePlugin;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;

/**
 * {@code /bloomiebench <player>} sends messages as that player and prints what they cost, from the chat event to the packets.
 * It measures whatever chat plugins are installed, so run it with and without Bloomie to see the difference.
 */
public final class BloomieBench extends JavaPlugin {

    private static final String SHORT = "anyone up for the arena?";
    private static final String LONG = "just finished the bridge over the river, come and look at it when you are online, "
            + "bring lanterns!";
    private static final int WARM_UP = 3000;
    private static final int COUNT = 2000;
    /** Messages in one tick, so the server can send them and keeps its connections. */
    private static final int AT_ONCE = 50;

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {
        Player player = args.length == 0 ? null : Bukkit.getPlayerExact(args[0]);
        if (player == null) return false;
        measure(player, "message of " + SHORT.length() + " letters", () -> player.chat(SHORT), () ->
                measure(player, "message of " + LONG.length() + " letters", () -> player.chat(LONG), () -> {
                    if (getServer().getPluginManager().getPlugin("Bloomie") instanceof BloomiePlugin bloomie) {
                        measure(player, "placeholder", () -> bloomie.wardrobe().name(player, false), () ->
                                measure(player, "look at one player", () -> bloomie.wardrobe().update(player),
                                        () -> measure(player, "open the menu", () -> player.performCommand("chatcolor"),
                                                () -> getLogger().info("done"))));
                    } else {
                        getLogger().info("done");
                    }
                }));
        return true;
    }

    private void measure(Player player, String name, Runnable run, Runnable then) {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[] nanos = new long[COUNT];
        long[] allocated = {0};
        int[] done = {0};
        player.getScheduler().runAtFixedRate(this, task -> {
            for (int i = 0; i < AT_ONCE; i++, done[0]++) {
                long bytes = threads.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                run.run();
                long time = System.nanoTime() - start;
                if (done[0] < WARM_UP) continue;
                nanos[done[0] - WARM_UP] = time;
                allocated[0] += threads.getCurrentThreadAllocatedBytes() - bytes;
            }
            if (done[0] < WARM_UP + COUNT) return;
            task.cancel();
            Arrays.sort(nanos);
            getLogger().info(String.format(Locale.ROOT, "%s: median %.2f us, 99%% below %.2f us, %.1f KB of memory",
                    name, nanos[COUNT / 2] / 1e3, nanos[COUNT * 99 / 100] / 1e3, allocated[0] / 1024.0 / COUNT));
            then.run();
        }, null, 1, 1);
    }
}
