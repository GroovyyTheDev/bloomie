package dev.bloomie.style;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Reads styles from styles.yml, and the ones players type. */
public final class StyleReader {

    /** These turn a style off. YAML reads a bare off as false. */
    private static final Set<String> RESERVED = Set.of("off", "none", "false", "true");
    /** Names that YAML takes for something else without quotes. */
    private static final Pattern NEEDS_QUOTES = Pattern.compile("[^a-z].*|yes|no|on|y|n|null");
    /** The most colours in something a player types. */
    private static final int MAX_COLORS = 6;
    private static final int MAX_LENGTH = 200;
    private static final List<TextColor> RAINBOW = List.of(TextColor.color(0xff5555), TextColor.color(0xffaa33),
            TextColor.color(0xffff55), TextColor.color(0x55ff55), TextColor.color(0x55ffff), TextColor.color(0x6f8bff),
            TextColor.color(0xff66ff));
    private static final Set<String> KEYS = Set.of("colors", "format", "pattern", "glow", "bold", "italic", "underlined",
            "strikethrough", "obfuscated", "name", "icon", "for");

    private static final Pattern QUOTED = Pattern.compile("\"[^\"]*\"|'[^']*'");
    /** The first # of a line starts a comment, and here a colour is in it. */
    private static final Pattern UNQUOTED = Pattern.compile("[^#]*[:,\\[-] *#[0-9a-fA-F]{6}.*");
    private static final Pattern BARE = Pattern.compile("(?<![\"'])#[0-9a-fA-F]{6}[^\\s,\\]}]*");

    private final List<String> problems;

    /** @param problems gets a line for everything that is wrong */
    public StyleReader(List<String> problems) {
        this.problems = problems;
    }

    /** All the styles of a file, in its order. */
    public Map<String, Style> read(ConfigurationSection file) {
        Map<String, Style> styles = new LinkedHashMap<>();
        for (String key : file.getKeys(false)) {
            String id = key.toLowerCase(Locale.ROOT);
            if (!isName(id)) {
                problems.add("'" + key + "' cannot be the name of a style: use a-z, 0-9, _ and -, and not on, off or none");
                continue;
            }
            Style style = read(id, file.get(key));
            if (style != null && styles.putIfAbsent(id, style) != null) problems.add("there are two styles called " + id);
        }
        return styles;
    }

    /** Whether a style can be called this. */
    public static boolean isName(String id) {
        return id.matches("[a-z0-9_-]+") && !RESERVED.contains(id);
    }

    /**
     * A line for styles.yml.
     *
     * @param words colours, {@code rainbow}, a pattern, {@code glow}, and looks such as {@code bold}
     * @return null if there is no colour, or a word is none of them
     */
    public static @Nullable String line(String id, List<String> words) {
        List<String> colors = new ArrayList<>();
        Map<String, String> settings = new LinkedHashMap<>();
        for (String word : words) {
            String lower = word.toLowerCase(Locale.ROOT);
            TextColor color = color(lower);
            if (lower.equals("rainbow")) colors.add(lower);
            else if (color != null) colors.add('"' + color.asHexString().toLowerCase(Locale.ROOT) + '"');
            else if (lower.equals("glow") || TextDecoration.NAMES.value(lower) != null) settings.put(lower, "true");
            else if (Arrays.stream(Colors.Pattern.values()).anyMatch(pattern -> pattern.name().equalsIgnoreCase(lower))) settings.put("pattern", lower);
            else return null;
        }
        if (colors.isEmpty()) return null;
        String look = colors.size() == 1 ? colors.getFirst() : "[" + String.join(", ", colors) + "]";
        if (!settings.isEmpty()) {
            look = "{ colors: " + look + settings.entrySet().stream().map(one -> ", " + one.getKey() + ": " + one.getValue()).collect(Collectors.joining()) + " }";
        }
        return (NEEDS_QUOTES.matcher(id).matches() ? '"' + id + '"' : id) + ": " + look;
    }

