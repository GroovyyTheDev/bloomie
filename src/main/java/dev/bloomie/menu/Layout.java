package dev.bloomie.menu;

import dev.bloomie.Config;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A file in the menus folder.
 *
 * @param kind       what its styles are for
 * @param styleSlots where the styles go that have no place of their own
 * @param looks      how the item of a style looks
 * @param items      the other items. If several want the same slot, the first one that can be seen gets it
 */
public record Layout(String title, int size, Kind kind, List<Integer> styleSlots, Map<State, MenuItem> looks, List<Placed> items) {

    enum State {
        UNLOCKED, PICKED, LOCKED;

        private final String key = name().toLowerCase(Locale.ROOT);
    }

    /**
     * An item with its slots, on one page or on all of them if that is 0. If it is a style, it has a look for each state,
     * and otherwise only the unlocked one.
     */
    record Placed(String name, List<Integer> slots, int page, int priority, @Nullable String style, Map<State, MenuItem> looks) {

        /** Whether every player sees it, at any time. */
        private boolean isAlwaysThere() {
            MenuItem look = looks.get(State.UNLOCKED);
            return style == null && look.view().requirements().isEmpty()
                    && Stream.of(Action.Type.PREVIOUS, Action.Type.NEXT, Action.Type.OFF).noneMatch(look::does);
        }
    }

    private static final Pattern RANGE = Pattern.compile("(\\d{1,4})(?:\\s*-\\s*(\\d{1,4}))?");
    private static final Set<String> KEYS = Set.of("menu_title", "size", "type", "styles", "items");
    private static final Set<String> PLACED_KEYS = Set.of("slot", "slots", "page", "priority", "style");
    /** Of DeluxeMenus. There is nothing to do for them: details are always hidden and menus always up to date. */
    private static final Set<String> IGNORED = Set.of("item_flags", "hide_attributes", "hide_enchantments", "hide_effects",
            "hide_unbreakable", "update");

    /** @param problems gets a line for everything that is wrong */
    public static Layout read(ConfigurationSection file, Kind otherwise, Config config, List<String> problems) {
        for (String key : file.getKeys(false)) {
            if (!KEYS.contains(key)) problems.add("there is no setting called '" + key + "'");
        }
        int size = file.getInt("size", 54);
        if (size < 9 || size > 54 || size % 9 != 0) {
            problems.add("size has to be 9, 18, 27, 36, 45 or 54, not " + size);
            size = 54;
        }
        Kind kind = otherwise;
        String type = file.getString("type");
        if (type != null) {
            if (type.equalsIgnoreCase("chat")) kind = Kind.CHAT;
            else if (type.equalsIgnoreCase("name")) kind = Kind.NAME;
            else problems.add("type has to be chat or name, not '" + type + "'");
        }

        ConfigurationSection styles = file.getConfigurationSection("styles");
        Map<String, Object> written = styles == null ? Map.of() : styles.getValues(false);
        List<Integer> styleSlots = slots(written.get("slots"), size, "styles", problems);
        Map<State, Map<String, Object>> looks = looks(written, new EnumMap<>(State.class), "styles", Set.of("slots"), problems);

        List<Placed> items = new ArrayList<>();
        ConfigurationSection list = file.getConfigurationSection("items");
        for (String name : list == null ? Set.<String>of() : list.getKeys(false)) {
            ConfigurationSection one = list.getConfigurationSection(name);
            if (one == null) problems.add("items." + name + ": there is nothing in it");
            else items.add(place(name, one, size, kind, config, looks, problems));
        }
        items.sort(Comparator.comparingInt(Placed::priority));
        findHidden(items, problems);
        Layout layout = new Layout(file.getString("menu_title", ""), size, kind, styleSlots, parse(looks, "styles", problems), List.copyOf(items));
        int pages = layout.pages(layout.loose(config).size());
        for (Action.Type arrow : pages > 1 ? List.of(Action.Type.NEXT, Action.Type.PREVIOUS) : List.<Action.Type>of()) {
            if (items.stream().noneMatch(item -> item.looks().get(State.UNLOCKED).does(arrow))) {
                problems.add("it has " + pages + " pages, but no item with [" + arrow.name().toLowerCase(Locale.ROOT) + "]");
            }
        }
        return layout;
    }

    /** An item that fills the menu has to come after the others, which is easy to miss when one is added at the end. */
    private static void findHidden(List<Placed> items, List<String> problems) {
        for (int i = 0; i < items.size(); i++) {
            Placed item = items.get(i);
            Set<Integer> free = new HashSet<>(item.slots);
            for (Placed before : items.subList(0, i)) {
                if (free.isEmpty() || !before.isAlwaysThere() || before.page != 0 && before.page != item.page) continue;
                free.removeAll(Set.copyOf(before.slots));
                if (free.isEmpty()) {
                    problems.add("items." + item.name + " never shows, because items." + before.name
                            + " takes its place. Write it above " + before.name + " in the file, or give it a lower priority");
                }
            }
        }
    }

