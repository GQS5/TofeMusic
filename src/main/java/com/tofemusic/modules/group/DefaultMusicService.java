package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The Default Music developer API, published through the core
 * {@code ServiceRegistry} while the Group module is enabled.
 *
 * <h2>Semantics</h2>
 * <ul>
 *   <li>Default music only plays outside Music Disco regions (and inside
 *       regions that have no playlist assigned). Region music always wins.</li>
 *   <li>Assignment precedence is world-specific over global; with neither the
 *       player stays silent outside regions (see {@link DefaultMusicResolver}).</li>
 *   <li>Playlist references are validated against the shared playlist API
 *       before they are stored.</li>
 * </ul>
 *
 * <h2>Thread affinity</h2>
 * <ul>
 *   <li>Queries ({@link #assignments()}, {@link #config()}, {@link #resolve},
 *       {@link #currentSource}) are in-memory and safe from any thread.</li>
 *   <li>Mutations return a future that completes after the storage write (or
 *       immediately for a validation refusal). The in-memory change lands
 *       first; a failed write rolls it back.</li>
 *   <li>Listener callbacks run on the thread that changed the state and must
 *       not block.</li>
 *   <li>The API never touches Bukkit {@code Player} state from an asynchronous
 *       storage callback; player work is scheduled through the platform's
 *       entity scheduler.</li>
 * </ul>
 */
public interface DefaultMusicService {

    /** Sets the server-wide fallback playlist (validated, persisted). */
    CompletableFuture<DefaultMusicResult> setGlobalPlaylist(String playlist);

    /** Removes the global fallback assignment. */
    CompletableFuture<DefaultMusicResult> clearGlobalPlaylist();

    /** Sets the playlist for one world (keyed by its stable UUID). */
    CompletableFuture<DefaultMusicResult> setWorldPlaylist(UUID worldId, String playlist);

    /** Removes one world's assignment, revealing the global fallback again. */
    CompletableFuture<DefaultMusicResult> clearWorldPlaylist(UUID worldId);

    /** Changes the transition fade duration in milliseconds (0 = no fade). */
    CompletableFuture<DefaultMusicResult> setFadeMillis(long fadeMillis);

    /** Changes how default playlists repeat: OFF, ONE or ALL. */
    CompletableFuture<DefaultMusicResult> setRepeat(RepeatMode repeat);

    /** Re-resolves a player's source now (for example after an external change). */
    CompletableFuture<DefaultMusicResult> requestTransition(UUID playerId);

    DefaultMusicAssignment assignments();

    DefaultMusicConfig config();

    /** What default assignment applies to a world right now (regions excluded). */
    DefaultMusicResolver.Resolution resolve(UUID worldId);

    /** The last known source state of a player, when tracked. */
    Optional<PlayerMusicSourceState> currentSource(UUID playerId);

    void addListener(DefaultMusicListener listener);

    void removeListener(DefaultMusicListener listener);
}
