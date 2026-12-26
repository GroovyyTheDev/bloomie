package dev.bloomie;

import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Colors;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Painter;
import dev.bloomie.style.Style;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatCommandDecorateEvent;
import io.papermc.paper.event.player.AsyncChatDecorateEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

/** Colours messages, and passes on what else happens to players. */
final class BloomieListener implements Listener {

    /** What players may write themselves: how text looks, and nothing that clicks, hovers or reads the server. */
    private static final MiniMessage SAFE = MiniMessage.builder().tags(TagResolver.resolver(StandardTags.color(),
            StandardTags.decorations(), StandardTags.gradient(), StandardTags.rainbow(), StandardTags.reset())).build();

    private final BloomiePlugin plugin;
    private final SentChat sent;

    BloomieListener(BloomiePlugin plugin, SentChat sent) {
        this.plugin = plugin;
        this.sent = sent;
    }

    /** The first thing that happens to a message, before a chat plugin can take it away. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWrite(AsyncChatDecorateEvent event) {
        if (event instanceof AsyncChatCommandDecorateEvent || event.player() == null) return;
        Style style = plugin.wardrobe().worn(event.player(), Kind.CHAT);
        if (style == null || wroteCodes(event.player(), event.originalMessage())) return;
        sent.wrote(event.player(), Painter.plain(event.originalMessage()), style);
    }

    /** Early, so plugins that format messages find the right name. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beforeChat(AsyncChatEvent event) {
        plugin.wardrobe().keepName(event.getPlayer());
    }

    /** Late, so other plugins have changed the text already. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        // once more, because Essentials may have been later than beforeChat
        plugin.wardrobe().keepName(event.getPlayer());
        Component message = event.message();
        Component written = plugin.wardrobe().mayWriteCodes(event.getPlayer()) ? readCodes(message) : null;
        if (written != null) {
            event.message(written);
            return;
        }
        Style style = plugin.wardrobe().worn(event.getPlayer(), Kind.CHAT);
        if (style != null) event.message(style.paint(message));
    }

    /** After every plugin, because some write the message into their format before it has its colours. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterChat(AsyncChatEvent event) {
        if (event.viewers().stream().anyMatch(viewer -> viewer instanceof Player)) sent.delivered(event.getPlayer());
        Style style = plugin.wardrobe().worn(event.getPlayer(), Kind.CHAT);
        ChatRenderer format = event.renderer();
        if (style == null || format instanceof ChatRenderer.Default || wroteCodes(event.getPlayer(), event.originalMessage())) return;
        if (format instanceof ChatRenderer.ViewerUnaware same) {
            event.renderer(ChatRenderer.viewerUnaware((player, name, text) -> paint(same.render(player, name, text), event, style)));
        } else {
            event.renderer((player, name, text, viewer) -> paint(format.render(player, name, text, viewer), event, style));
        }
    }

    private boolean wroteCodes(Player player, Component message) {
        return plugin.wardrobe().mayWriteCodes(player) && readCodes(message) != null;
    }

    private static Component paint(Component line, AsyncChatEvent event, Style style) {
        // the format took the message with its colours
        if (!Colors.in(event.message()).isEmpty() && line.contains(event.message(), Component.EQUALS)) return line;
        String plain = Painter.plain(line);
        String message = Painter.plain(event.originalMessage()).trim();
        int at = Painter.find(plain, message);
        if (at < 0 && style.look() instanceof Colors) { // a filter changed it
            message = Painter.plain(event.message()).trim();
            at = Painter.find(plain, message);
        }
        return at < 0 ? line : Painter.paint(line, at, message.length(), style);
    }

    /** The message with the codes in it turned into colours, or null if it has none. */
    static @Nullable Component readCodes(Component message) {
        if (!(message instanceof TextComponent text) || !text.children().isEmpty()) return null;
        String content = text.content();
        if (content.indexOf('&') < 0 && content.indexOf('<') < 0 && content.indexOf('#') < 0) return null;
        Component read = SAFE.deserialize(Text.toMiniMessage(content));
        String left = PlainTextComponentSerializer.plainText().serialize(read);
        return left.equals(content) || left.isBlank() ? null : read;
    }

    /** Late, so a nickname plugin has set the name already. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        plugin.wardrobe().join(event.getPlayer());
        sent.join(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.wardrobe().quit(event.getPlayer());
        plugin.clicking().remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof StyleMenu menu)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == event.getInventory()) menu.click(event.getSlot(), event.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof StyleMenu) event.setCancelled(true);
    }
}
