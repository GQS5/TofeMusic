package com.tofemusic.api.v1.defaultmusic;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * What currently owns one player's music in Group mode. Immutable.
 *
 * @param playerId the player
 * @param kind     who owns the player's music right now
 * @param region   the region name when {@code kind} is REGION (or the target of a transition), else null
 * @param playlist the default playlist when {@code kind} is DEFAULT (or the target of a transition), else null
 * @param song     the current song id, when known
 * @param fading   true while a fade is running
 * @since 1.0
 */
public record MusicSource(UUID playerId, Kind kind, String region, String playlist, String song,
                          boolean fading) {

    /**
     * The owner of a player's music. New constants may be added in a minor API
     * version; keep a {@code default} branch when switching on it.
     */
    public enum Kind {
        /** Nothing plays: no assignment applies, a silent region, or playback ended. */
        SILENT,
        /** The Default Music playlist (world or global) plays. */
        DEFAULT,
        /** A Music Disco region's soundtrack plays. */
        REGION,
        /** A sequential fade from one source to the next is in progress. */
        TRANSITIONING
    }

    public MusicSource {
        Objects.requireNonNull(playerId, "playerId");
        kind = kind == null ? Kind.SILENT : kind;
    }

    public Optional<String> regionName() {
        return Optional.ofNullable(region);
    }

    public Optional<String> playlistName() {
        return Optional.ofNullable(playlist);
    }

    public Optional<String> currentSong() {
        return Optional.ofNullable(song);
    }

    public boolean isPlaying() {
        return kind == Kind.DEFAULT || kind == Kind.REGION;
    }
}
