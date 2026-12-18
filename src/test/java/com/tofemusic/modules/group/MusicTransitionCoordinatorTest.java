package com.tofemusic.modules.group;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The transition coordinator: sequential fade-down/fade-up, generation guards,
 * gate completion, cancellation and shutdown. The engine is single-source per
 * player, so these tests assert a sequential handoff - never overlapping
 * playback.
 */
class MusicTransitionCoordinatorTest {

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final DefaultMusicTestSupport.ManualTransitionScheduler scheduler =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final UUID player = UUID.randomUUID();
    private final List<PlayerMusicSourceState> events = new ArrayList<>();

    private MusicTransitionCoordinator coordinator;
    private long fadeMillis = 1000L;

    @BeforeEach
    void setUp() {
        coordinator = new MusicTransitionCoordinator(engine, scheduler,
                () -> fadeMillis, null);
        coordinator.addListener(events::add);
    }

    private DefaultMusicTestSupport.FakeDefaultSource startDefault(String playlist) {
        DefaultMusicTestSupport.FakeDefaultSource source =
                new DefaultMusicTestSupport.FakeDefaultSource(playlist, "song-" + playlist);
        coordinator.toDefault(player, playlist, () -> source);
        return source;
    }

    @Test
    void startsTheFirstDefaultImmediatelyAndFadesIn() {
        DefaultMusicTestSupport.FakeDefaultSource source = startDefault("calm");

        assertEquals("calm", coordinator.snapshot(player).playlist());
        assertEquals("song-calm", coordinator.snapshot(player).song());
        assertTrue(source.isActive());
        assertTrue(engine.fades.contains("in:" + player));
        assertEquals(0, scheduler.pending());
    }

    @Test
    void theSamePlaylistIsANoOp() {
        startDefault("calm");
        AtomicInteger creations = new AtomicInteger();

        coordinator.toDefault(player, "calm", () -> {
            creations.incrementAndGet();
            return new DefaultMusicTestSupport.FakeDefaultSource("calm", "other");
        });

        assertEquals(0, creations.get());
    }

    @Test
    void changingThePlaylistFadesOutThenStopsThenStarts() {
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");
        engine.fades.clear();
        DefaultMusicTestSupport.FakeDefaultSource forest =
                new DefaultMusicTestSupport.FakeDefaultSource("forest", "song-forest");

        coordinator.toDefault(player, "forest", () -> forest);

        assertTrue(engine.fades.contains("out:" + player));
        assertTrue(calm.isActive(), "the old source keeps playing during the fade");
        assertEquals(0, forest.stops());
        assertEquals(1, scheduler.pending());

        scheduler.runAll();

        assertFalse(calm.isActive());
        assertEquals(1, calm.stops());
        assertTrue(forest.isActive());
        assertTrue(engine.fades.contains("in:" + player));
        assertEquals("forest", coordinator.snapshot(player).playlist());
    }

    @Test
    void prepareRegionCompletesTheGateOnlyAfterTheDefaultStopped() {
        startDefault("calm");

        CompletableFuture<Void> gate = coordinator.prepareRegion(player);

        assertFalse(gate.isDone(), "the region may not start during the fade");
        assertTrue(engine.fades.contains("out:" + player));

        scheduler.runAll();

        assertTrue(gate.isDone());
        assertEquals(PlayerMusicSourceState.Kind.REGION, coordinator.snapshot(player).kind());
    }

    @Test
    void prepareRegionWithoutASourceCompletesImmediately() {
        CompletableFuture<Void> gate = coordinator.prepareRegion(player);

        assertTrue(gate.isDone());
    }

    @Test
    void zeroFadeStopsImmediately() {
        fadeMillis = 0;
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");
        engine.fades.clear();

        CompletableFuture<Void> gate = coordinator.prepareRegion(player);

        assertTrue(gate.isDone());
        assertFalse(calm.isActive());
        assertFalse(engine.fades.contains("out:" + player), "no fade envelope was requested");
    }

