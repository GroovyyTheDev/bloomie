package dev.bloomie;

import dev.bloomie.style.Painter;
import dev.bloomie.style.Style;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;

/**
 * Colours messages that another plugin takes out of the chat and sends by itself. They leave the server as ordinary texts,
 * so this looks for what a player just wrote in the texts on their way out. Other plugins only ever see plain messages.
 */
final class SentChat {

    /** Something a player wrote a moment ago, and who has seen it in colour. */
    private record Written(UUID player, List<String> names, String text, Style style, long until, Set<UUID> seen) {
    }

    private static final String HANDLER = "bloomie";
    private static final long REMEMBER_NANOS = 3_000_000_000L;

    private final BloomiePlugin plugin;
    private final List<Written> recent = new CopyOnWriteArrayList<>();
    /** Null if this server is built in another way. */
    private final @Nullable Server server;
    private volatile boolean failed;

    SentChat(BloomiePlugin plugin) {
        this.plugin = plugin;
        Server found = null;
        try {
            found = new Server();
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().warning("Messages stay without colours if another plugin sends them, because this server is not known: " + e);
        }
        server = found;
    }

    /** The inside of the server, which the API does not reach. */
    private static final class Server {
        private final Class<?> packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSystemChatPacket");
        private final Class<?> text = Class.forName("net.minecraft.network.chat.Component");
        private final Method content = packet.getMethod("content");
        private final Method overlay = packet.getMethod("overlay");
        private final Constructor<?> create = packet.getConstructor(text, boolean.class);
        private final Method read;
        private final Method write;

        private Server() throws ReflectiveOperationException {
            Class<?> adventure = Class.forName("io.papermc.paper.adventure.PaperAdventure");
            read = adventure.getMethod("asAdventure", text);
            write = adventure.getMethod("asVanilla", Component.class);
        }

        private static Channel channel(Player player) throws ReflectiveOperationException {
            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            Object listener = handle.getClass().getField("connection").get(handle);
            Object connection = listener.getClass().getField("connection").get(listener);
            return (Channel) connection.getClass().getField("channel").get(connection);
        }
    }

    void join(Player player) {
        if (server == null) return;
        UUID viewer = player.getUniqueId();
        try {
            ChannelPipeline pipeline = Server.channel(player).pipeline();
            pipeline.channel().eventLoop().execute(() -> {
                if (!pipeline.channel().isActive() || pipeline.get("packet_handler") == null) return;
                if (pipeline.get(HANDLER) != null) pipeline.remove(HANDLER);
                pipeline.addBefore("packet_handler", HANDLER, new ChannelDuplexHandler() {
                    @Override
                    public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) throws Exception {
                        super.write(context, recent.isEmpty() ? packet : paint(packet, viewer), promise);
                    }
                });
            });
        } catch (ReflectiveOperationException e) {
            fail(e);
        }
    }

    void leave(Player player) {
        if (server == null) return;
        try {
            ChannelPipeline pipeline = Server.channel(player).pipeline();
            pipeline.channel().eventLoop().execute(() -> {
                if (pipeline.get(HANDLER) != null) pipeline.remove(HANDLER);
            });
        } catch (ReflectiveOperationException e) {
            fail(e);
        }
    }

    /** Called before any plugin has the message. */
    void wrote(Player player, String text, Style style) {
        long now = System.nanoTime();
        if (server == null || text.isBlank()) return;
        recent.add(new Written(player.getUniqueId(), List.of(player.getName().toLowerCase(Locale.ROOT),
                plugin.wardrobe().plainName(player).toLowerCase(Locale.ROOT)), text.trim(), style, now + REMEMBER_NANOS, ConcurrentHashMap.newKeySet()));
    }

    /** The message went the usual way, so nobody else sends it. */
    void delivered(Player player) {
        recent.removeIf(one -> one.player.equals(player.getUniqueId()));
    }

    private Object paint(Object packet, UUID viewer) {
        if (!server.packet.isInstance(packet)) return packet;
        long now = System.nanoTime();
        recent.removeIf(one -> one.until - now < 0);
        if (recent.isEmpty()) return packet;
        try {
            if ((boolean) server.overlay.invoke(packet)) return packet; // above the hotbar
            Component line = (Component) server.read.invoke(null, server.content.invoke(packet));
            Component painted = paint(line, viewer);
            return painted == line ? packet : server.create.newInstance(server.write.invoke(null, painted), false);
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return packet;
        }
    }

    private Component paint(Component line, UUID viewer) {
        String plain = Painter.plain(line);
        String lower = plain.toLowerCase(Locale.ROOT);
        // the longest first, because a short one can be a part of it
        List<Written> candidates = recent.stream().sorted(Comparator.comparingInt(one -> -one.text.length())).toList();
        for (Written one : candidates) {
            if (one.seen.contains(viewer)) continue;
            int at = Painter.find(plain, one.text);
            if (at < 0 || one.names.stream().noneMatch(name -> lower.substring(0, Math.min(at, lower.length())).contains(name))) continue;
            one.seen.add(viewer);
            return Painter.paint(line, at, one.text.length(), one.style);
        }
        return line;
    }

    /** Chat goes on without colours, and the console hears about it once. */
    private void fail(Exception e) {
        if (failed) return;
        failed = true;
        plugin.getLogger().log(Level.WARNING, "A message that another plugin sent could not be coloured", e);
    }
}
