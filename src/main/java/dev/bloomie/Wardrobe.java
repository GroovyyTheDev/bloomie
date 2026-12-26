package dev.bloomie;

import dev.bloomie.style.Kind;
import dev.bloomie.style.Style;
import dev.bloomie.style.StyleReader;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * What every player wears. What they picked is saved on the player, and in a database if there is one.
 *
 * <p>Once a second Bloomie looks whether something about a player changed: a permission that ran out, or a nickname. Chat
 * messages and the placeholders for names only read the result.
 */
public final class Wardrobe {

    /** Saved when a player turned their style off, so they do not get the default one instead. */
    private static final String NONE = "none";
    /** Would be read as colours or tags by the plugin that shows a placeholder. */
    private static final Pattern CODES = Pattern.compile("[&§<>\\\\]");
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder().character('&').hexColors().build();

    /** Strict, so it closes the last colour and does not leak into what comes after the name. */
    private static final MiniMessage MINI = MiniMessage.builder().strict(true).build();

    /** Only the thread of the player writes to this, and the others read. */
    private static final class Outfit {
        volatile @Nullable Style chat;
        volatile @Nullable Style name;
        volatile boolean codes;
        volatile String nameLegacy;
        volatile String nameMini;
        volatile String nameColor = "";

        /** The display name from before Bloomie, and the one it made of that. */
        volatile @Nullable Component original;
        volatile @Nullable Component painted;
        /** The settings the name was made with. */
        @Nullable Config config;
        boolean inTab;
        /** What they picked since the database was asked, so its answer is not used for that. */
        final Set<Kind> picked = EnumSet.noneOf(Kind.class);

        Outfit(String name) {
            nameLegacy = name;
            nameMini = name;
        }
    }

    private final BloomiePlugin plugin;
    private final Map<Kind, NamespacedKey> keys;
    private final Map<UUID, Outfit> outfits = new ConcurrentHashMap<>();
    private final HeadNames heads = new HeadNames();
    private volatile @Nullable Database database;

    Wardrobe(BloomiePlugin plugin) {
        this.plugin = plugin;
        keys = Map.of(Kind.CHAT, new NamespacedKey(plugin, "chat"), Kind.NAME, new NamespacedKey(plugin, "name"));
    }

    /** Connects to another database, or to none, if the settings say so. */
    void use(@Nullable Database.Login login) {
        Database old = database;
        if (Objects.equals(old == null ? null : old.login(), login)) return;
        database = login == null ? null : new Database(login, plugin.getLogger(), plugin.getDataPath().resolve("unsaved-picks.txt"));
        Database next = database;
        if (old != null) {
            if (next != null) old.handOver(next);
            old.stop();
        }
        if (next == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (outfits.containsKey(player.getUniqueId())) player.getScheduler().execute(plugin, () -> sync(player), null, 1);
        }
    }

    void join(Player player) {
        Outfit outfit = new Outfit(player.getName());
        outfits.put(player.getUniqueId(), outfit);
        update(player);
        sync(player);
        keepUp(player, outfit);
    }

    /** Not a repeating task, because newer versions of Paper cancel those while a player looks at the death screen. */
    private void keepUp(Player player, Outfit outfit) {
        player.getScheduler().execute(plugin, () -> {
            if (outfits.get(player.getUniqueId()) != outfit) return;
            keepUp(player, outfit);
            update(player);
        }, null, 20);
    }

    /** Asks what the player picked on another server. Until the answer is here they have what they had on this one. */
    private void sync(Player player) {
        Database asked = database;
        Outfit outfit = outfits.get(player.getUniqueId());
        if (asked == null || outfit == null) return;
        outfit.picked.clear();
        asked.load(player.getUniqueId()).thenAccept(saved -> player.getScheduler().execute(plugin, () -> {
            if (asked != database) return;
            Database.Picks here = picks(player);
            for (Kind kind : Kind.values()) {
                if (outfit.picked.contains(kind)) continue;
                if (saved != null) store(player, kind, saved.of(kind));
                else if (here.of(kind) != null) asked.save(player.getUniqueId(), kind, here);
            }
            update(player);
        }, null, 1));
    }

    private Database.Picks picks(Player player) {
        var data = player.getPersistentDataContainer();
        return new Database.Picks(data.get(keys.get(Kind.CHAT), PersistentDataType.STRING), data.get(keys.get(Kind.NAME), PersistentDataType.STRING));
    }

    private void store(Player player, Kind kind, @Nullable String id) {
        if (id == null) player.getPersistentDataContainer().remove(keys.get(kind));
        else player.getPersistentDataContainer().set(keys.get(kind), PersistentDataType.STRING, id);
    }

    /** After a player or an admin changed what is picked. */
    private void changed(Player player, Kind kind) {
        Outfit outfit = outfits.get(player.getUniqueId());
        if (outfit != null) outfit.picked.add(kind);
        Database to = database;
        if (to != null) to.save(player.getUniqueId(), kind, picks(player));
        update(player);
    }

    void quit(Player player) {
        outfits.remove(player.getUniqueId());
        Database asked = database;
        if (asked != null) asked.forget(player.getUniqueId());
        heads.show(player, null);
    }

