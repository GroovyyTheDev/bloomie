package dev.bloomie.hooks;

import dev.bloomie.BloomiePlugin;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Painter;
import dev.bloomie.style.Style;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * PlaceholderAPI values: %bloomie_name%, %bloomie_name_mini% and %bloomie_name_color%, %bloomie_chat_color% and
 * %bloomie_chat_color_mini% for the front of a message, and for menus %bloomie_chat_style%, %bloomie_chat_has_[style]%
 * and %bloomie_chat_preview_[style]%, and the same with name instead of chat.
 */
public final class Placeholders extends PlaceholderExpansion {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final BloomiePlugin plugin;

    public Placeholders(BloomiePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "bloomie";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Groovified";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    /** PlaceholderAPI forgets the values when this plugin is turned off. */
    @Override
    public @NotNull String getRequiredPlugin() {
        return plugin.getName();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onPlaceholderRequest(@Nullable Player player, @NotNull String request) {
        if (player == null) return "";
        if (request.equals("name")) return plugin.wardrobe().name(player, false);
        if (request.equals("name_mini")) return plugin.wardrobe().name(player, true);
        if (request.equals("name_color")) return plugin.wardrobe().nameColor(player);
        if (request.equals("chat_color")) return chatColor(player, false);
        if (request.equals("chat_color_mini")) return chatColor(player, true);
        for (Kind kind : Kind.values()) {
            if (request.startsWith(kind.key + "_")) return value(player, kind, request.substring(kind.key.length() + 1));
        }
        return null;
    }

    /** How a message starts. The rest of a gradient comes by itself when the message is sent. */
    private String chatColor(Player player, boolean miniMessage) {
        Style worn = plugin.wardrobe().worn(player, Kind.CHAT);
        if (worn == null) return "";
        var look = Painter.first(worn);
        StringBuilder codes = new StringBuilder();
        if (look.color() != null) codes.append(miniMessage ? "<" : "&").append(look.color().asHexString()).append(miniMessage ? ">" : "");
        look.decorations().forEach((decoration, state) -> {
            if (state != TextDecoration.State.TRUE) return;
            if (miniMessage) codes.append('<').append(decoration).append('>');
            else codes.append(switch (decoration) {
                case BOLD -> "&l";
                case ITALIC -> "&o";
                case UNDERLINED -> "&n";
                case STRIKETHROUGH -> "&m";
                case OBFUSCATED -> "&k";
            });
        });
        return codes.toString();
    }

    private @Nullable String value(Player player, Kind kind, String request) {
        if (request.equals("style")) {
            Style worn = plugin.wardrobe().worn(player, kind);
            return worn == null ? "none" : worn.id();
        }
        String[] parts = request.split("_", 2);
        Style style = parts.length < 2 ? null : plugin.config().style(parts[1]);
        if (style == null || !style.fits(kind)) return null;
        return switch (parts[0]) {
            case "has" -> String.valueOf(plugin.config().mayUse(player, kind, style));
            case "preview" -> LEGACY.serialize(style.paint(kind == Kind.NAME ? plugin.wardrobe().plainName(player)
                    : PlainTextComponentSerializer.plainText().serialize(plugin.messages().component("sample"))));
            default -> null;
        };
    }
}
