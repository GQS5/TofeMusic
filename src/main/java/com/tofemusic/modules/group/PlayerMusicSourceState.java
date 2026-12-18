package com.tofemusic.modules.group;

import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of what currently owns one player's music source in the
 * Default Music system. Region playback is tracked as the region source; the
 * default playlist as the default source; a fade between them as
 * {@link Kind#TRANSITIONING}.
 *
 * @param playerId   the player
 * @param kind       who owns the engine session right now
 * @param region     region name when the region source is responsible
 * @param playlist   default playlist name when a default source is responsible
 * @param song       current song id, when known
 * @param generation transition generation (monotonic per player; stale work
 *                   carries an older value)
 * @param fading     true while a fade envelope is in flight
 */
public record PlayerMusicSourceState(UUID playerId, Kind kind, String region, String playlist,
                                     String song, long generation, boolean fading) {

    public enum Kind {
        /** Nothing is playing: no assignment, a silent region, or playback ended. */
        SILENT,
        /** The default ambient playlist owns the player's source. */
        DEFAULT,
        /** A Music Disco region owns the player's source. */
        REGION,
        /** A transition between sources is in flight. */
        TRANSITIONING
    }

    public PlayerMusicSourceState {
        Objects.requireNonNull(playerId, "playerId");
        kind = kind == null ? Kind.SILENT : kind;
    }

    public static PlayerMusicSourceState silent(UUID playerId) {
        return new PlayerMusicSourceState(playerId, Kind.SILENT, null, null, null, 0L, false);
    }

    public boolean isPlaying() {
        return kind == Kind.DEFAULT || kind == Kind.REGION;
    }
}
