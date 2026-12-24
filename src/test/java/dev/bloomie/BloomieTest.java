package dev.bloomie;

import dev.bloomie.menu.Layout;
import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Kind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.meta.PotionMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BloomieTest {

    private ServerMock server;
    private BloomiePlugin plugin;
    private PlayerMock player;

    @BeforeEach
    void start() throws IOException {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(BloomiePlugin.class);
        player = server.addPlayer("Steve");
        config("need-permission: false");
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    private void config(String text) throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "config.yml").toPath(), text);
        assertTrue(plugin.reload());
        plugin.wardrobe().update(player);
    }

    private String worn(Kind kind) {
        var style = plugin.wardrobe().worn(player, kind);
        return style == null ? null : style.id();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void pickAndTurnOff() {
        player.performCommand("chatcolor ocean");
        assertEquals("ocean", worn(Kind.CHAT));
        assertNull(worn(Kind.NAME));
        player.performCommand("chatcolor off");
        assertNull(worn(Kind.CHAT));
    }

    @Test
    void aStyleNeedsItsPermission() throws IOException {
        Files.delete(new File(plugin.getDataFolder(), "config.yml").toPath()); // that is how it comes
        assertTrue(plugin.reload());
        player.performCommand("chatcolor ocean");
        assertNull(worn(Kind.CHAT));

        var permission = player.addAttachment(plugin, "bloomie.chat.ocean", true);
        player.performCommand("chatcolor ocean");
        assertEquals("ocean", worn(Kind.CHAT));
        player.performCommand("namecolor ocean");
        assertNull(worn(Kind.NAME));

        // it runs out
        player.removeAttachment(permission);
        plugin.wardrobe().update(player);
        assertNull(worn(Kind.CHAT));
    }

    @Test
    void ownColorsNeedPermission() {
        player.performCommand("chatcolor #ff0000 #0000ff");
        assertNull(worn(Kind.CHAT));
        player.addAttachment(plugin, "bloomie.custom.chat", true);
        player.performCommand("chatcolor #FF0000 #0000ff Bold");
        assertEquals("#ff0000 #0000ff bold", worn(Kind.CHAT));
    }

    @Test
    void groupsAndStandards() throws IOException {
        config("""
                default: { chat: mint }
                groups:
                  vip: { chat: ocean, name: sunset }
                """);
        assertEquals("mint", worn(Kind.CHAT));
        player.addAttachment(plugin, "bloomie.group.vip", true);
        plugin.wardrobe().update(player);
        assertEquals("ocean", worn(Kind.CHAT));
        assertEquals("sunset", worn(Kind.NAME));
        // off means nothing, and not the standard one
        player.performCommand("chatcolor off");
        assertNull(worn(Kind.CHAT));
    }

    @Test
    void theNameChangesAndComesBack() {
        Component before = player.displayName();
        player.performCommand("namecolor ocean");
        assertNotEquals(before, player.displayName());
        assertEquals("Steve", plain(player.displayName()));
        assertEquals("Steve", plain(player.playerListName()));
        assertTrue(plugin.wardrobe().name(player, false).startsWith("&#00c6ffS"));
        assertTrue(plugin.wardrobe().name(player, true).toLowerCase().endsWith("</#0072ff>"), plugin.wardrobe().name(player, true));
        player.performCommand("namecolor off");
        assertEquals(before, player.displayName());
        assertEquals("Steve", plugin.wardrobe().name(player, false));
    }

    @Test
    void theNameStaysWhenAnotherPluginPutsTheOldOneBack() {
        Component before = player.displayName();
        player.performCommand("namecolor ocean");
        Component painted = player.displayName();
        player.displayName(before);
        plugin.wardrobe().keepName(player);
        assertEquals(painted, player.displayName());

        // a new nickname is not undone
        player.displayName(Component.text("Bob"));
        plugin.wardrobe().keepName(player);
        assertEquals("Bob", plain(player.displayName()));
    }

    @Test
    void ranksAndNicknames() {
        player.performCommand("namecolor ocean");
        Component rank = Component.text("[Admin] ", NamedTextColor.RED);
        player.displayName(Component.empty().append(rank).append(Component.text("Steve")));
        plugin.wardrobe().update(player);
        assertEquals("[Admin] Steve", plain(player.displayName()));
        assertTrue(player.displayName().children().contains(rank));
        assertFalse(plugin.wardrobe().name(player, false).contains("Admin"));

        player.displayName(Component.text("Bob"));
        plugin.wardrobe().update(player);
        assertEquals("Bob", plain(player.displayName()));
        assertTrue(plugin.wardrobe().name(player, false).startsWith("&#00c6ffB"));

        // one with its own colour stays as it is
        Component own = Component.text("Bob", NamedTextColor.GOLD);
        player.displayName(own);
        plugin.wardrobe().update(player);
        assertEquals(own, player.displayName());
        assertEquals("&6Bob", plugin.wardrobe().name(player, false));

        player.performCommand("namecolor off");
        assertEquals(own, player.displayName());
    }

    @Test
    void aNicknameCannotSmuggleCodesIntoPlaceholders() {
        player.displayName(Component.text("<click:run_command:/op me>&kBob"));
        plugin.wardrobe().update(player);
        assertEquals("click:run_command:/op mekBob", plugin.wardrobe().name(player, false));
        assertEquals("click:run_command:/op mekBob", plugin.wardrobe().name(player, true));
    }

    @Test
    void theMenuShowsWhatIsLocked() throws IOException {
        config("need-permission: true");
        player.addAttachment(plugin, "bloomie.chat.sunset", true);
        player.performCommand("chatcolor");
        var items = player.getOpenInventory().getTopInventory();
        assertEquals(Material.POTION, items.getItem(0).getType()); // unlocked ones come first
        assertEquals("Sunset", plain(items.getItem(0).getItemMeta().displayName()));
        assertEquals(Material.GRAY_DYE, items.getItem(1).getType());
        click((StyleMenu) items.getHolder(), 1);
        assertNull(worn(Kind.CHAT));
    }

    @Test
    void everyStyleHasABottleOfItsColor() {
        player.performCommand("chatcolor");
        var mint = player.getOpenInventory().getTopInventory().getItem(1);
        assertEquals(Color.fromRGB(0x7dffc4), assertInstanceOf(PotionMeta.class, mint.getItemMeta()).getColor());
    }

    @Test
    void theNameAboveTheHead() throws IOException {
        var board = server.getScoreboardManager().getMainScoreboard();
        player.performCommand("namecolor lava");
        assertEquals("bloomie_gold", board.getEntryTeam("Steve").getName());
        player.performCommand("namecolor ruby_glow");
        assertEquals("bloomie_red", board.getEntryTeam("Steve").getName());
        assertEquals("&c", plugin.wardrobe().nameColor(player));
        player.performCommand("namecolor off");
        assertNull(board.getEntryTeam("Steve"));
        assertEquals("", plugin.wardrobe().nameColor(player));

        // someone else's team stays
        board.registerNewTeam("admins").addEntry("Steve");
        player.performCommand("namecolor lava");
        assertEquals("admins", board.getEntryTeam("Steve").getName());
    }

    @Test
    void codesInMessages() {
        assertEquals(NamedTextColor.RED, BloomieListener.readCodes(Component.text("&chello")).color());
        assertEquals(TextDecoration.State.TRUE, BloomieListener.readCodes(Component.text("<b>hello")).decoration(TextDecoration.BOLD));
        assertNull(BloomieListener.readCodes(Component.text("I <3 you & me")));
        assertNull(BloomieListener.readCodes(Component.text("<click:run_command:/op me>hello")));
        assertNull(BloomieListener.readCodes(Component.text("&c")));
    }

    @Test
    void theMenu() {
        player.performCommand("chatcolor");
        StyleMenu menu = assertInstanceOf(StyleMenu.class, player.getOpenInventory().getTopInventory().getHolder());
        click(menu, 1);
        assertEquals("mint", worn(Kind.CHAT));
        assertNotNull(player.getOpenInventory().getTopInventory().getItem(50)); // what turns it off
        menu.click(1, ClickType.DOUBLE_CLICK); // the game sends this after the second of two fast clicks
        server.getScheduler().performTicks(2);
        assertEquals("mint", worn(Kind.CHAT));
        click(menu, 1);
        assertNull(worn(Kind.CHAT));
        click(menu, 48);
        assertEquals("Name colour", plain(player.getOpenInventory().title()));
    }

    private void click(StyleMenu menu, int slot) {
        menu.click(slot, ClickType.LEFT);
        server.getScheduler().performTicks(2);
    }

    private StyleMenu openMenu(String yaml) throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "menus/vip.yml").toPath(), yaml);
        assertTrue(plugin.reload());
        player.setOp(true);
        player.performCommand("bloomie menu vip");
        server.getScheduler().performTicks(2);
        player.setOp(false);
        server.getScheduler().performTicks(25);
        return assertInstanceOf(StyleMenu.class, player.getOpenInventory().getTopInventory().getHolder());
    }

    @Test
    void aMenuOfYourOwn() throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "config.yml").toPath(), "need-permission: true");
        StyleMenu menu = openMenu("""
                menu_title: "&lColours <hotpink>of {player}"
                size: 9
                styles:
                  slots: ["0-1", 3]
                  unlocked: { display_name: "{title}", click_commands: "[pick]" }
                  locked: { material: gray_dye, click_commands: ["[message] <red>{id} is for VIPs"] }
                items:
                  special:
                    style: ocean
                    slot: 4
                    locked: { material: iron_bars, lore: ["&c{permission}"] }
                  hidden:
                    material: diamond
                    slot: 8
                    priority: 1
                    view_requirement: { requirements: { rank: { type: has permission, permission: vip } } }
                  filler: { material: glass_pane, slots: 0-8, display_name: " ", left_click_commands: "[close]" }
                """);
        assertEquals("Colours of Steve", plain(player.getOpenInventory().title()));
        var items = player.getOpenInventory().getTopInventory();
        assertEquals(Material.GRAY_DYE, items.getItem(0).getType());
        assertEquals(Material.GLASS_PANE, items.getItem(2).getType());
        assertEquals(Material.IRON_BARS, items.getItem(4).getType());
        assertEquals("bloomie.chat.ocean", plain(items.getItem(4).lore().getFirst()));
        assertEquals(Material.GLASS_PANE, items.getItem(8).getType());

        click(menu, 4);
        assertNull(worn(Kind.CHAT));
        assertEquals("ocean is for VIPs", plain(player.nextComponentMessage()));

        // the menu follows what the player gets while it is open
        player.addAttachment(plugin, "bloomie.chat.ocean", true);
        player.addAttachment(plugin, "vip", true);
        server.getScheduler().performTicks(25);
        assertEquals(Material.POTION, items.getItem(4).getType());
        assertEquals(Material.DIAMOND, items.getItem(8).getType());
        click(menu, 4);
        assertEquals("ocean", worn(Kind.CHAT));

        menu.click(2, ClickType.RIGHT);
        server.getScheduler().performTicks(2);
        assertInstanceOf(StyleMenu.class, player.getOpenInventory().getTopInventory().getHolder());
        click(menu, 2);
        assertFalse(StyleMenu.isOpen(player));
    }

    @Test
    void moreStylesThanSlotsMakePages() throws IOException {
        StyleMenu menu = openMenu("""
                menu_title: "Page {page} of {pages}"
                size: 18
                styles: { slots: ["1-7", 12], unlocked: { click_commands: "[pick]" } }
                items:
                  back: { material: arrow, slot: 9, click_commands: "[previous]" }
                  more: { material: arrow, slot: 17, display_name: "{page}/{pages}", click_commands: "[next]" }
                  second: { material: emerald, slot: 0, page: 2 }
                  far: { material: diamond, slot: 0, page: 5 }
                """);
        var items = player.getOpenInventory().getTopInventory();
        assertNull(items.getItem(9)); // nothing before the first page
        assertEquals("1/5", plain(items.getItem(17).getItemMeta().displayName()));
        assertNull(items.getItem(0));
        click(menu, 17);
        assertEquals("2/5", plain(items.getItem(17).getItemMeta().displayName()));
        assertEquals(Material.EMERALD, items.getItem(0).getType());
        assertEquals(Material.ARROW, items.getItem(9).getType());
        click(menu, 12); // the 16th style
        assertEquals("candy", worn(Kind.CHAT));
        for (int i = 0; i < 6; i++) click(menu, 17);
        assertEquals(Material.DIAMOND, items.getItem(0).getType());
        assertNull(items.getItem(17));
        click(menu, 9);
        assertNull(items.getItem(0));
    }

    @Test
    void pagesNeedArrows() {
        List<String> problems = new ArrayList<>();
        Layout.read(YamlConfiguration.loadConfiguration(new StringReader("styles: { slots: 0-8 }")), Kind.CHAT, plugin.config(), problems);
        assertEquals(List.of("it has 3 pages, but no item with [next]", "it has 3 pages, but no item with [previous]"), problems);
    }

    @Test
    void aClickCanHaveRequirements() throws IOException {
        StyleMenu menu = openMenu("""
                size: 9
                items:
                  buy:
                    material: emerald
                    slot: 0
                    click_requirement:
                      requirements: { money: { type: ">=", input: "1,500", output: 2000 } }
                      deny_commands: "[message] &cToo poor"
                    click_commands: "[message] Thanks"
                """);
        click(menu, 0);
        assertEquals("Too poor", plain(player.nextComponentMessage()));
        assertNull(player.nextComponentMessage());
    }

    @Test
    void mistakesInAMenuAreNamed() {
        List<String> problems = new ArrayList<>();
        YamlConfiguration file = YamlConfiguration.loadConfiguration(new StringReader("""
                size: 10
                colour: red
                items:
                  a: { material: dimond, slot: 60, click_commands: ["pick", "[player]", "[sound] no.%"], item_flags: [] }
                  b: { style: nope, slot: 1, view_requirement: { requirements: { x: { type: magic } } } }
                """));
        Layout.read(file, Kind.CHAT, plugin.config(), problems);
        String all = String.join("\n", problems);
        for (String part : List.of("size has to be", "'colour'", "'dimond'", "'60' is not a slot", "'pick' has to start",
                "nothing after [player]", "is not a sound", "'nope'", "'magic'")) {
            assertTrue(all.contains(part), part + " in " + all);
        }
        assertFalse(all.contains("item_flags"));
    }

    @Test
    void theMenusThatComeWithItHaveNoMistakes() {
        for (Kind kind : Kind.values()) {
            List<String> problems = new ArrayList<>();
            File file = new File(plugin.getDataFolder(), "menus/" + kind.key + ".yml");
            assertEquals(kind, Layout.read(YamlConfiguration.loadConfiguration(file), Kind.CHAT, plugin.config(), problems).kind());
            assertEquals(List.of(), problems);
        }
    }

    @Test
    void aBrokenFileChangesNothing() throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "styles.yml").toPath(), "a: [");
        assertFalse(plugin.reload());
        assertNotNull(plugin.config().style("ocean"));
    }

    @Test
    void giveOnlyTakesPlayerNames() {
        player.setOp(true);
        player.nextComponentMessage();
        player.performCommand("bloomie give x;y chat ocean");
        assertTrue(plain(player.nextComponentMessage()).contains("no player called x;y"));
    }
}
