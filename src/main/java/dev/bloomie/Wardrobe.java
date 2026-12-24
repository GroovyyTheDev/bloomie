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

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * What every player wears. What they picked is saved on the player, and in a database if there is one.
 *
 * <p>Once a second Bloomie looks whether something about a player changed: a permission that ran out, or a nickname. Chat
 * messages and placeholders only read the result, and never wait for a permission plugin.
 */
public final class Wardrobe {

    /** Saved when a player turned their style off, so they do not get the standard one instead. */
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
        boolean inTab;
        /** Counts what the player picked on this server, so an answer of the database from before that is not used. */
        volatile int picks;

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
        database = login == null ? null : new Database(login, plugin.getLogger());
        if (old != null) old.stop();
    }

    void join(Player player) {
        outfits.put(player.getUniqueId(), new Outfit(player.getName()));
        update(player);
        load(player);
        player.getScheduler().runAtFixedRate(plugin, task -> update(player), null, 20, 20);
    }

    /** What the player picked on another server. Until it is here they have what they had on this one. */
    private void load(Player player) {
        Database from = database;
        Outfit outfit = outfits.get(player.getUniqueId());
        if (from == null || outfit == null) return;
        int before = outfit.picks;
        from.load(player.getUniqueId()).thenAccept(saved -> player.getScheduler().execute(plugin, () -> {
            if (outfit.picks != before) return;
            if (saved == null) {
                Database.Picks here = picks(player);
                if (here.chat() != null || here.name() != null) from.save(player.getUniqueId(), here);
                return;
            }
            store(player, Kind.CHAT, saved.chat());
            store(player, Kind.NAME, saved.name());
            update(player);
        }, null, 1)).exceptionally(error -> null); // the database has told the console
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
    private void changed(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        if (outfit != null) outfit.picks++;
        Database to = database;
        if (to != null) to.save(player.getUniqueId(), picks(player));
        update(player);
    }

    void quit(Player player) {
        outfits.remove(player.getUniqueId());
        heads.show(player, null);
    }

    /** Gives everyone their own name back. */
    void clear() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Outfit outfit = outfits.remove(player.getUniqueId());
            if (outfit != null && Bukkit.isOwnedByCurrentRegion(player)) rename(player, outfit, null);
        }
        heads.clear();
        use(null);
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
        changed(player);
    }

    /** Forgets what a player picked. */
    public void reset(Player player) {
        for (Kind kind : Kind.values()) store(player, kind, null);
        changed(player);
    }

    /** Works out what a player wears. On the thread of the player. */
    public void update(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        if (outfit == null) return;
        outfit.codes = player.hasPermission("bloomie.codes");
        outfit.chat = choose(player, Kind.CHAT, outfit);
        Style name = choose(player, Kind.NAME, outfit);

        Component shown = player.displayName();
        Component expected = outfit.painted == null ? outfit.original : outfit.painted;
        boolean renamed = shown != expected && !shown.equals(expected);
        if (renamed) outfit.original = shown;
        if (renamed || !Objects.equals(name, outfit.name)) rename(player, outfit, name);
        outfit.name = name;
    }

    /** Essentials gives players their old name back each time they write something. This undoes it before anyone sees. */
    void keepName(Player player) {
        Outfit outfit = outfits.get(player.getUniqueId());
        Component painted = outfit == null ? null : outfit.painted;
        if (painted != null && player.displayName().equals(outfit.original)) player.displayName(painted);
    }

    private @Nullable Style choose(Player player, Kind kind, Outfit outfit) {
        Config config = plugin.config();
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

    private void rename(Player player, Outfit outfit, @Nullable Style style) {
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
        Config config = plugin.config();
        if (whole != null && config.nameInChat) {
            player.displayName(whole);
            outfit.painted = player.displayName();
        } else if (outfit.painted != null) {
            player.displayName(original);
            outfit.painted = null;
        }
        if (whole != null && config.nameInTab) {
            player.playerListName(whole);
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
