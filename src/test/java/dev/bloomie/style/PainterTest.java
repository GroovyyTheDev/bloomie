package dev.bloomie.style;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PainterTest {

    private static final Style FADE = StyleReader.custom("#ff0000 #0000ff");
    private static final Style FRAME = new Style("frame", "Frame", null, null, new Format("<gold>[ <red>{text}<gold> ]"));

    private static Component read(String text) {
        return MiniMessage.miniMessage().deserialize(text);
    }

    private static Component paint(Component line, String message, Style style) {
        int at = Painter.find(Painter.plain(line), message);
        assertTrue(at >= 0);
        return Painter.paint(line, at, message.length(), style);
    }

    @Test
    void onlyTheMessageGetsColors() {
        Component line = read("<gray>[VIP] <click:suggest_command:'/msg Bob '>Bob</click>: <white>hello there");
        Component painted = paint(line, "hello there", FADE);
        assertEquals(Painter.plain(line), Painter.plain(painted));
        String text = MiniMessage.miniMessage().serialize(painted);
        assertTrue(text.startsWith("<gray>[VIP] <click:suggest_command:'/msg Bob '>Bob</click>: "), text);
        assertTrue(text.contains("<#FF0000>h"), text);
        assertTrue(text.contains("<#0000FF>e"), text);
    }

    @Test
    void aMessageInPiecesKeepsWhatClicks() {
        Component line = Component.text("Bob: ").append(Component.text("see "))
                .append(Component.text("this", TextColor.color(0x00ff00)).clickEvent(ClickEvent.openUrl("https://example.com")))
                .append(Component.text(" now ")).append(Component.text("[1]"));
        String text = MiniMessage.miniMessage().serialize(paint(line, "see this now", FADE));
        assertTrue(text.contains("open_url"), text);
        assertFalse(text.matches(".*<#00FF00>[a-z].*"), text); // every letter has its own
        assertTrue(text.endsWith(" [1]"), text);
    }

    @Test
    void nothingIsPaintedTwice() {
        for (Style style : List.of(FADE, FRAME)) {
            Component line = Component.text("Bob: ").append(style.paint("hello"));
            assertSame(line, paint(line, "hello", style));
        }
        assertEquals("Bob: [ hello ]", Painter.plain(paint(Component.text("Bob: hello"), "hello", FRAME)));
    }

    @Test
    void aGradientGoesOnAfterAColorInFrontOfTheMessage() {
        Component line = read("Bob: <#ff0000>hello there");
        String text = MiniMessage.miniMessage().serialize(paint(line, "hello there", FADE));
        assertTrue(text.contains("<#0000FF>e"), text);
    }

    @Test
    void firstGivesTheLookOfTheFirstLetter() {
        assertEquals(TextColor.color(0xff0000), Painter.first(FADE).color());
        assertEquals(NamedTextColor.RED, Painter.first(FRAME).color());
    }

    @Test
    void theMessageIsFoundInALine() {
        assertEquals(7, Painter.find("Alice: a", "a"));
        assertEquals(-1, Painter.find("Alice joined", "a"));
        assertEquals(5, Painter.find("Bob: HELLO", "hello")); // filters against capitals
        assertEquals(5, Painter.find("Bob: :) [1]", ":)"));
        assertEquals(-1, Painter.find("Bob: hello", ""));
    }
}
