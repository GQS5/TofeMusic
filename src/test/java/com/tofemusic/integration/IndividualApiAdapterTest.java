package com.tofemusic.integration;

import com.tofemusic.api.v1.PlaybackState;
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.api.v1.individual.ListeningStats;
import com.tofemusic.api.v1.individual.PlaybackProgress;
import com.tofemusic.api.v1.individual.PlaybackStatus;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.individual.IndividualProgress;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Individual public contract: results, errors, mapping and immutability. */
class IndividualApiAdapterTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();
    private final UUID player = UUID.randomUUID();
    private ApiFakes.FakeIndividual internal;
    private IndividualMusicService api;

    @BeforeEach
    void setUp() {
        internal = ApiFakes.enableIndividual(registry);
        presence.online.add(player);
        api = ApiFakes.provider(registry, com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence)
                .individual().orElseThrow();
    }

    private static IndividualResult join(CompletionStage<IndividualResult> stage) {
        return stage.toCompletableFuture().join();
    }

    private static IndividualResult.Reason reason(IndividualResult result) {
        return assertInstanceOf(IndividualResult.Rejected.class, result).reason();
    }

    @Test
    void everyPlaybackOperationMapsItsSuccess() {
        assertEquals(new IndividualResult.Playing("intro"), join(api.play(player, "intro")));
        assertEquals(new IndividualResult.Playing("first"), join(api.playPlaylist(player, "calm")));
        assertEquals(new IndividualResult.Queued("b", 1), join(api.enqueue(player, "b")));
        assertEquals(new IndividualResult.Removed("song", 1), join(api.removeFromQueue(player, 1)));
        assertEquals(new IndividualResult.Cleared(1), join(api.clearQueue(player)));
        assertEquals(new IndividualResult.Paused(), join(api.pause(player)));
        assertEquals(new IndividualResult.Resumed(), join(api.resume(player)));
        assertEquals(new IndividualResult.Stopped(), join(api.stop(player)));
        assertEquals(List.of("play:intro", "playlist:calm", "enqueue:b", "remove:1", "clear", "pause",
                "resume", "stop"), internal.calls);
    }

    @Test
    void internalRejectionsKeepTheirReason() {
        assertEquals(IndividualResult.Reason.EMPTY_QUEUE, reason(join(api.next(player))));
        assertEquals(IndividualResult.Reason.NO_SESSION, reason(join(api.previous(player))));
        for (com.tofemusic.modules.individual.IndividualResult.Reason value
                : com.tofemusic.modules.individual.IndividualResult.Reason.values()) {
            internal.next = CompletableFuture.completedFuture(
                    new com.tofemusic.modules.individual.IndividualResult.Rejected(value, "x"));
            assertEquals(value.name(), reason(join(api.play(player, "intro"))).name());
        }
    }

    @Test
    void argumentsAreCheckedBeforeTheModuleIsCalled() {
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(join(api.play(null, "intro"))));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(join(api.play(player, " "))));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(join(api.playPlaylist(player, null))));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(join(api.removeFromQueue(player, 0))));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(api.setRepeat(player, null)));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(api.setSpeed(player, Double.NaN)));
        assertEquals(IndividualResult.Reason.INVALID_ARGUMENT, reason(api.addFavorite(player, "")));
        assertTrue(internal.calls.isEmpty(), internal.calls.toString());
    }

    @Test
    void offlinePlayersAreRejectedExplicitly() {
        UUID offline = UUID.randomUUID();

        assertEquals(IndividualResult.Reason.PLAYER_OFFLINE, reason(join(api.play(offline, "intro"))));
        assertEquals(IndividualResult.Reason.PLAYER_OFFLINE, reason(api.setVolume(offline, 50)));
        assertEquals(IndividualResult.Reason.PLAYER_OFFLINE, reason(api.addFavorite(offline, "intro")));
        assertEquals(Optional.empty(), api.progress(offline).toCompletableFuture().join());
        assertTrue(internal.calls.isEmpty());
    }

    @Test
    void stagesNeverCompleteExceptionally() {
        internal.next = CompletableFuture.failedFuture(new IllegalStateException("engine exploded"));
        IndividualResult failed = join(api.play(player, "intro"));
        assertEquals(IndividualResult.Reason.INTERNAL_ERROR, reason(failed));
        assertTrue(((IndividualResult.Rejected) failed).detail().contains("engine exploded"));

        internal.throwOnCall = new IllegalArgumentException("bad");
        assertEquals(IndividualResult.Reason.INTERNAL_ERROR, reason(join(api.stop(player))));

        internal.throwOnCall = null;
        internal.next = new CompletableFuture<>();
        CompletionStage<IndividualResult> pending = api.play(player, "intro");
        internal.calls.clear();
        assertFalse(pending.toCompletableFuture().isDone());
    }

    @Test
    void callersCannotCompleteTheReturnedStage() {
        CompletableFuture<com.tofemusic.modules.individual.IndividualResult> source = new CompletableFuture<>();
        internal.next = source;
        CompletionStage<IndividualResult> stage = api.play(player, "intro");

        stage.toCompletableFuture().complete(new IndividualResult.Stopped());
        source.complete(new com.tofemusic.modules.individual.IndividualResult.Playing("intro"));

        assertEquals(new IndividualResult.Playing("intro"), stage.toCompletableFuture().join());
    }

    @Test
    void synchronousOperationsReportTheAppliedValue() {
        assertEquals(new IndividualResult.VolumeSet(100), api.setVolume(player, 250));
        assertEquals(new IndividualResult.SpeedSet(1.5), api.setSpeed(player, 1.4));
        assertEquals(new IndividualResult.RepeatSet(RepeatMode.OFF), api.setRepeat(player, RepeatMode.OFF));
        assertEquals(new IndividualResult.RepeatSet(RepeatMode.ALL), api.setRepeat(player, RepeatMode.ALL));
        assertEquals(com.tofemusic.model.RepeatMode.ALL, internal.repeat);
        assertEquals(new IndividualResult.FadeRequested(true), api.fadeIn(player));
        assertEquals(new IndividualResult.FadeRequested(false), api.fadeOut(player));
    }

    @Test
    void favoritesReportChangedAndUnchangedExplicitly() {
        assertEquals(new IndividualResult.FavoriteSet("intro", true, true), api.addFavorite(player, "intro"));
        assertEquals(new IndividualResult.FavoriteSet("intro", true, false), api.addFavorite(player, "intro"));
        assertTrue(api.isFavorite(player, "intro"));
        assertEquals(new IndividualResult.FavoriteSet("intro", false, true), api.removeFavorite(player, "intro"));
        assertEquals(new IndividualResult.FavoriteSet("intro", false, false), api.removeFavorite(player, "intro"));

        internal.favoritesReadOnly = true;
        assertEquals(IndividualResult.Reason.STORAGE_FAILURE, reason(api.addFavorite(player, "outro")),
                "a change that did not land is a failure, never a silent success");
    }

    @Test
    void queriesReturnImmutablePublicSnapshots() {
        internal.status = ApiFakes.FakeIndividual.playing("a");
        internal.queue.addAll(List.of("b", "c"));
        internal.favorites.add("a");

        PlaybackStatus status = api.status(player).orElseThrow();
        assertEquals(player, status.playerId());
        assertEquals("a", status.currentSong());
        assertEquals(PlaybackState.PLAYING, status.state());
        assertEquals(RepeatMode.ALL, status.repeat());
        assertEquals(List.of("b", "c"), status.queue());
        assertThrows(UnsupportedOperationException.class, () -> status.queue().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> api.queue(player).add("x"));
        assertThrows(UnsupportedOperationException.class, () -> api.favorites(player).add("x"));
        assertEquals(RepeatMode.OFF, api.repeat(player));

        ListeningStats stats = api.statistics(player);
        assertEquals(5000L, stats.totalListeningMillis());
        assertEquals(Optional.of("intro"), stats.topSong());
        assertThrows(UnsupportedOperationException.class, () -> stats.recentlyPlayed().clear());
        assertThrows(NullPointerException.class, () -> api.status(null));
    }

    @Test
    void progressMapsTheLivePosition() {
        internal.progress = CompletableFuture.completedFuture(Optional.of(new IndividualProgress("a", "Zun",
                com.tofemusic.model.PlaybackState.PAUSED, 30.0, 120.0)));

        PlaybackProgress progress = api.progress(player).toCompletableFuture().join().orElseThrow();

        assertEquals(new PlaybackProgress("a", "Zun", PlaybackState.PAUSED, 30.0, 120.0), progress);
        assertEquals(0.25, progress.fraction());
    }

    @Test
    void progressOfAModuleThatWentAwayInFlightIsEmpty() {
        CompletableFuture<Optional<IndividualProgress>> pending = new CompletableFuture<>();
        internal.progress = pending;
        CompletionStage<Optional<PlaybackProgress>> stage = api.progress(player);

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);
        pending.complete(Optional.of(new IndividualProgress("a", null,
                com.tofemusic.model.PlaybackState.PLAYING, 1.0, 2.0)));

        assertEquals(Optional.empty(), stage.toCompletableFuture().join());
    }

    @Test
    void progressFailureIsEmptyNotExceptional() {
        internal.progress = CompletableFuture.failedFuture(new RuntimeException("boom"));

        assertEquals(Optional.empty(), api.progress(player).toCompletableFuture().join());
    }
}
