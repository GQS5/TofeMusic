package com.tofemusic.api.v1.defaultmusic;

import com.tofemusic.api.v1.MusicService;
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.ServiceUnavailableException;
import com.tofemusic.api.v1.Subscription;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * Default Music: the ambient soundtrack outside Music Disco regions, available
 * only in Group mode.
 *
 * <h2>Precedence (highest first)</h2>
 * <ol>
 *   <li>Region soundtrack: a region with a playlist that is not silent.</li>
 *   <li>The world-specific default playlist.</li>
 *   <li>The global default playlist.</li>
 *   <li>Silence.</li>
 * </ol>
 * <p>A <em>silent</em> region suppresses both region and Default Music, so a
 * player inside it hears nothing. A region <em>without a playlist</em> that is
 * not silent has no soundtrack, so Default Music keeps playing inside it.</p>
 *
 * <h2>Transitions are sequential, not a crossfade</h2>
 * <p>The playback engine plays one source per player. A change of source
 * fades the outgoing source out over {@link DefaultMusicSettings#fadeMillis()},
 * stops it, then starts the incoming source with a fade-in. The two sources
 * never sound at the same time. With a fade of 0 the handoff is immediate.</p>
 *
 * <h2>Threads and completion</h2>
 * <ul>
 *   <li><b>Operations</b> return a {@link CompletionStage} of
 *       {@link DefaultMusicResult}, may be called from any thread and never
 *       block. The stage never completes exceptionally. Validation failures
 *       complete immediately on the calling thread; assignment and setting
 *       changes complete on the storage I/O thread after the write (the
 *       in-memory change lands first and is rolled back if the write
 *       fails).</li>
 *   <li><b>Queries</b> are in-memory, return immediately from any thread and
 *       throw {@link ServiceUnavailableException} on an invalid handle.</li>
 *   <li>Player music changes run on each player's entity thread inside
 *       TofeMusic; nothing here needs or touches a {@code Player} object.</li>
 * </ul>
 *
 * @since 1.0
 */
public interface DefaultMusicService extends MusicService {

    /** Sets the global fallback playlist (must exist and have songs). */
    CompletionStage<DefaultMusicResult> setGlobalPlaylist(String playlist);

    /** Removes the global assignment. Succeeds with no change when none exists. */
    CompletionStage<DefaultMusicResult> clearGlobalPlaylist();

    /** Sets one world's playlist; the world must be loaded and the playlist must have songs. */
    CompletionStage<DefaultMusicResult> setWorldPlaylist(UUID worldId, String playlist);

    /** Removes one world's assignment, revealing the global fallback again. */
    CompletionStage<DefaultMusicResult> clearWorldPlaylist(UUID worldId);

    /** Sets the fade duration in milliseconds (0 = immediate, clamped to the maximum). */
    CompletionStage<DefaultMusicResult> setFadeMillis(long fadeMillis);

    /** Sets how default playlists repeat. */
    CompletionStage<DefaultMusicResult> setRepeat(RepeatMode repeat);

    /**
     * Asks TofeMusic to re-evaluate one online player's source now (for
     * example after your plugin teleported them). The work runs later on the
     * player's entity thread; the stage completes immediately with
     * {@link DefaultMusicResult.TransitionRequested}, or {@code PLAYER_OFFLINE}.
     */
    CompletionStage<DefaultMusicResult> requestTransition(UUID playerId);

    /** The current assignments. */
    DefaultAssignments assignments();

    /** The current fade and repeat settings. */
    DefaultMusicSettings settings();

    /** Which default playlist applies to a world (steps 2-4 of the precedence; regions excluded). */
    Resolution resolve(UUID worldId);

    /**
     * What a player hears right now, regions included: the player-level answer
     * to the precedence above. Empty when the player is not tracked (offline,
     * or not yet evaluated after joining).
     */
    Optional<MusicSource> currentSource(UUID playerId);

    /**
     * Registers a listener for this handle's lifetime. The subscription is
     * cancelled automatically when the handle becomes invalid. On an invalid
     * handle it returns an inactive subscription and registers nothing.
     */
    Subscription addListener(DefaultMusicListener listener);
}
