package dev.bloomie;

import dev.bloomie.menu.Layout;
import dev.bloomie.menu.StyleMenu;
import dev.bloomie.style.Kind;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import net.kyori.adventure.chat.SignedMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.meta.PotionMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.ThrowingConsumer;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
        server.addSimpleWorld("world");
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
    void theCommandsForLuckPermsAreThereWithoutASetting() {
        assertEquals("lp user <player> permission set <permission> true", plugin.config().giveCommand);
        assertEquals("lp user <player> permission unset <permission>", plugin.config().takeCommand);
    }

    @Test
    void pickAndTurnOff() {
        player.performCommand("chatcolor ocean");
        assertEquals("ocean", worn(Kind.CHAT));
        assertNull(worn(Kind.NAME));
        player.nextComponentMessage();
        player.performCommand("chatcolor off");
        assertNull(worn(Kind.CHAT));
        assertTrue(plain(player.nextComponentMessage()).endsWith("Your messages are back to normal."));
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
    void aGroupWinsOverTheDefault() throws IOException {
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
    void ranksAndNicknamesStay() {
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
    void menusOfSeveralPlayersDoNotMixUp() throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "menus/own.yml").toPath(), """
                menu_title: "{player}"
                size: 9
                type: name
                styles: { slots: 0, unlocked: { display_name: "{title}", lore: ["{sample}"] } }
                items:
                  who: { material: stone, slot: 7, display_name: "{name}" }
                  same: { material: stone, slot: 8, display_name: "all" }
                """);
        assertTrue(plugin.reload());
        PlayerMock other = server.addPlayer("Alex");
        for (PlayerMock one : List.of(player, other, player)) {
            StyleMenu.open(plugin, one, plugin.menu("own"));
            var items = one.getOpenInventory().getTopInventory();
            assertEquals(one.getName(), plain(one.getOpenInventory().title()));
            assertEquals(one.getName(), plain(items.getItem(0).lore().getFirst()));
            assertEquals(one.getName(), plain(items.getItem(7).getItemMeta().displayName()));
            assertEquals("all", plain(items.getItem(8).getItemMeta().displayName()));
            items.getItem(8).setAmount(5); // what happens to it in one menu stays there
            items.setItem(8, null);
        }
        StyleMenu.open(plugin, other, plugin.menu("own"));
        assertEquals(1, other.getOpenInventory().getTopInventory().getItem(8).getAmount());
    }

    @Test
    void aReloadChangesTheItemsOfMenus() throws IOException {
        player.performCommand("chatcolor");
        Path file = new File(plugin.getDataFolder(), "messages.yml").toPath();
        Files.writeString(file, Files.readString(file).replace("This is how your messages look", "Another example"));
        assertTrue(plugin.reload());
        player.performCommand("chatcolor");
        assertEquals("Another example", plain(player.getOpenInventory().getTopInventory().getItem(0).lore().getFirst()));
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
        assertFalse(board.getEntryTeam("Steve").canSeeFriendlyInvisibles());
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
    void aClickInTheMenuPicksAStyle() {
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
                  a: { material: dimond, slot: 99999999999, click_commands: ["pick", "[player]", "[sound] no.%"], item_flags: [] }
                  b: { style: nope, slot: 1, view_requirement: { requirements: { x: { type: magic } } } }
                """));
        Layout.read(file, Kind.CHAT, plugin.config(), problems);
        String all = String.join("\n", problems);
        for (String part : List.of("size has to be", "'colour'", "'dimond'", "'99999999999' is not a slot", "'pick' has to start",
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

    private String chat() {
        StringBuilder all = new StringBuilder();
        for (Component line = player.nextComponentMessage(); line != null; line = player.nextComponentMessage()) all.append(plain(line)).append('\n');
        return all.toString();
    }

    @Test
    void reloadShowsTheMistakesInTheChat() throws IOException {
        player.setOp(true);
        chat();
        config("need-permision: false\nnames: { tabs: false }");
        player.performCommand("bloomie reload");
        String said = chat();
        assertTrue(said.contains("mistakes in the files: 2\n- config.yml: "), said);
        assertEquals(3, said.lines().count(), said);

        Files.writeString(new File(plugin.getDataFolder(), "styles.yml").toPath(), "mint: red\nocean: [red\nrose: pink\n");
        player.performCommand("bloomie reload");
        said = chat();
        assertTrue(said.contains("nothing changed") && said.contains("- styles.yml cannot be read: ") && said.contains("The mistake is in line 3"), said);

        Files.writeString(new File(plugin.getDataFolder(), "styles.yml").toPath(), "ocean: [#00c6ff, #0072ff]\n");
        player.performCommand("bloomie reload");
        said = chat();
        assertTrue(said.contains("- styles.yml: a colour needs quotes, in line 1"), said);
        assertFalse(said.contains("cannot be read: "), said);
    }

    @Test
    void createAddsAStyle() throws IOException {
        player.setOp(true);
        chat();
        Path file = plugin.getDataFolder().toPath().resolve("styles.yml");
        String before = Files.readString(file);
        player.performCommand("bloomie create Dusk #FF512F gold bold repeat");
        String said = chat();
        assertTrue(said.contains("Made the style Dusk. Its permissions are bloomie.chat.dusk and bloomie.name.dusk."), said);
        assertEquals(before + "dusk: { colors: [\"#ff512f\", \"#ffaa00\"], bold: true, pattern: repeat }\n", Files.readString(file));
        assertEquals(List.of(), plugin.problems());
        player.performCommand("chatcolor dusk");
        assertEquals("dusk", worn(Kind.CHAT));

        player.performCommand("bloomie create no rainbow");
        player.performCommand("bloomie create 2024 #ff7aa8");
        assertTrue(Files.readString(file).endsWith("\"no\": rainbow\n\"2024\": \"#ff7aa8\"\n"));
        assertNotNull(plugin.config().style("no"));
        assertNotNull(plugin.config().style("2024"));
        chat();
    }

    @Test
    void createChangesNothingIfItCannotWork() throws IOException {
        player.setOp(true);
        chat();
        Path file = plugin.getDataFolder().toPath().resolve("styles.yml");
        String before = Files.readString(file);
        for (String wrong : List.of("ocean red", "off red", "a:b red", "dusk", "dusk bold", "dusk reddish")) player.performCommand("bloomie create " + wrong);
        assertEquals(before, Files.readString(file));

        // written into the file by hand, and not read yet
        Files.writeString(file, before + "dusk: red");
        chat();
        player.performCommand("bloomie create dusk blue");
        assertTrue(chat().contains("styles.yml was not changed"));
        assertEquals(before + "dusk: red", Files.readString(file));
        player.performCommand("bloomie create dawn blue");
        assertEquals(before + "dusk: red\ndawn: \"#5555ff\"\n", Files.readString(file));

        Files.writeString(file, "mint: [red\n");
        player.performCommand("bloomie create night blue");
        assertEquals("mint: [red\n", Files.readString(file));

        player.setOp(false);
        player.performCommand("bloomie create night blue");
        assertEquals("mint: [red\n", Files.readString(file));
    }

    @Test
    void giveOnlyTakesPlayerNames() {
        player.setOp(true);
        player.nextComponentMessage();
        player.performCommand("bloomie give x;y chat ocean");
        assertTrue(plain(player.nextComponentMessage()).contains("no player called x;y"));
    }

    @Test
    void theOffMessageOfAnOldFileStays() throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "messages.yml").toPath(), "chat:\n  off: \"Plain again\"\n");
        assertTrue(plugin.reload());
        player.performCommand("chatcolor off");
        assertTrue(plain(player.nextComponentMessage()).endsWith("Plain again"));
    }

    @Test
    void aDefaultStyleCanBePickedAgain() throws IOException {
        config("default: { chat: mint }");
        player.performCommand("chatcolor off");
        player.performCommand("chatcolor mint");
        assertEquals("mint", worn(Kind.CHAT));
        player.performCommand("chatcolor ocean");
        assertEquals("mint", worn(Kind.CHAT));
    }

    @Test
    void aStyleThatIsTakenAwayCountsMoreThanAllOfThem() throws IOException {
        config("need-permission: true");
        player.addAttachment(plugin, "bloomie.chat.*", true);
        player.addAttachment(plugin, "bloomie.chat.ocean", false);
        player.performCommand("chatcolor mint");
        player.performCommand("chatcolor ocean");
        assertEquals("mint", worn(Kind.CHAT));
    }

    @Test
    void playersAreUpdatedAfterTheDeathScreen() throws IOException {
        config("need-permission: true");
        // a repeating task ends when its player is on the death screen for too long
        PlayerMock dying = new PlayerMock(server, "Alex") {
            @Override
            public EntityScheduler getScheduler() {
                EntityScheduler real = super.getScheduler();
                return (EntityScheduler) Proxy.newProxyInstance(EntityScheduler.class.getClassLoader(), new Class<?>[]{EntityScheduler.class},
                        (self, method, values) -> method.getName().equals("runAtFixedRate") ? null : method.invoke(real, values));
            }
        };
        server.addPlayer(dying);
        var permission = dying.addAttachment(plugin, "bloomie.chat.ocean", true);
        dying.performCommand("chatcolor ocean");
        assertEquals("ocean", plugin.wardrobe().worn(dying, Kind.CHAT).id());
        dying.removeAttachment(permission);
        server.getScheduler().performTicks(45);
        assertNull(plugin.wardrobe().worn(dying, Kind.CHAT));
    }

    @Test
    void aReloadOnlySendsNamesThatChanged() throws IOException {
        AtomicInteger sent = new AtomicInteger();
        PlayerMock alex = new PlayerMock(server, "Alex") {
            @Override
            public void playerListName(Component name) {
                super.playerListName(name);
                sent.incrementAndGet();
            }
        };
        server.addPlayer(alex);
        alex.performCommand("namecolor ocean");
        assertEquals(1, sent.get());
        config("need-permission: false");
        plugin.wardrobe().update(alex);
        assertEquals(1, sent.get());

        Files.writeString(new File(plugin.getDataFolder(), "styles.yml").toPath(), "ocean: red");
        config("need-permission: false");
        plugin.wardrobe().update(alex);
        assertEquals(2, sent.get());
        assertEquals(Component.text("Alex", NamedTextColor.RED), alex.playerListName());
    }

    @Test
    void whereANameShowsFollowsAReload() throws IOException {
        player.addAttachment(plugin, "bloomie.custom.name", true);
        player.performCommand("namecolor #ff0000");
        TextColor red = TextColor.color(0xff0000);
        assertEquals(Component.text("Steve", red), player.playerListName());
        config("names: { tab: false }");
        assertEquals(Component.text("Steve"), player.playerListName());
        assertEquals(Component.text("Steve", red), player.displayName());

        config("need-permission: false");
        player.performCommand("namecolor rose");
        assertEquals(TextColor.color(0xff7aa8), player.playerListName().color());
        config("names: { tab: false }\nneed-permission: false");
        assertEquals(Component.text("Steve"), player.playerListName());
        assertEquals("rose", worn(Kind.NAME));
    }

    /** What the server would send for a message, after a plugin that comes before or after Bloomie. */
    private Component chat(Component message, EventPriority priority, Consumer<AsyncChatEvent> other) {
        server.getPluginManager().registerEvent(AsyncChatEvent.class, new Listener() {
        }, priority, (listener, event) -> other.accept((AsyncChatEvent) event), plugin);
        AsyncChatEvent event = new AsyncChatEvent(true, player, new HashSet<>(Set.of(player)), ChatRenderer.defaultRenderer(), message, message,
                SignedMessage.system(plain(message), message));
        try {
            CompletableFuture.runAsync(() -> server.getPluginManager().callEvent(event)).join();
        } finally {
            HandlerList.unregisterAll();
        }
        return event.renderer().render(player, player.displayName(), event.message(), player);
    }

    @Test
    void anOldNameFromTheChatPluginIsReplaced() {
        Component before = player.displayName();
        player.performCommand("namecolor ocean");
        Component painted = player.displayName();
        // the same priority as Bloomie, and later
        chat(Component.text("hi"), EventPriority.LOWEST, event -> player.displayName(before));
        assertEquals(painted, player.displayName());
    }

    @Test
    void theFormatOfTheGameStays() {
        player.performCommand("chatcolor ocean");
        chat(Component.text("hi"), EventPriority.MONITOR, event -> assertInstanceOf(ChatRenderer.Default.class, event.renderer()));
    }

    @Test
    void aMentionKeepsItsColorInAnotherFormat() {
        player.performCommand("chatcolor mint");
        Component mention = Component.text("@Alex", NamedTextColor.GOLD);
        Component line = chat(Component.text("hi ").append(mention).append(Component.text(" hello")), EventPriority.NORMAL,
                event -> event.renderer(ChatRenderer.viewerUnaware((from, name, text) -> Component.text("Steve: ").append(text))));
        assertEquals("Steve: hi @Alex hello", plain(line));
        assertTrue(line.contains(mention, Component.EQUALS), line.toString());
        assertTrue(line.contains(Component.text(" hello", TextColor.color(0x7dffc4)), Component.EQUALS), line.toString());
    }

    private final List<String> ran = new ArrayList<>();

    /** An item for one use: the first command gives the permission that ends it. */
    private StyleMenu openOnce(String requirement) throws IOException {
        var permissions = player.addAttachment(plugin);
        for (String name : List.of("claimed", "payout")) {
            server.getCommandMap().register("test", new Command(name) {
                @Override
                public boolean execute(CommandSender sender, String label, String[] args) {
                    if (name.equals("claimed")) permissions.setPermission("claimed", true);
                    else ran.add(name);
                    return true;
                }
            });
        }
        return openMenu("""
                size: 9
                items:
                  once:
                    material: diamond
                    slot: 0
                    %s: { requirements: { fresh: { type: "!has permission", permission: claimed } } }
                    click_commands: ["[console] claimed", "[console] payout"]
                """.formatted(requirement));
    }

    @Test
    void severalClicksInOneTickCountOnce() throws IOException {
        StyleMenu menu = openOnce("click_requirement");
        for (int i = 0; i < 10; i++) menu.click(0, ClickType.LEFT);
        server.getScheduler().performTicks(10);
        assertEquals(List.of("payout"), ran);
    }

    @Test
    void aClickInAMenuThatIsNotOpenAnyMoreDoesNothing() throws IOException {
        StyleMenu menu = openOnce("click_requirement");
        menu.click(0, ClickType.LEFT);
        StyleMenu.open(plugin, player, plugin.menu("vip"));
        server.getScheduler().performTicks(10);
        assertEquals(List.of(), ran);
        assertEquals(Set.of(), plugin.clicking());
    }

    @Test
    void anItemThatIsGoneCannotBeClicked() throws IOException {
        StyleMenu menu = openOnce("view_requirement");
        for (int i = 0; i < 5; i++) {
            menu.click(0, ClickType.LEFT);
            server.getScheduler().performTicks(3);
        }
        assertEquals(List.of("payout"), ran);
    }

    @Test
    void anErrorDoesNotEndTheMenus() throws IOException {
        server.getCommandMap().register("test", new Command("broken") {
            @Override
            public boolean execute(CommandSender sender, String label, String[] args) {
                ran.add("broken");
                throw new IllegalStateException("broken");
            }
        });
        StyleMenu menu = openMenu("size: 9\nitems: { a: { material: stone, slot: 0, click_commands: \"[player] broken\" } }");
        for (int i = 0; i < 2; i++) {
            menu.click(0, ClickType.LEFT);
            try {
                server.getScheduler().performTicks(3);
            } catch (RuntimeException e) {
                // MockBukkit passes it on, a server writes it to the console
                server.getScheduler().performTicks(3);
            }
        }
        assertEquals(List.of("broken", "broken"), ran);
        assertEquals(Set.of(), plugin.clicking());
    }

    @Test
    void anItemThatNeverShowsIsNamed() {
        List<String> problems = new ArrayList<>();
        Layout.read(YamlConfiguration.loadConfiguration(new StringReader("""
                size: 9
                items:
                  first: { material: stone, slot: 0 }
                  filler: { material: glass_pane, slots: 0-8 }
                  hidden: { material: stone, slot: 4 }
                  shown: { material: stone, slot: 5, priority: 1 }
                """)), Kind.CHAT, plugin.config(), problems);
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().startsWith("items.hidden never shows, because items.filler"), problems.toString());
    }

    private void assertNamed(String... parts) {
        String all = String.join("\n", plugin.problems());
        for (String part : parts) assertTrue(all.contains(part), part + " in " + all);
        assertEquals(parts.length, plugin.problems().size(), all);
    }

    @Test
    void mistakesInTheConfigAreNamed() throws IOException {
        config("""
                need-permision: false
                need-permission: nope
                names: { tabs: false }
                default: mint
                groups:
                  vip: { names: sunset }
                  name: sunset
                database: { port: abc }
                """);
        assertNamed("'need-permision'", "need-permission has to be true or false without quotes, not 'nope'", "names: there is no setting called 'tabs'",
                "default: this does nothing", "groups.vip: there is no setting called 'names'", "groups.name: this does nothing", "not 'abc'");
        Files.delete(new File(plugin.getDataFolder(), "config.yml").toPath()); // that is how it comes
        assertTrue(plugin.reload());
        assertNamed();
    }

    @Test
    void aMenuThatIsNotThereIsNamed() throws IOException {
        openMenu("size: 9\nitems: { a: { material: stone, slot: 0, click_commands: [\"[menu] name\", \"[menu] nope\", \"[menu] %x%\"] } }");
        assertNamed("menus/vip.yml: there is no menu called 'nope'");
    }

    @Test
    void colorsWithoutQuotesInAListAreNamed() throws IOException {
        Files.writeString(new File(plugin.getDataFolder(), "styles.yml").toPath(), "mint: red\nocean: [#00c6ff, #0072ff]\n");
        assertFalse(plugin.reload());
        assertNamed("styles.yml: a colour needs quotes, in line 2: ocean: [\"#00c6ff\", \"#0072ff\"]");
    }

    @Test
    void resetSaysThatAPlayerIsAway() {
        server.addPlayer("Alex").disconnect();
        player.setOp(true);
        player.nextComponentMessage();
        player.performCommand("bloomie reset Alex");
        assertTrue(plain(player.nextComponentMessage()).endsWith("Alex has to be online for this."));
    }

    private static final String DATABASE = "need-permission: false\ndatabase: { enabled: true, name: %s }\n";

    /** The database has a thread of its own. */
    private void waitFor(BooleanSupplier something) {
        for (int i = 0; i < 300 && !something.getAsBoolean(); i++) {
            server.getScheduler().performTicks(1);
            LockSupport.parkNanos(10_000_000);
        }
        assertTrue(something.getAsBoolean());
    }

    private void withDatabase(ThrowingConsumer<FakeDatabase> test) throws Throwable {
        FakeDatabase database = FakeDatabase.start();
        try {
            test.accept(database);
        } finally {
            database.stop();
        }
    }

    @Test
    void aChatColorLeavesTheNameColorInTheDatabase() throws Throwable {
        withDatabase(database -> {
            String[] row = {"mint", "sunset"};
            database.rows.put(player.getUniqueId().toString(), row);
            config(DATABASE.formatted("a"));
            player.performCommand("chatcolor ocean"); // before the database has answered
            waitFor(() -> "sunset".equals(worn(Kind.NAME)));
            assertEquals("ocean", worn(Kind.CHAT));
            assertEquals(List.of("ocean", "sunset"), List.of(row));
        });
    }

    @Test
    void whatWasPickedBeforeGoesIntoTheDatabase() throws Throwable {
        withDatabase(database -> {
            player.performCommand("chatcolor ocean");
            player.performCommand("namecolor sunset");
            config(DATABASE.formatted("a"));
            waitFor(() -> database.rows.containsKey(player.getUniqueId().toString()));
            assertEquals(List.of("ocean", "sunset"), List.of(database.rows.get(player.getUniqueId().toString())));
        });
    }

    @Test
    void aPickWithoutTheDatabaseSurvivesARestart() throws Throwable {
        withDatabase(database -> {
            String[] row = {"mint", "sunset"};
            database.rows.put(player.getUniqueId().toString(), row);
            config(DATABASE.formatted("a"));
            waitFor(() -> "mint".equals(worn(Kind.CHAT)));
            database.away = true;
            player.performCommand("chatcolor ocean");
            server.getPluginManager().disablePlugin(plugin);
            database.away = false;
            server.getPluginManager().enablePlugin(plugin);
            waitFor(() -> "ocean".equals(row[0]));
            server.getScheduler().performTicks(5);
            assertEquals("ocean", worn(Kind.CHAT));
            assertEquals("sunset", worn(Kind.NAME));
            // once it is in the database, a later start does not send it again
            waitFor(() -> !new File(plugin.getDataFolder(), "unsaved-picks.txt").exists());
        });
    }

    @Test
    void aPickGoesToTheNextDatabaseWhenTheLoginChanges() throws Throwable {
        withDatabase(database -> {
            database.away = true;
            config(DATABASE.formatted("wrong"));
            player.performCommand("chatcolor ocean");
            database.rows.put(player.getUniqueId().toString(), new String[]{"mint", "sunset"});
            database.away = false;
            config(DATABASE.formatted("right"));
            waitFor(() -> "sunset".equals(worn(Kind.NAME)));
            assertEquals("ocean", worn(Kind.CHAT));
            assertEquals("ocean", database.rows.get(player.getUniqueId().toString())[0]);
        });
    }

    @Test
    void aRefusedPickDoesNotHoldUpTheOthers() throws Throwable {
        withDatabase(database -> {
            config(DATABASE.formatted("a"));
            database.refused = "ocean";
            player.performCommand("chatcolor ocean");
            PlayerMock alex = new PlayerMock(server, "Alex");
            database.rows.put(alex.getUniqueId().toString(), new String[]{"mint", "sunset"});
            server.addPlayer(alex);
            waitFor(() -> plugin.wardrobe().worn(alex, Kind.CHAT) != null);
            assertEquals("ocean", worn(Kind.CHAT));
        });
    }
}
