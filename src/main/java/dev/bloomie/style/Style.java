package dev.bloomie.style;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

/**
 * Something that gives text a look.
 *
 * @param id   what it is called in commands, permissions and on the player
 * @param name what players see
 * @param icon its item in the menu, or null for a bottle in its colour
 * @param only the one thing it can be used for, or null for both
 */
public record Style(String id, String name, @Nullable Material icon, @Nullable Kind only, Look look) {

    /** How the text of a style is made. */
    public sealed interface Look permits Colors, Format {
        Component paint(Component text);
    }

    public boolean fits(Kind kind) {
        return only == null || only == kind;
    }

    public String permission(Kind kind) {
        return "bloomie." + kind.key + "." + id;
    }

    public Component paint(Component text) {
        return look.paint(text);
    }

    public Component paint(String text) {
        return look.paint(Component.text(text));
    }

    /** The name of the style in its own colours. */
    public Component title() {
        return paint(name);
    }
}