    /** YAML reads a colour without quotes as a comment, and it is gone without a word. */
    public static void findUnquoted(String file, List<String> problems) {
        List<String> lines = file.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            if (!UNQUOTED.matcher(QUOTED.matcher(lines.get(i)).replaceAll("\"\"")).matches()) continue;
            problems.add("a colour needs quotes, in line " + (i + 1) + ": " + BARE.matcher(lines.get(i).trim()).replaceAll("\"$0\""));
        }
    }

    private @Nullable Style read(String id, @Nullable Object value) {
        if (value instanceof ConfigurationSection section) return readSection(id, section);
        if (value instanceof String text && text.contains("{text}")) return format(id, text, null, null, null);
        List<TextColor> colors = colors(id, value);
        if (colors.isEmpty()) return null;
        return new Style(id, title(id), null, null, new Colors(colors, Colors.Pattern.FADE, false, Set.of()));
    }

    private @Nullable Style readSection(String id, ConfigurationSection section) {
        for (String key : section.getKeys(false)) {
            if (!KEYS.contains(key)) problems.add(id + ": there is no setting called '" + key + "'");
        }
        String name = section.getString("name");
        Kind only = choice(id, "for", section.getString("for"), Kind.class, null);
        Material icon = null;
        if (section.isSet("icon")) {
            icon = Material.matchMaterial(section.getString("icon", ""));
            if (icon == null || !icon.isItem() || icon.isAir()) {
                problems.add(id + ": there is no item called '" + section.getString("icon") + "'");
                icon = null;
            }
        }

        String format = section.getString("format");
        if (format != null) {
            if (!format.contains("{text}")) {
                problems.add(id + ": the format needs {text} where the text goes");
                return null;
            }
            return format(id, format, name, icon, only);
        }

        List<TextColor> colors = colors(id, section.get("colors"));
        if (colors.isEmpty()) return null;
        Colors.Pattern pattern = choice(id, "pattern", section.getString("pattern"), Colors.Pattern.class, Colors.Pattern.FADE);
        Set<TextDecoration> decorations = EnumSet.noneOf(TextDecoration.class);
        for (TextDecoration decoration : TextDecoration.values()) {
            if (section.getBoolean(decoration.toString())) decorations.add(decoration);
        }
        return new Style(id, name == null ? title(id) : name, icon, only,
                new Colors(colors, pattern, section.getBoolean("glow"), decorations));
    }

    private static Style format(String id, String format, @Nullable String name, @Nullable Material icon, @Nullable Kind only) {
        return new Style(id, name == null ? title(id) : name, icon, only, new Format(format));
    }

    private <E extends Enum<E>> E choice(String id, String key, @Nullable String value, Class<E> type, E otherwise) {
        if (value == null) return otherwise;
        for (E option : type.getEnumConstants()) {
            if (option.name().equalsIgnoreCase(value)) return option;
        }
        problems.add(id + ": '" + value + "' does not work for '" + key + "', use " + Arrays.stream(type.getEnumConstants())
                .map(option -> option.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(" or ")));
        return otherwise;
    }

    private List<TextColor> colors(String id, @Nullable Object value) {
        List<?> written = value instanceof List<?> list ? list : value == null ? List.of() : List.of(value);
        List<TextColor> colors = new ArrayList<>();
        for (Object one : written) {
            if (String.valueOf(one).equalsIgnoreCase("rainbow")) {
                colors.addAll(RAINBOW);
                continue;
            }
            TextColor color = color(String.valueOf(one));
            if (color == null) problems.add(id + ": '" + one + "' is not a colour, use something like \"#ff7aa8\" with quotes, or red");
            else colors.add(color);
        }
        // without quotes, YAML reads #ff7aa8 as a comment
        if (written.isEmpty()) problems.add(id + ": there are no colours. Colours need quotes: \"#ff7aa8\"");
        return colors;
    }

    /** {@code #ff7aa8}, {@code ff7aa8}, {@code #f7a}, {@code &#ff7aa8}, {@code dark_red} or {@code hotpink}. */
    static @Nullable TextColor color(String text) {
        String color = text.trim().toLowerCase(Locale.ROOT);
        if (color.startsWith("&#")) color = color.substring(1);
        if (color.matches("[0-9a-f]{6}")) color = "#" + color;
        // fromCSSHexString also takes digits of other scripts, which not every database can save
        if (color.startsWith("#")) return color.matches("#([0-9a-f]{3}){1,2}") ? TextColor.fromCSSHexString(color) : null;
        TextColor named = NamedTextColor.NAMES.value(color);
        return named == null ? HtmlColors.get(color) : named;
    }

    /**
     * What a player typed: colours, {@code rainbow}, and looks such as {@code bold}, with spaces in between.
     *
     * @return null if a word is neither
     */
    public static @Nullable Style custom(String typed) {
        List<TextColor> colors = new ArrayList<>();
        Set<TextDecoration> decorations = EnumSet.noneOf(TextDecoration.class);
        for (String word : typed.toLowerCase(Locale.ROOT).trim().split("[ ,]+")) {
            TextDecoration decoration = TextDecoration.NAMES.value(word);
            TextColor color = color(word);
            if (word.equals("rainbow") && colors.isEmpty()) colors.addAll(RAINBOW);
            // letters that never stand still cannot be read
            else if (decoration != null && decoration != TextDecoration.OBFUSCATED) decorations.add(decoration);
            else if (color != null && colors.size() < MAX_COLORS) colors.add(color);
            else return null;
        }
        if (colors.isEmpty() || typed.length() > MAX_LENGTH) return null;
        String id = typed.toLowerCase(Locale.ROOT).trim();
        return new Style(id, id, null, null, new Colors(colors, Colors.Pattern.FADE, false, decorations));
    }

    /** "ruby_glow" becomes "Ruby Glow". */
    private static String title(String id) {
        return Arrays.stream(id.split("[_-]+")).filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).collect(Collectors.joining(" "));
    }
}
