package com.tofemusic.stats;

import com.tofemusic.api.PlaybackListener;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;

import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Records per-player statistics from {@link PlaybackListener} events. It is a
 * pure consumer: it never calls into the engine, never blocks, and never
 * performs I/O inline — every event just mutates the in-memory accumulator and
 * queues an atomic write on the store's daemon I/O thread.
 *
 * <ul>
 *   <li>{@code onStart} — tallies a play, updates most-played song/artist,
 *       records recently-played and first-seen, and starts the listening
 *       timer;</li>
 *   <li>{@code onStop}/{@code onFinish} — finalizes the listening time;</li>
 *   <li>{@code onPause}/{@code onResume} — freezes/resumes the listening timer
 *       and updates the current state.</li>
 * </ul>
 */
public final class PlayerStatsTracker implements PlaybackListener, StatsAPI {

    private final StatsStore store;
    private final LongSupplier clock;

    public PlayerStatsTracker(StatsStore store) {
        this(store, System::currentTimeMillis);
    }

    PlayerStatsTracker(StatsStore store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    public void onStart(PlaybackSession session) {
        if (session == null || session.getPlayerId() == null || session.getSong() == null) {
            return;
        }
        UUID playerId = session.getPlayerId();
        Song song = session.getSong();
        store.update(playerId, data -> data.recordSongStart(song.id(), song.metadata().author(), clock.getAsLong()));
    }

    @Override
    public void onPause(PlaybackSession session) {
        UUID playerId = playerIdOf(session);
        if (playerId != null) {
            store.update(playerId, data -> data.pause(clock.getAsLong()));
        }
    }

    @Override
    public void onResume(PlaybackSession session) {
        UUID playerId = playerIdOf(session);
        if (playerId != null) {
            store.update(playerId, data -> data.resume(clock.getAsLong()));
        }
    }

    @Override
    public void onStop(PlaybackSession session) {
        UUID playerId = playerIdOf(session);
        if (playerId != null) {
            store.update(playerId, data -> data.stop(clock.getAsLong()));
        }
    }

    @Override
    public void onFinish(PlaybackSession session) {
        UUID playerId = playerIdOf(session);
        if (playerId != null) {
            store.update(playerId, data -> data.finish(clock.getAsLong()));
        }
    }

    @Override
    public PlayerStats getStats(UUID playerId) {
        PlayerStatsData data = playerId == null ? null : store.get(playerId);
        return data == null ? PlayerStats.empty() : data.snapshot();
    }

    @Override
    public PlayerStats getSnapshot(UUID playerId) {
        return getStats(playerId);
    }

    /** Loads the player's data into memory (called on join). */
    public void preload(UUID playerId) {
        store.preload(playerId);
    }

    /** Drops the player's in-memory data after pending work landed (called on quit). */
    public void unload(UUID playerId) {
        store.unload(playerId);
    }

    /** Flushes pending writes and shuts down the persistence I/O thread. */
    public void shutdown() {
        store.shutdown();
    }

    private static UUID playerIdOf(PlaybackSession session) {
        return session == null ? null : session.getPlayerId();
    }
}
