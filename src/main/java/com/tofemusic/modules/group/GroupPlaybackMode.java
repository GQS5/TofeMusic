package com.tofemusic.modules.group;

import java.util.Locale;

/** How a region plays its playlist. */
public enum GroupPlaybackMode {

    /** One shared timeline for every participant of the region. */
    SYNC,

    /** An independent timeline for each player entering the region. */
    ON_ENTRY;

    public static GroupPlaybackMode parse(String value) {
        if (value == null) {
            return SYNC;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "on_entry", "on-entry", "onentry", "entry", "per_player", "per-player" -> ON_ENTRY;
            default -> SYNC;
        };
    }
}
