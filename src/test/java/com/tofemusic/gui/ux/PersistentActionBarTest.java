package com.tofemusic.gui.ux;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.model.Layer;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.platform.PlatformScheduler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistentActionBarTest {

    private static Song song(String id, int lengthTicks, double tempo) {
        SongMetadata meta = new SongMetadata(id, "a", "", "", tempo, 4, false, 0, 0, 5);
        Layer layer = new Layer("l", 1.0f, 0.0f, List.of());
        return new Song(id, meta, TempoMap.constant(tempo), lengthTicks, List.of(layer), List.of());
    }

    private static PlaybackSession playing(UUID playerId, String songId, double positionTicks) {
        Song song = song(songId, 100, 10.0);
        return new PlaybackSession(UUID.randomUUID(), playerId, song, LoopPolicy.disabled(),
                System.currentTimeMillis(), PlaybackState.PLAYING, positionTicks, 0);
    }

    @Test
    void startStartsSharedTicker() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        bar.onStart(playing(id, "bad apple", 0));
        assertEquals(1, scheduler.registrations, "one shared ticker must be registered");
        assertTrue(scheduler.repeatingTask != null);
        assertFalse(scheduler.cancelled, "ticker must keep running while a session is active");
    }

    @Test
    void secondSessionDoesNotCreateSecondTicker() {
        RecordingScheduler scheduler = new RecordingScheduler();
        PersistentActionBar bar = new PersistentActionBar(scheduler, new MemoryBarMusicApi().api(),
                new RecordingDisplay());

        bar.onStart(playing(UUID.randomUUID(), "a", 0));
        bar.onStart(playing(UUID.randomUUID(), "b", 0));
        assertEquals(1, scheduler.registrations, "multiple sessions share one ticker");
    }

    @Test
    void stopClearsAndStopsTickerWhenLastSessionEnds() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        bar.onStart(playing(id, "bad apple", 0));
        assertEquals(1, scheduler.registrations);

        bar.onStop(playing(id, "bad apple", 50));
        assertTrue(display.cleared.contains(id), "stop must clear the action bar");
        assertTrue(scheduler.cancelled, "stopping the last session must cancel the ticker");
        assertEquals(0, bar.activeSessionCount());
        assertFalse(bar.isActive(id));
    }

    @Test
    void finishTerminatesSession() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        PersistentActionBar bar = new PersistentActionBar(scheduler, new MemoryBarMusicApi().api(), display);

        UUID id = UUID.randomUUID();
        bar.onStart(playing(id, "bad apple", 0));
        bar.onFinish(playing(id, "bad apple", 100));
        assertTrue(display.cleared.contains(id));
        assertEquals(0, bar.activeSessionCount());
    }

    @Test
    void pauseKeepsTheBarVisibleForTheRemainingSong() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        api.sessions.put(id, playing(id, "bad apple", 10));
        bar.onStart(playing(id, "bad apple", 0));
        bar.onPause(playing(id, "bad apple", 10));

        assertTrue(bar.isActive(id), "pause must not tear down the bar");
        assertEquals(1, bar.activeSessionCount());
        scheduler.repeatingTask.run();
        assertFalse(display.shown.isEmpty(), "the frozen bar should still be rendered on pause");
        assertTrue(display.shown.get(0).contains("bad apple"));
    }

    @Test
    void resumeAfterPauseRestartsRefreshingTheBar() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        api.sessions.put(id, playing(id, "bad apple", 0));
        bar.onStart(playing(id, "bad apple", 0));
        bar.onPause(playing(id, "bad apple", 10));
        bar.onResume(playing(id, "bad apple", 10));
        assertTrue(bar.isActive(id), "resume keeps the session active");
        scheduler.repeatingTask.run();
        assertFalse(display.shown.isEmpty(), "bar refreshes again after resume");
    }

    @Test
    void nullEventsAreIgnored() {
        RecordingScheduler scheduler = new RecordingScheduler();
        PersistentActionBar bar = new PersistentActionBar(scheduler, new MemoryBarMusicApi().api(),
                new RecordingDisplay());
        bar.onStart(null);
        bar.onStop(null);
        bar.onPause(null);
        assertEquals(0, bar.activeSessionCount());
        assertEquals(0, scheduler.registrations, "null events must not start the ticker");
    }

    @Test
    void refreshSendsRenderedLineForActiveSession() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        api.sessions.put(id, playing(id, "bad apple", 50));
        bar.onStart(playing(id, "bad apple", 0));
        scheduler.repeatingTask.run();
        assertEquals(1, display.shown.size());
        assertTrue(display.shown.get(0).contains("bad apple"));
    }

    @Test
    void refreshSkipsDisconnectedSessions() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        MemoryBarMusicApi api = new MemoryBarMusicApi();
        PersistentActionBar bar = new PersistentActionBar(scheduler, api.api(), display);

        UUID id = UUID.randomUUID();
        bar.onStart(playing(id, "bad apple", 0));
        bar.onStop(playing(id, "bad apple", 50));
        scheduler.repeatingTask.run();
        assertEquals(0, display.shown.size());
    }

    @Test
    void closeAllClearsEverything() {
        RecordingScheduler scheduler = new RecordingScheduler();
        RecordingDisplay display = new RecordingDisplay();
        PersistentActionBar bar = new PersistentActionBar(scheduler, new MemoryBarMusicApi().api(), display);

        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        bar.onStart(playing(a, "a", 0));
        bar.onStart(playing(b, "b", 0));
        bar.closeAll();
        assertTrue(display.cleared.contains(a));
        assertTrue(display.cleared.contains(b));
        assertEquals(0, bar.activeSessionCount());
    }

    private static Song song(String id, int lengthTicks) {
        return song(id, lengthTicks, 10.0);
    }

    private static final class RecordingScheduler implements PlatformScheduler {
        int registrations;
        boolean cancelled;
        Runnable repeatingTask;

        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            registrations++;
            repeatingTask = task;
            return () -> cancelled = true;
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(org.bukkit.entity.Entity entity, Runnable task) {
            task.run();
        }

        private RecordingScheduler() {
        }
    }

    private static final class MemoryBarMusicApi {
        final ConcurrentHashMap<UUID, PlaybackSession> sessions = new ConcurrentHashMap<>();

        MusicAPI api() {
            return (MusicAPI) com.tofemusic.api.MusicAPI.class.cast(Proxy.newProxyInstance(
                    MusicAPI.class.getClassLoader(),
                    new Class<?>[]{MusicAPI.class},
                    (target, method, args) -> {
                        if (method.getName().equals("getSessionAsync") && args != null) {
                            return CompletableFuture.completedFuture(Optional.ofNullable(sessions.get(args[0])));
                        }
                        if (method.getName().equals("getSession") && args != null) {
                            return Optional.ofNullable(sessions.get(args[0]));
                        }
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) {
                            return false;
                        }
                        if (type == int.class) {
                            return 0;
                        }
                        if (type == long.class) {
                            return 0L;
                        }
                        if (type == double.class) {
                            return 0.0;
                        }
                        if (type == java.util.Set.class || type == java.util.Collection.class) {
                            return java.util.Set.of();
                        }
                        if (type == Void.TYPE) {
                            return null;
                        }
                        return null;
                    }));
        }
    }

    private static final class RecordingDisplay implements ActionBarDisplay {
        final List<String> shown = new ArrayList<>();
        final List<UUID> cleared = new ArrayList<>();

        @Override
        public void show(UUID playerId, String miniMessage) {
            shown.add(miniMessage);
        }

        @Override
        public void clear(UUID playerId) {
            cleared.add(playerId);
        }
    }
}