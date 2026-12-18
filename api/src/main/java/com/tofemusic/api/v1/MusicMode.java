package com.tofemusic.api.v1;

/**
 * The server's music mode. Exactly one is active while TofeMusic runs; the
 * server operator chooses it in {@code config.yml}. The modes are mutually
 * exclusive, so their services never coexist.
 *
 * @since 1.0
 */
public enum MusicMode {

    /**
     * Personal playback: each player chooses their own music. Provides
     * {@link ServiceType#INDIVIDUAL}.
     */
    INDIVIDUAL,

    /**
     * Server-managed playback: Music Disco regions and Default Music. Provides
     * {@link ServiceType#GROUP} and {@link ServiceType#DEFAULT_MUSIC}.
     */
    GROUP;

    /** True when this mode provides the given service. */
    public boolean provides(ServiceType type) {
        if (type == null) {
            return false;
        }
        return switch (type) {
            case INDIVIDUAL -> this == INDIVIDUAL;
            case GROUP, DEFAULT_MUSIC -> this == GROUP;
        };
    }
}