    @Test
    void resumingDefaultCompletesAPendingRegionGate() {
        startDefault("calm");
        CompletableFuture<Void> gate = coordinator.prepareRegion(player);
        assertFalse(gate.isDone());

        startDefault("forest");

        assertTrue(gate.isDone(), "a superseded gate never hangs the region join");
        scheduler.runAll();
        assertEquals("forest", coordinator.snapshot(player).playlist());
    }

    @Test
    void rapidTransitionsOnlyStartTheLatestPlaylist() {
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");
        AtomicInteger forestCreations = new AtomicInteger();
        DefaultMusicTestSupport.FakeDefaultSource desert =
                new DefaultMusicTestSupport.FakeDefaultSource("desert", "song-desert");

        coordinator.toDefault(player, "forest", () -> {
            forestCreations.incrementAndGet();
            return new DefaultMusicTestSupport.FakeDefaultSource("forest", "song-forest");
        });
        coordinator.toDefault(player, "desert", () -> desert);
        scheduler.runAll();

        assertEquals(0, forestCreations.get(), "the superseded playlist was never prepared");
        assertEquals(1, calm.stops(), "the old source is stopped exactly once");
        assertTrue(desert.isActive());
    }

    @Test
    void staleScheduledCallbackCannotStopTheNewSource() {
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");
        coordinator.toDefault(player, "forest",
                () -> new DefaultMusicTestSupport.FakeDefaultSource("forest", "song-forest"));
        DefaultMusicTestSupport.FakeDefaultSource desert =
                new DefaultMusicTestSupport.FakeDefaultSource("desert", "song-desert");
        coordinator.toDefault(player, "desert", () -> desert);

        scheduler.runNextForced(); // the cancelled forest task runs anyway
        assertEquals(0, calm.stops(), "the stale generation did nothing");
        assertFalse(desert.stops() > 0);

        scheduler.runAll();
        assertTrue(desert.isActive());
    }

    @Test
    void disconnectCancelsThePendingTransitionAndStopsTheOldSource() {
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");
        coordinator.toDefault(player, "forest",
                () -> new DefaultMusicTestSupport.FakeDefaultSource("forest", "song-forest"));

        coordinator.playerQuit(player);
        scheduler.runAll();

        assertEquals(1, calm.stops());
        assertEquals(PlayerMusicSourceState.Kind.SILENT, coordinator.snapshot(player).kind());
        assertTrue(engine.fades.contains("cancel:" + player));
    }

    @Test
    void shutdownStopsEveryTrackedSource() {
        UUID other = UUID.randomUUID();
        DefaultMusicTestSupport.FakeDefaultSource first = startDefault("calm");
        DefaultMusicTestSupport.FakeDefaultSource second =
                new DefaultMusicTestSupport.FakeDefaultSource("forest", "song-forest");
        coordinator.toDefault(other, "forest", () -> second);

        coordinator.shutdown();

        assertEquals(1, first.stops());
        assertEquals(1, second.stops());
        assertEquals(PlayerMusicSourceState.Kind.SILENT, coordinator.snapshot(other).kind());
    }

    @Test
    void silencingFadesOutAndStops() {
        DefaultMusicTestSupport.FakeDefaultSource calm = startDefault("calm");

        coordinator.toSilence(player, true);

        assertTrue(engine.fades.contains("out:" + player));
        scheduler.runAll();

        assertEquals(1, calm.stops());
        assertEquals(PlayerMusicSourceState.Kind.SILENT, coordinator.snapshot(player).kind());
    }

    @Test
    void regionIntentIsClearedWhenTheRegionSourceStopped() {
        coordinator.regionIntent(player, "arena");
        assertTrue(coordinator.hasRegionIntent(player));

        coordinator.regionSourceStopped(player, "arena");

        assertFalse(coordinator.hasRegionIntent(player));
    }

    @Test
    void aDifferentRegionStopDoesNotClearTheNewIntent() {
        coordinator.regionIntent(player, "arena");
        coordinator.regionIntent(player, "plaza");

        coordinator.regionSourceStopped(player, "arena");

        assertTrue(coordinator.hasRegionIntent(player));
    }

    @Test
    void listenersReceiveSourceChanges() {
        startDefault("calm");

        assertFalse(events.isEmpty());
        assertEquals("calm", events.get(events.size() - 1).playlist());
    }
}
