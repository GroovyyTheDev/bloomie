package dev.bloomie.style;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorsTest {

    private static final TextColor RED = TextColor.color(0xff0000);
    private static final TextColor BLUE = TextColor.color(0x0000ff);

    private static Component paint(Component text, Colors.Pattern pattern, boolean glow, Set<TextDecoration> looks, TextColor... colors) {
        return new Colors(List.of(colors), pattern, glow, looks).paint(text);
    }

    private static Component fade(String text, TextColor... colors) {
        return paint(Component.text(text), Colors.Pattern.FADE, false, Set.of(), colors);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void colorsSurviveOklab() {
        for (int color : new int[]{0, 0xffffff, 0xff0000, 0x00ff00, 0x0000ff, 0x808080, 0xff7aa8, 0x123456}) {
            assertEquals(TextColor.color(color), Fade.toColor(Fade.toLab(TextColor.color(color))));
        }
    }

    @Test
    void oneColorIsOneComponent() {
        assertEquals(Component.text("hello there", RED), fade("hello there", RED));
    }

    @Test
    void aGradientStartsAndEndsWithItsColors() {
        Component painted = fade("abcdef", RED, BLUE);
        assertEquals("abcdef", plain(painted));
        assertEquals(6, painted.children().size());
        assertEquals(RED, painted.children().getFirst().color());
        assertEquals(BLUE, painted.children().getLast().color());
    }

    @Test
    void theMiddleOfAGradientIsNotGrey() {
        TextColor middle = fade("abc", TextColor.color(0xffff00), BLUE).children().get(1).color();
        assertNotNull(middle);
        int spread = Math.max(middle.red(), Math.max(middle.green(), middle.blue()))
                - Math.min(middle.red(), Math.min(middle.green(), middle.blue()));
        assertTrue(spread > 40, "mixing red, green and blue would give #808080, this is " + middle);
    }

    @Test
    void longMessagesShareColors() {
        String text = "a".repeat(200);
        Component painted = fade(text, RED, BLUE);
        assertEquals(text, plain(painted));
        assertTrue(painted.children().size() < 60, painted.children().size() + " parts");
    }

    @Test
    void spacesTakeTheColorBeforeThem() {
        Component painted = paint(Component.text("a b"), Colors.Pattern.REPEAT, false, Set.of(), RED, BLUE);
        assertEquals(List.of(Component.text("a ", RED), Component.text("b", BLUE)), painted.children());
        // with a line under it a space can be seen
        assertEquals(3, paint(Component.text("a b"), Colors.Pattern.REPEAT, false, Set.of(TextDecoration.UNDERLINED), RED, BLUE)
                .children().size());
    }

    @Test
    void emojiAreNotCutInHalf() {
        Component painted = paint(Component.text("😀😃"), Colors.Pattern.REPEAT, false, Set.of(), RED, BLUE);
        assertEquals("😀", ((TextComponent) painted.children().getFirst()).content());
    }

    @Test
    void randomColorsAreTheSameEveryTime() {
        Component text = Component.text("Groovy");
        assertEquals(paint(text, Colors.Pattern.RANDOM, false, Set.of(), RED, BLUE),
                paint(text, Colors.Pattern.RANDOM, false, Set.of(), RED, BLUE));
    }

    @Test
    void glowPutsTheColorInTheShadow() {
        Component painted = paint(Component.text("hi"), Colors.Pattern.FADE, true, Set.of(), RED);
        assertEquals(NamedTextColor.WHITE, painted.color());
        assertNotNull(painted.shadowColor());
        assertEquals(255, painted.shadowColor().red());
    }

    @Test
    void linksKeepWorkingAndOtherColorsStay() {
        ClickEvent click = ClickEvent.openUrl("https://example.com");
        Component item = Component.text("[Sword]", NamedTextColor.AQUA);
        Component key = Component.translatable("block.minecraft.stone");
        Component painted = paint(Component.text("see ").append(Component.text("this").clickEvent(click)).append(item).append(key),
                Colors.Pattern.FADE, false, Set.of(), RED, BLUE);
        assertEquals("see this[Sword]" + plain(key), plain(painted));
        assertTrue(painted.children().stream().anyMatch(part -> click.equals(part.clickEvent())));
        assertTrue(painted.children().contains(item));
        assertTrue(painted.children().contains(key));
    }

    @Test
    void nothingToPaint() {
        assertEquals("", plain(fade("", RED, BLUE)));
        assertEquals("   ", plain(fade("   ", RED, BLUE)));
    }
}
