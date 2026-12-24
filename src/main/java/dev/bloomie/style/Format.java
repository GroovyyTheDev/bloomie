package dev.bloomie.style;

import dev.bloomie.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;

/** A style written in MiniMessage, with {@code {text}} where the text goes. */
public record Format(String miniMessage) implements Style.Look {

    private static final String TAG = "bloomie_text";

    public Format {
        miniMessage = Text.toMiniMessage(miniMessage).replace("{text}", "<" + TAG + ">");
    }

    @Override
    public Component paint(Component text) {
        return MiniMessage.miniMessage().deserialize(miniMessage, Placeholder.component(TAG, text));
    }
}
