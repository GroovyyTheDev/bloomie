package dev.bloomie;

import dev.bloomie.style.Kind;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The texts in messages.yml. They can be written in every way that {@link Text} knows, and placeholders are written as
 * {@code <player>}.
 */
public final class Messages {

    private final YamlConfiguration bundled;
    private volatile YamlConfiguration file;

    Messages(BloomiePlugin plugin) {
        bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(plugin.getResource("messages.yml")), StandardCharsets.UTF_8));
        file = bundled;
    }

    /** Texts that are not in the file, because it is from an older version, come from the bundled one. */
    void use(YamlConfiguration messages) {
        for (Kind kind : Kind.values()) {
            // files of 1.0 have off without quotes, and YAML reads that as false
            String off = messages.getString(kind.key + ".false");
            if (off != null && !messages.isSet(kind.key + ".off")) messages.set(kind.key + ".off", off);
        }
        messages.setDefaults(bundled);
        file = messages;
    }

    /** The one-argument getString falls back to the bundled file, the two-argument one does not. */
    private String text(String key) {
        String value = file.getString(key);
        return value == null ? "" : value;
    }

    /** {@code values} are placeholder names and values, which are text or components: "player", "Steve", "style", title. */
    public Component component(String key, Object... values) {
        return parse(text(key), values);
    }

    public Component parse(String text, Object... values) {
        List<TagResolver> resolvers = new ArrayList<>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            String name = (String) values[i];
            resolvers.add(values[i + 1] instanceof Component component ? Placeholder.component(name, component)
                    : Placeholder.unparsed(name, String.valueOf(values[i + 1])));
        }
        return Text.parse(text, resolvers.toArray(new TagResolver[0]));
    }

    /** Sends a message with the prefix. Empty messages are skipped, so any of them can be turned off. */
    public void send(CommandSender to, String key, Object... values) {
        String text = text(key);
        if (text.isEmpty()) return;
        to.sendMessage(parse(text("prefix") + text, values));
    }

    /** One line of several, without the prefix. */
    public void line(CommandSender to, String key, Object... values) {
        String text = text(key);
        if (!text.isEmpty()) to.sendMessage(parse(text, values));
    }
}