    /** The names of the menus that its clicks open. Names with a placeholder in them are not known before the click. */
    public Set<String> opens() {
        return Stream.concat(looks.values().stream(), items.stream().flatMap(item -> item.looks.values().stream()))
                .flatMap(look -> Stream.concat(look.clicks().values().stream().flatMap(List::stream), look.click().otherwise().stream()))
                .filter(action -> action.type() == Action.Type.MENU).map(Action::value)
                .filter(name -> name.indexOf('%') < 0 && name.indexOf('{') < 0).collect(Collectors.toCollection(TreeSet::new));
    }

    /** The styles that go into the style slots, because no item is for them. */
    List<Style> loose(Config config) {
        if (styleSlots.isEmpty()) return List.of();
        return config.styles(kind).stream().filter(style -> items.stream().noneMatch(item -> style.id().equals(item.style()))).toList();
    }

    /** As many as the styles need, or more if an item is on a later one. */
    int pages(int styles) {
        int last = items.stream().mapToInt(Placed::page).max().orElse(0);
        return Math.max(Math.max(1, last), styleSlots.isEmpty() ? 1 : Math.ceilDiv(styles, styleSlots.size()));
    }

    private static Placed place(String name, ConfigurationSection one, int size, Kind kind, Config config,
                                Map<State, Map<String, Object>> looks, List<String> problems) {
        String where = "items." + name;
        Map<String, Object> written = one.getValues(false);
        List<Integer> slots = slots(written.getOrDefault("slots", written.get("slot")), size, where, problems);
        if (slots.isEmpty()) problems.add(where + ": it has no slot");
        int page = one.getInt("page");
        if (page < 0 || one.isSet("page") && page == 0) {
            problems.add(where + ": pages start at 1");
            page = 0;
        }
        int priority = one.getInt("priority", Integer.MAX_VALUE);
        String id = one.getString("style");
        if (id == null) {
            check(written, where, PLACED_KEYS, problems);
            return new Placed(name, slots, page, priority, null, Map.of(State.UNLOCKED, MenuItem.read(written, where, problems)));
        }
        Style style = config.style(id);
        if (style == null || !style.fits(kind)) problems.add(where + ": there is no style called '" + id + "' for this");
        return new Placed(name, slots, page, priority, id.toLowerCase(Locale.ROOT),
                parse(looks(written, looks, where, PLACED_KEYS, problems), where, problems));
    }

    /**
     * What is written for each state. What picked and locked do not say is as in unlocked, and what is written directly
     * in the section is for all of them.
     *
     * @param base what counts where the section says nothing
     */
    private static Map<State, Map<String, Object>> looks(Map<String, Object> written, Map<State, Map<String, Object>> base, String where,
                                                         Set<String> others, List<String> problems) {
        Map<String, Object> all = new HashMap<>(written);
        others.forEach(all::remove);
        for (State state : State.values()) all.remove(state.key);
        check(all, where, Set.of(), problems);

        Map<State, Map<String, Object>> looks = new EnumMap<>(State.class);
        for (State state : State.values()) {
            Map<String, Object> look = new HashMap<>(base.getOrDefault(state, Map.of()));
            look.putAll(all);
            if (state != State.UNLOCKED && base.isEmpty()) look.putAll(looks.get(State.UNLOCKED));
            if (written.get(state.key) instanceof ConfigurationSection own) {
                Map<String, Object> values = own.getValues(false);
                check(values, where + "." + state.key, Set.of(), problems);
                look.putAll(values);
            }
            looks.put(state, look);
        }
        return looks;
    }

    private static Map<State, MenuItem> parse(Map<State, Map<String, Object>> looks, String where, List<String> problems) {
        Map<State, MenuItem> items = new EnumMap<>(State.class);
        looks.forEach((state, look) -> items.put(state, MenuItem.read(look, where + "." + state.key, problems)));
        return items;
    }

    private static void check(Map<String, Object> written, String where, Set<String> others, List<String> problems) {
        for (String key : written.keySet()) {
            if (!MenuItem.KEYS.contains(key) && !others.contains(key) && !IGNORED.contains(key)) {
                problems.add(where + ": there is no setting called '" + key + "'");
            }
        }
    }

    /** {@code 4}, {@code 0-8}, or a list of those. */
    private static List<Integer> slots(@Nullable Object written, int size, String where, List<String> problems) {
        List<Integer> slots = new ArrayList<>();
        for (Object one : written instanceof List<?> list ? list : written == null ? List.of() : List.of(written)) {
            Matcher range = RANGE.matcher(String.valueOf(one).trim());
            int from = range.matches() ? Integer.parseInt(range.group(1)) : -1;
            int to = from < 0 || range.group(2) == null ? from : Integer.parseInt(range.group(2));
            if (from < 0 || to < from || to >= size) {
                problems.add(where + ": '" + one + "' is not a slot, they go from 0 to " + (size - 1));
                continue;
            }
            for (int slot = from; slot <= to; slot++) slots.add(slot);
        }
        return slots;
    }
}
