package dev.bloomie.style;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** A style made of colours that are spread over the letters. */
public final class Colors implements Style.Look {

    public enum Pattern {FADE, REPEAT, RANDOM}

    private final List<TextColor> colors;
    private final Pattern pattern;
    private final boolean glow;
    private final Set<TextDecoration> decorations;
    private final Fade fade;
    /** Whether a space has a line through or under it, and with that a colour. */
    private final boolean lined;

    public Colors(List<TextColor> colors, Pattern pattern, boolean glow, Set<TextDecoration> decorations) {
        this.colors = List.copyOf(colors);
        this.pattern = pattern;
        this.glow = glow;
        this.decorations = Set.copyOf(decorations);
        this.fade = new Fade(colors);
        this.lined = decorations.contains(TextDecoration.UNDERLINED) || decorations.contains(TextDecoration.STRIKETHROUGH);
    }

    /** Parts that have a colour of their own, or are not text, stay as they are. Links and hover texts keep working. */
    @Override
    public Component paint(Component text) {
        Component painted = new Brush(length(text)).paint(text);
        for (TextDecoration decoration : decorations) painted = painted.decorationIfAbsent(decoration, TextDecoration.State.TRUE);
        return painted;
    }

    private static boolean isPlain(Component component) {
        return component instanceof TextComponent && component.color() == null;
    }

    private static int length(Component component) {
        if (!isPlain(component)) return 0;
        String content = ((TextComponent) component).content();
        int length = content.codePointCount(0, content.length());
        for (Component child : component.children()) length += length(child);
        return length;
    }

    /** Goes through one text from the first letter to the last. */
    private final class Brush {
        private final int length;
        private int index;
        private int letters;

        Brush(int length) {
            this.length = length;
        }

        Component paint(Component component) {
            if (!isPlain(component)) return component;
            TextComponent text = (TextComponent) component;
            List<Component> parts = new ArrayList<>();
            paint(text.content(), parts);
            for (Component child : text.children()) parts.add(paint(child));
            // one part without a look of its own needs no parent
            if (parts.size() == 1 && text.style().isEmpty()) return parts.getFirst();
            return text.content("").children(parts);
        }

        /** Letters next to each other that look the same share one component, which keeps the message small. */
        private void paint(String text, List<Component> parts) {
            int start = 0;
            TextColor color = null;
            double[] lab = null;
            for (int at = 0; at < text.length(); ) {
                int letter = text.codePointAt(at);
                TextColor next = color;
                if (color == null || lined || !Character.isWhitespace(letter)) {
                    if (pattern == Pattern.FADE) {
                        double[] here = fade.at(index, length);
                        if (lab == null || !Fade.looksSame(lab, here)) {
                            lab = here;
                            next = Fade.toColor(here);
                        }
                    } else {
                        next = colors.get(pattern == Pattern.REPEAT ? letters % colors.size() : random(letters, letter));
                    }
                    letters++;
                }
                if (color != null && !next.equals(color)) {
                    parts.add(part(text.substring(start, at), color));
                    start = at;
                }
                color = next;
                index++;
                at += Character.charCount(letter);
            }
            if (color != null) parts.add(part(text.substring(start), color));
        }

        private Component part(String text, TextColor color) {
            if (!glow) return Component.text(text, color);
            return Component.text(text, NamedTextColor.WHITE).shadowColor(ShadowColor.shadowColor(color, 255));
        }
    }

    /** The colours of the letters of a text, one for each part of it that has one. For glowing letters, that of the glow. */
    public static List<TextColor> in(Component text) {
        List<TextColor> colors = new ArrayList<>();
        collect(text, null, colors);
        return colors;
    }

    private static void collect(Component part, @Nullable TextColor parent, List<TextColor> colors) {
        TextColor color = part.shadowColor() != null ? TextColor.color(part.shadowColor())
                : part.color() != null ? part.color() : parent;
        if (color != null && part instanceof TextComponent text && !text.content().isBlank()) colors.add(color);
        for (Component child : part.children()) collect(child, color, colors);
    }

    /** The one that is the furthest from grey. */
    public static TextColor brightest(List<TextColor> colors) {
        return Collections.max(colors, Comparator.comparingDouble(color -> {
            double[] lab = Fade.toLab(color);
            return Math.hypot(lab[1], lab[2]);
        }));
    }

    /** The option that looks most like a colour. */
    public static <T> T nearest(TextColor color, Collection<T> options, Function<T, TextColor> colorOf) {
        double[] lab = Fade.toLab(color);
        return options.stream().min(Comparator.comparingDouble(option -> Fade.distance(lab, Fade.toLab(colorOf.apply(option))))).orElseThrow();
    }

    /** The same text always gets the same colours, so a name does not flicker every time it is shown. */
    private int random(int position, int letter) {
        int mixed = (position * 31 + letter) * 0x9E3779B9;
        return Math.floorMod(mixed ^ (mixed >>> 15), colors.size());
    }
}
