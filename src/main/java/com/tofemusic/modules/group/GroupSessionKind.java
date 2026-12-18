package com.tofemusic.modules.group;

/** The two kinds of Group playback session. */
public enum GroupSessionKind {

    /** One shared timeline per region. */
    SYNC,

    /** One independent timeline per player inside the region. */
    ON_ENTRY
}
