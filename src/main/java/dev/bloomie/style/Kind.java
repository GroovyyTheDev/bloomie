package dev.bloomie.style;

import java.util.Locale;

/** What a style is used for. */
public enum Kind {
    CHAT, NAME;

    /** In permissions, files and placeholders. */
    public final String key = name().toLowerCase(Locale.ROOT);

    /** Gives every style of this kind. */
    public final String all = "bloomie." + key + ".*";

    /** Allows a player to make their own colours. */
    public final String custom = "bloomie.custom." + key;
}
