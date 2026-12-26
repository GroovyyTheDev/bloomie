package dev.bloomie.menu;

import dev.bloomie.style.Style;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Items and texts of menus that are the same for every player, so they are only made once. A reload starts over. */
public final class ReadyItems {

    /**
     * What is written in the file, and for which style. Both are the same objects until the next reload, so there is no
     * need to compare what is in them. The pages are 0 if they do not matter.
     */
    private record Key(Object written, @Nullable Style style, int page, int pages) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && key.written == written && key.style == style && key.page == page && key.pages == pages;
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(written) + System.identityHashCode(style)) + 64 * page + pages;
        }
    }

    private final Map<Key, ItemStack> items = new ConcurrentHashMap<>();
    private final Map<Key, Component> texts = new ConcurrentHashMap<>();

    /** Not to be changed by whoever gets it. An inventory makes its own copy. */
    ItemStack item(MenuItem look, @Nullable Style style, int page, int pages, Supplier<ItemStack> made) {
        return get(items, look, look.texts().anyMatch(ReadyItems::hasPage), style, page, pages, made);
    }

    Component text(String written, @Nullable Style style, int page, int pages, Supplier<Component> made) {
        return get(texts, written, hasPage(written), style, page, pages, made);
    }

    private static <T> T get(Map<Key, T> ready, Object written, boolean hasPage, @Nullable Style style, int page, int pages, Supplier<T> made) {
        Key key = hasPage ? new Key(written, style, page, pages) : new Key(written, style, 0, 0);
        T found = ready.get(key);
        if (found != null) return found;
        T fresh = made.get();
        ready.put(key, fresh);
        return fresh;
    }

    private static boolean hasPage(String text) {
        return text.contains("{page");
    }
}
