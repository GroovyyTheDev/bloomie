package dev.bloomie.menu;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dev.bloomie.BloomiePlugin;
import dev.bloomie.Text;
import dev.bloomie.hooks.Values;
import dev.bloomie.style.Colors;
import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.command.CommandException;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A menu a player has open. The file it is made from says what is in it. */
public final class StyleMenu implements InventoryHolder {

    /** What is in a slot. The style is null for the other items. */
    private record Shown(MenuItem look, @Nullable Style style) {
        boolean isSame(@Nullable Shown other) {
            return other != null && other.look == look && other.style == style;
        }
    }

    /** What the files write as {title} becomes the tag {@code <bloomie_title>}, so nothing in a value is read again. */
    private static final Pattern VALUE = Pattern.compile("\\{(title|sample|name|player|id|permission|page|pages)}");

    private final BloomiePlugin plugin;
    private final Player player;
    private final Layout layout;
    private final Inventory inventory;
    private final Shown[] shown;
    private int page;
    /** The page the items in the menu were made for, because {page} can be in their texts. */
    private int drawnPage;
    private int pages = 1;

    private StyleMenu(BloomiePlugin plugin, Player player, Layout layout) {
        this.plugin = plugin;
        this.player = player;
        this.layout = layout;
        shown = new Shown[layout.size()];
        inventory = Bukkit.createInventory(this, layout.size(), text(layout.title(), null));
    }

    public static void open(BloomiePlugin plugin, Player player, Layout layout) {
        StyleMenu menu = new StyleMenu(plugin, player, layout);
        menu.draw();
        player.openInventory(menu.inventory);
        // values of other plugins change, and styles are bought
        player.getScheduler().runAtFixedRate(plugin, task -> {
            if (menu.isOpen()) menu.draw();
            else task.cancel();
        }, null, 20, 20);
    }

    private boolean isOpen() {
        return isOpen(player) && player.getOpenInventory().getTopInventory().getHolder() == this;
    }

