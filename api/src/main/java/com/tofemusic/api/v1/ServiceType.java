package com.tofemusic.api.v1;

/**
 * The public services TofeMusic can provide.
 *
 * @since 1.0
 */
public enum ServiceType {

    /** {@link com.tofemusic.api.v1.individual.IndividualMusicService}; Individual mode only. */
    INDIVIDUAL,

    /** {@link com.tofemusic.api.v1.group.GroupMusicService}; Group mode only. */
    GROUP,

    /** {@link com.tofemusic.api.v1.defaultmusic.DefaultMusicService}; Group mode only. */
    DEFAULT_MUSIC
}
