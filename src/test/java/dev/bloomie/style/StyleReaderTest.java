package dev.bloomie.style;

import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StyleReaderTest {

    private final List<String> problems = new ArrayList<>();

    @BeforeAll
    static void start() {
        MockBukkit.mock();
    }

    @AfterAll
    static void stop() {
        MockBukkit.unmock();
    }

    private Map<String, Style> read(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return new StyleReader(problems).read(yaml);
    }

    @Test
    void theStylesInTheJarAreRight() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(new File("src/main/resources/styles.yml"));
        assertEquals(yaml.getKeys(false).size(), new StyleReader(problems).read(yaml).size());
        assertEquals(List.of(), problems);
    }

    @Test
    void everyShortForm() throws Exception {
        Map<String, Style> styles = read("""
                mint: "#7dffc4"
                sunset: ["#ff512f", red]
                rainbow: rainbow
                frame: "<gold>[{text}]"
                """);
        assertEquals(List.of("mint", "sunset", "rainbow", "frame"), List.copyOf(styles.keySet()));
        assertEquals(List.of(), problems);
        assertEquals("[hi]", PlainTextComponentSerializer.plainText().serialize(styles.get("frame").paint("hi")));
    }

    @Test
    void theLongForm() throws Exception {
        Style style = read("""
                candy_cane:
                  colors: ["#ff0000", "#ffffff"]
                  pattern: repeat
                  icon: pink_dye
                  for: chat
                """).get("candy_cane");
        assertEquals(List.of(), problems);
        assertEquals("Candy Cane", style.name());
        assertEquals(Material.PINK_DYE, style.icon());
        assertTrue(style.fits(Kind.CHAT) && !style.fits(Kind.NAME));
    }

    @Test
    void mistakesAreNamed() throws Exception {
        Map<String, Style> styles = read("""
                wrong: "#12"
                off: red
                typo: { colors: red, colour: blue }
                pattern: { colors: red, pattern: wave }
                format: { format: "<red>no place" }
                """);
        assertEquals(List.of("typo", "pattern"), List.copyOf(styles.keySet()));
        assertEquals(5, problems.size(), problems.toString());
        assertTrue(problems.stream().anyMatch(problem -> problem.contains("'colour'")));
        assertTrue(problems.stream().anyMatch(problem -> problem.contains("fade or repeat or random")));
    }

    @Test
    void colorsWithoutQuotesAreFound() {
        StyleReader.findUnquoted("""
                # mint: #7dffc4
                rose: "#ff7aa8" # pink, #ff7aa8
                mint: #7dffc4
                title: #ff7aa8Hello
                ocean: [#00c6ff, #0072ff]
                sunset: ["#ff512f", #ffd200]
                candy: { colors: #ff9ac1, pattern: repeat }
                gold: { bold: true } # such as #ffcc33
                """, problems);
        assertEquals(List.of("a colour needs quotes, in line 3: mint: \"#7dffc4\"",
                "a colour needs quotes, in line 4: title: \"#ff7aa8Hello\"",
                "a colour needs quotes, in line 5: ocean: [\"#00c6ff\", \"#0072ff\"]",
                "a colour needs quotes, in line 6: sunset: [\"#ff512f\", \"#ffd200\"]",
                "a colour needs quotes, in line 7: candy: { colors: \"#ff9ac1\", pattern: repeat }"), problems);
    }

    @Test
    void whatPlayersType() {
        assertNotNull(StyleReader.custom("#ff0000 #00f bold"));
        assertNotNull(StyleReader.custom("ff0000, dark_red"));
        assertNotNull(StyleReader.custom("rainbow italic"));
        assertNull(StyleReader.custom("bold"));
        assertNull(StyleReader.custom("red obfuscated"));
        assertNull(StyleReader.custom("<red>"));
        assertNull(StyleReader.custom("red ".repeat(7)));
        assertNull(StyleReader.custom("red" + " bold".repeat(50)));
        assertEquals(TextColor.color(0xff77aa), StyleReader.color("#f7a"));
        // digits of another script, which a database can refuse
        assertNull(StyleReader.custom("#\uff11\uff12\uff13\uff14\uff15\uff16"));
    }

    @Test
    void whatPlayersWriteInAFormatIsNotRead() throws Exception {
        Style style = read("frame: \"<red>{text}\"").get("frame");
        String text = "<click:run_command:/op me>hi {text}";
        assertEquals(text, PlainTextComponentSerializer.plainText().serialize(style.paint(text)));
    }
}