    /** Whether a player looks at any menu of Bloomie. */
    public static boolean isOpen(Player player) {
        Inventory top = player.getOpenInventory().getTopInventory();
        return top != null && top.getHolder() instanceof StyleMenu;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private void draw() {
        int pagesBefore = pages;
        Shown[] now = new Shown[shown.length];
        // the ones they can use come first
        Map<Boolean, List<Style>> loose = layout.loose(plugin.config()).stream()
                .collect(Collectors.partitioningBy(style -> plugin.config().mayUse(player, layout.kind(), style)));
        List<Style> styles = Stream.concat(loose.get(true).stream(), loose.get(false).stream()).toList();
        int perPage = layout.styleSlots().size();
        pages = layout.pages(styles.size());
        page = Math.min(page, pages - 1);
        for (int i = 0; i < perPage && page * perPage + i < styles.size(); i++) {
            Style style = styles.get(page * perPage + i);
            Shown item = new Shown(layout.looks().get(state(style)), style);
            if (visible(item)) now[layout.styleSlots().get(i)] = item;
        }
        for (Layout.Placed place : layout.items()) {
            if (place.page() != 0 && place.page() != page + 1) continue;
            Style style = place.style() == null ? null : plugin.config().style(place.style());
            if (place.style() != null && style == null) continue;
            Shown item = new Shown(place.looks().get(style == null ? Layout.State.UNLOCKED : state(style)), style);
            if (!visible(item)) continue;
            for (int slot : place.slots()) {
                if (now[slot] == null) now[slot] = item;
            }
        }
        boolean turned = page != drawnPage || pages != pagesBefore;
        for (int slot = 0; slot < now.length; slot++) {
            Shown item = now[slot];
            if (item == null) inventory.setItem(slot, null);
            else if (turned || !item.isSame(shown[slot]) || item.look.isLive()) inventory.setItem(slot, item(item));
            shown[slot] = item;
        }
        drawnPage = page;
    }

    private Layout.State state(Style style) {
        Style worn = plugin.wardrobe().worn(player, layout.kind());
        if (worn != null && worn.id().equals(style.id())) return Layout.State.PICKED;
        return plugin.config().mayUse(player, layout.kind(), style) ? Layout.State.UNLOCKED : Layout.State.LOCKED;
    }

    private boolean visible(Shown item) {
        if (item.style == null) {
            if (item.look.does(Action.Type.PREVIOUS) && page == 0) return false;
            if (item.look.does(Action.Type.NEXT) && page + 1 >= pages) return false;
            if (item.look.does(Action.Type.OFF) && plugin.wardrobe().worn(player, layout.kind()) == null) return false;
        }
        return item.look.view().met(player, text -> plain(text, item.style));
    }

    private ItemStack item(Shown item) {
        if (!item.look.texts().allMatch(this::isForEveryone)) return make(item);
        return plugin.readyItems().item(item.look, item.style, page, pages, () -> make(item));
    }

    /** Whether nothing about the player is in it. */
    private boolean isForEveryone(String written) {
        return written.indexOf('%') < 0 && !written.contains("{name}") && !written.contains("{player}")
                && (layout.kind() != Kind.NAME || !written.contains("{sample}"));
    }

    private ItemStack make(Shown item) {
        MenuItem look = item.look;
        ItemStack stack = stack(look.material() == null ? null : plain(look.material(), item.style), item.style);
        stack.setAmount(look.amount());
        stack.editMeta(meta -> {
            if (look.name() != null) meta.displayName(upright(text(look.name(), item.style)));
            meta.lore(look.lore().stream().map(line -> upright(text(line, item.style))).toList());
            if (look.glow()) meta.setEnchantmentGlintOverride(true);
            if (look.modelData() != null) meta.setCustomModelData(look.modelData());
            if (look.model() != null) meta.setItemModel(look.model());
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
            if (item.style != null) dye(meta, item.style);
        });
        return stack;
    }

    private ItemStack stack(@Nullable String material, @Nullable Style style) {
        if (material == null) {
            Material icon = style == null ? Material.STONE : style.icon();
            return new ItemStack(icon == null ? Material.POTION : icon);
        }
        if (MenuItem.isHead(material)) {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile(material.substring(material.indexOf('-') + 1), material.startsWith("base"))));
            return head;
        }
        Material found = Material.matchMaterial(material);
        return new ItemStack(found == null || !found.isItem() || found.isAir() ? Material.STONE : found);
    }

    private @Nullable PlayerProfile profile(String value, boolean texture) {
        if (texture) {
            PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)));
            profile.setProperty(new ProfileProperty("textures", value));
            return profile;
        }
        if (value.equalsIgnoreCase(player.getName())) return player.getPlayerProfile();
        return value.matches("\\w{1,16}") ? Bukkit.createProfile(value) : null;
    }

    /** Bottles and leather get the colour of the style. */
    private static void dye(ItemMeta meta, Style style) {
        List<TextColor> colors = Colors.in(style.title());
        Color color = Color.fromRGB(colors.isEmpty() ? 0xffffff : Colors.brightest(colors).value());
        if (meta instanceof PotionMeta bottle) bottle.setColor(color);
        if (meta instanceof LeatherArmorMeta leather) leather.setColor(color);
    }

    /** The game writes the texts of items in italics unless they say otherwise. */
    private static Component upright(Component text) {
        return text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private Component text(String written, @Nullable Style style) {
        if (!isForEveryone(written)) return parse(written, style);
        return plugin.readyItems().text(written, style, page, pages, () -> parse(written, style));
    }

    private Component parse(String written, @Nullable Style style) {
        List<TagResolver> tags = new ArrayList<>();
        if (written.indexOf('{') >= 0) {
            boolean name = layout.kind() == Kind.NAME;
            for (Map.Entry<String, String> value : values(style).entrySet()) tags.add(Placeholder.unparsed("bloomie_" + value.getKey(), value.getValue()));
            String plainName = plugin.wardrobe().plainName(player);
            Component sample = name ? Component.text(plainName) : plugin.messages().component("sample");
            tags.add(Placeholder.unparsed("bloomie_name", plainName));
            tags.add(Placeholder.component("bloomie_sample", style == null ? sample : style.paint(sample)));
            tags.add(Placeholder.component("bloomie_title", style == null ? Component.empty() : style.title()));
        }
        String filled = Values.fill(player, VALUE.matcher(written).replaceAll("<bloomie_$1>"), Text::looksOnly);
        return Text.parse(filled, tags.toArray(new TagResolver[0]));
    }

    private Map<String, String> values(@Nullable Style style) {
        return Map.of("player", player.getName(), "page", String.valueOf(page + 1), "pages", String.valueOf(pages),
                "id", style == null ? "" : style.id(), "permission", style == null ? "" : style.permission(layout.kind()));
    }

    /** For commands and permissions. A nickname can be anything, so it is not one of the values here. */
    private String plain(String written, @Nullable Style style) {
        String text = written;
        if (text.indexOf('{') >= 0) {
            for (Map.Entry<String, String> value : values(style).entrySet()) text = text.replace("{" + value.getKey() + "}", value.getValue());
        }
        return Values.fill(player, text, value -> value.replaceAll("§.|[\\r\\n]", ""));
    }

    public void click(int slot, ClickType type) {
        Shown clicked = slot < 0 || slot >= shown.length ? null : shown[slot];
        List<Action> actions = clicked == null ? null : clicked.look.clicks().get(type);
        // one at a time, in all menus, or something for one use could be taken several times before its commands have run
        if (actions == null || actions.isEmpty() && clicked.look().click().otherwise().isEmpty() || !plugin.clicking().add(player.getUniqueId())) return;
        Runnable done = () -> plugin.clicking().remove(player.getUniqueId());
        // not while the server still works on the click
        boolean comes = player.getScheduler().execute(plugin, () -> {
            try {
                if (isOpen() && visible(clicked)) {
                    boolean allowed = clicked.look.click().met(player, text -> plain(text, clicked.style));
                    for (Action action : allowed ? actions : clicked.look.click().otherwise()) run(action, clicked.style);
                }
                if (isOpen()) draw();
            } finally {
                // after the commands of the console, which wait there as well
                Bukkit.getGlobalRegionScheduler().execute(plugin, done);
            }
        }, done, 1);
        if (!comes) done.run();
    }

    private void run(Action action, @Nullable Style style) {
        switch (action.type()) {
            case PLAYER -> player.performCommand(plain(action.value(), style));
            case CONSOLE -> {
                String command = plain(action.value(), style);
                Bukkit.getGlobalRegionScheduler().execute(plugin, () -> console(command));
            }
            case MESSAGE -> player.sendMessage(text(action.value(), style));
            case BROADCAST -> Bukkit.broadcast(text(action.value(), style));
            case SOUND -> play(Action.sound(action.value()));
            case MENU -> {
                Layout other = plugin.menu(action.value());
                if (other == null) plugin.getLogger().warning("There is no menu called '" + action.value() + "'.");
                else open(plugin, player, other);
            }
            case CLOSE -> player.closeInventory();
            case PICK -> {
                if (style != null) plugin.pick(player, layout.kind(), state(style) == Layout.State.PICKED ? null : style);
            }
            case OFF -> plugin.pick(player, layout.kind(), null);
            case NEXT -> page = Math.min(page + 1, pages - 1);
            case PREVIOUS -> page = Math.max(page - 1, 0);
        }
    }

    private void console(String command) {
        try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) plugin.getLogger().warning("There is no command '" + command + "'.");
        } catch (CommandException e) {
            plugin.getLogger().warning("'" + command + "' does not work: " + e.getMessage());
        }
    }

    private void play(@Nullable Sound sound) {
        if (sound != null) player.playSound(sound);
    }
}
