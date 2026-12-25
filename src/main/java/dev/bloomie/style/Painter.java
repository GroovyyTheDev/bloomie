package dev.bloomie.style;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static net.kyori.adventure.text.format.Style.Merge;

/** Colours a message inside a finished chat line, and leaves the rank, the name and everything that clicks alone. */
public final class Painter {

    private static final Set<Merge> LOOKS = Set.of(Merge.COLOR, Merge.SHADOW_COLOR, Merge.DECORATIONS);

    private final int start;
    private final int end;
    private final Component painted;
    /** The look of every letter, or null if the style adds letters of its own. */
    private final @Nullable List<net.kyori.adventure.text.format.Style> letters;
    private int position;
    private boolean done;

    private Painter(int start, String message, Style style) {
        this.start = start;
        end = start + message.length();
        painted = style.paint(message);
        List<net.kyori.adventure.text.format.Style> looks = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        collect(painted, net.kyori.adventure.text.format.Style.empty(), text, looks);
        letters = text.toString().equals(message) ? looks : null;
    }

    /**
     * Where a message is in a line, or -1. It has to stand by itself, so that "a" is not found inside a word, and the
     * last place counts, because names and ranks come first.
     */
    public static int find(String line, String message) {
        for (int at = line.length() - message.length(); at >= 0 && !message.isEmpty(); at--) {
            if (line.regionMatches(true, at, message, 0, message.length())
                    && (at == 0 || !Character.isLetterOrDigit(line.charAt(at - 1)) || !Character.isLetterOrDigit(message.charAt(0)))
                    && (at + message.length() == line.length() || !Character.isLetterOrDigit(line.charAt(at + message.length()))
                    || !Character.isLetterOrDigit(message.charAt(message.length() - 1)))) return at;
        }
        return -1;
    }

    /** What {@link #find} looks in. */
    public static String plain(Component line) {
        return PlainTextComponentSerializer.plainText().serialize(line);
    }

    /** The line with the letters from {@code start} on in a style. If they have it already, nothing changes. */
    public static Component paint(Component line, int start, int length, Style style) {
        StringBuilder text = new StringBuilder();
        List<net.kyori.adventure.text.format.Style> looks = new ArrayList<>();
        collect(line, net.kyori.adventure.text.format.Style.empty(), text, looks);
        // a line with translated parts counts differently, and is left as it is
        if (!text.toString().equals(plain(line))) return line;
        Painter painter = new Painter(start, text.substring(start, start + length), style);
        if (painter.letters == null ? text.indexOf(plain(painter.painted)) >= 0 : painter.isColored(looks)) return line;
        Component result = painter.walk(line);
        return painter.done ? result : line;
    }

    /** The look of the first letter of a text in a style. */
    public static net.kyori.adventure.text.format.Style first(Style style) {
        String letter = "\uE000"; // one that no style has in a text of its own
        StringBuilder text = new StringBuilder();
        List<net.kyori.adventure.text.format.Style> looks = new ArrayList<>();
        collect(style.paint(letter), net.kyori.adventure.text.format.Style.empty(), text, looks);
        int at = text.indexOf(letter);
        return at < 0 ? net.kyori.adventure.text.format.Style.empty() : looks.get(at);
    }

    private static void collect(Component part, net.kyori.adventure.text.format.Style parent, StringBuilder text,
                                List<net.kyori.adventure.text.format.Style> looks) {
        net.kyori.adventure.text.format.Style look = parent.merge(part.style(), LOOKS);
        if (part instanceof TextComponent written) {
            text.append(written.content());
            for (int i = 0; i < written.content().length(); i++) looks.add(look);
        }
        for (Component child : part.children()) collect(child, look, text, looks);
    }

    private boolean isColored(List<net.kyori.adventure.text.format.Style> looks) {
        for (int i = 0; i < letters.size(); i++) {
            var wanted = letters.get(i);
            var there = looks.get(start + i);
            if (!Objects.equals(wanted.color(), there.color()) || !Objects.equals(wanted.shadowColor(), there.shadowColor())) return false;
        }
        return true;
    }

    private Component walk(Component part) {
        List<Component> children = new ArrayList<>();
        boolean split = false;
        if (part instanceof TextComponent written) {
            String content = written.content();
            int from = Math.clamp(start - position, 0, content.length());
            int to = Math.clamp(end - position, 0, content.length());
            if (from < to && (letters != null || to - from == end - start)) {
                split = true;
                done = true;
                if (from > 0) children.add(Component.text(content.substring(0, from)));
                if (letters == null) children.add(painted);
                else addLetters(content, from, to, children);
                if (to < content.length()) children.add(Component.text(content.substring(to)));
            }
            position += content.length();
        }
        for (Component child : part.children()) children.add(walk(child));
        return split ? ((TextComponent) part).content("").children(children) : part.children(children);
    }

    /** Letters that look the same stay together. */
    private void addLetters(String content, int from, int to, List<Component> parts) {
        int first = from;
        for (int i = from + 1; i <= to; i++) {
            var look = letters.get(position + first - start);
            if (i < to && letters.get(position + i - start).equals(look)) continue;
            parts.add(Component.text(content.substring(first, i), look));
            first = i;
        }
    }
}