    /** Gives everyone their own name back. */
    void clear() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Outfit outfit = outfits.remove(player.getUniqueId());
            if (outfit != null && Bukkit.isOwnedByCurrentRegion(player)) rename(player, outfit, null, plugin.config());
        }
        heads.clear();
        Database last = database;
        use(null);
        if (last != null) last.await();
    }

    /** The style a player has now, or null. */
    public @Nullable Style worn(Player player, Kind kind) {
        Outfit outfit = outfits.get(player.getUniqueId());
        return outfit == null ? null : kind == Kind.CHAT ? outfit.chat : outfit.name;
    }

    boolean mayWriteCodes(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        return outfit != null && outfit.codes;
    }

    /** The name or nickname in its colours: with codes such as {@code &#ff7aa8}, or in MiniMessage. */
    public String name(Player player, boolean miniMessage) {
        Outfit outfit = outfits.get(player.getUniqueId());
        if (outfit == null) return player.getName();
        return miniMessage ? outfit.nameMini : outfit.nameLegacy;
    }

    /** The code of the colour above the head of a player, such as {@code &3}, or nothing. */
    public String nameColor(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        return outfit == null ? "" : outfit.nameColor;
    }

    /** The name or nickname of a player without any colours. */
    public String plainName(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        String shown = plain(outfit == null || outfit.original == null ? player.displayName() : outfit.original);
        return shown.contains(player.getName()) ? player.getName() : shown;
    }

    /** Saves what a player picked, or that they want nothing if the style is null. */
    public void pick(Player player, Kind kind, @Nullable Style style) {
        store(player, kind, style == null ? NONE : style.id());
        changed(player, kind);
    }

    /** Forgets what a player picked. */
    public void reset(Player player) {
        for (Kind kind : Kind.values()) store(player, kind, null);
        for (Kind kind : Kind.values()) changed(player, kind);
    }

    /** Works out what a player wears. On the thread of the player. */
    public void update(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        if (outfit == null) return;
        Config config = plugin.config();
        outfit.codes = player.hasPermission("bloomie.codes");
        outfit.chat = choose(player, Kind.CHAT, outfit, config);
        Style name = choose(player, Kind.NAME, outfit, config);

        Component shown = player.displayName();
        Component expected = outfit.painted == null ? outfit.original : outfit.painted;
        boolean renamed = shown != expected && !shown.equals(expected);
        if (renamed) outfit.original = shown;
        if (renamed || config != outfit.config || !Objects.equals(name, outfit.name)) rename(player, outfit, name, config);
        outfit.config = config;
        outfit.name = name;
    }

    /** Essentials gives players their old name back each time they write something. This undoes it before anyone sees. */
    void keepName(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        Component painted = outfit == null ? null : outfit.painted;
        if (painted != null && player.displayName().equals(outfit.original)) player.displayName(painted);
    }

    private @Nullable Style choose(Player player, Kind kind, Outfit outfit, Config config) {
        String picked = player.getPersistentDataContainer().get(keys.get(kind), PersistentDataType.STRING);
        if (NONE.equals(picked)) return null;
        if (picked != null) {
            Style style = config.style(picked);
            if (style != null && style.fits(kind) && config.mayUse(player, kind, style)) return style;
            if (style == null && player.hasPermission(kind.custom)) {
                Style last = kind == Kind.CHAT ? outfit.chat : outfit.name;
                Style custom = last != null && last.id().equals(picked) ? last : StyleReader.custom(picked);
                if (custom != null) return custom;
            }
        }
        return config.standard(player, kind);
    }

    private void rename(Player player, Outfit outfit, @Nullable Style style, Config config) {
        Component original = outfit.original == null ? player.displayName() : outfit.original;
        String real = player.getName();
        boolean nickname = !plain(original).contains(real);
        // a nickname that already has colours keeps them
        boolean paint = style != null && !(nickname && hasColor(original));

        Component name = nickname ? original : Component.text(real);
        if (paint) name = style.paint(nickname ? plain(original) : real);
        Component safe = name.replaceText(change -> change.match(CODES).replacement(""));
        outfit.nameLegacy = LEGACY.serialize(safe);
        outfit.nameMini = MINI.serialize(safe);

        // around the real name can be more, such as a rank, which stays as it is
        Component part = name;
        Component whole = !paint ? null : nickname ? name
                : original.replaceText(change -> change.matchLiteral(real).once().replacement(part));
        if (whole != null && config.nameInChat) {
            player.displayName(whole);
            outfit.painted = player.displayName();
        } else if (outfit.painted != null) {
            player.displayName(original);
            outfit.painted = null;
        }
        if (whole != null && config.nameInTab) {
            // everyone online gets a packet for this, so only when it is a new one
            if (!whole.equals(player.playerListName())) player.playerListName(whole);
            outfit.inTab = true;
        } else if (outfit.inTab) {
            player.playerListName(null);
            outfit.inTab = false;
        }
        NamedTextColor color = whole == null ? null : HeadNames.color(name);
        outfit.nameColor = color == null ? "" : LEGACY.serialize(Component.text("x", color)).substring(0, 2);
        heads.show(player, config.nameOverHead ? color : null);
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static boolean hasColor(Component component) {
        return component.color() != null || component.children().stream().anyMatch(Wardrobe::hasColor);
    }
}
