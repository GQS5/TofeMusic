package com.tofemusic.core.engine;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeMusicEngineServiceTest {

    private final UUID playerId = UUID.randomUUID();
    private final PlaybackSession session = new PlaybackSession(UUID.randomUUID(), playerId,
            TestSongs.syntheticSong("bad-apple", 20, 10.0), LoopPolicy.disabled(), 0,
            PlaybackState.PLAYING, 50, 0);
    private final AtomicReference<Boolean> loopFlag = new AtomicReference<>();
    private final AtomicBoolean stopped = new AtomicBoolean();

    private MusicAPI api(PlaybackStartResult playResult, Optional<PlaybackSession> current) {
        return (MusicAPI) Proxy.newProxyInstance(
                MusicAPI.class.getClassLoader(),
                new Class<?>[]{MusicAPI.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "play" -> {
                        if (args.length >= 3 && args[2] instanceof Boolean loop) {
                            loopFlag.set(loop);
                        }
                        yield CompletableFuture.completedFuture(playResult);
                    }
                    case "stopAsync" -> {
                        stopped.set(true);
                        yield CompletableFuture.completedFuture(true);
                    }
                    case "getSessionAsync" -> CompletableFuture.completedFuture(current);
                    case "getActiveSessionCount" -> 2;
                    case "getTotalNotesPlayed" -> 42L;
                    case "getCachedSongCount" -> 3;
                    default -> defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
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
        if (type == float.class) {
            return 0.0f;
        }
        return null;
    }

    @Test
    void playMapsTheStartedReceiptAndLoopFlag() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.Started(session), Optional.of(session)));

        MusicEngineService.Receipt receipt = service.play(playerId, "bad-apple",
                MusicEngineService.PlaybackOptions.looping()).join();

        assertInstanceOf(MusicEngineService.Started.class, receipt);
        assertEquals("bad-apple", receipt.songId());
        assertEquals(Boolean.TRUE, loopFlag.get());
    }

    @Test
    void playMapsUnknownSongsToARejection() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("nope"), Optional.empty()));

        MusicEngineService.Receipt receipt = service.play(playerId, "nope",
                MusicEngineService.PlaybackOptions.once()).join();

        assertInstanceOf(MusicEngineService.Rejected.class, receipt);
        assertEquals("unknown song", ((MusicEngineService.Rejected) receipt).reason());
    }

    @Test
    void stopDelegatesToTheEngine() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("x"), Optional.empty()));
        service.stop(playerId).join();
        assertTrue(stopped.get());
    }

    @Test
    void statusMapsTheLiveSession() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("x"), Optional.of(session)));

        MusicEngineService.Status status = service.status(playerId).join().orElseThrow();

        assertEquals("bad-apple", status.songId());
        assertEquals("smoke", status.artist());
        assertEquals(PlaybackState.PLAYING, status.state());
        assertEquals(5.0, status.positionSeconds(), 1e-9);
        assertEquals(2.0, status.lengthSeconds(), 1e-9);
        assertTrue(status.isActive());
    }

    @Test
    void statusIsEmptyWithoutASession() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("x"), Optional.empty()));
        assertTrue(service.status(playerId).join().isEmpty());
    }

    @Test
    void snapshotReportsEngineCounters() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("x"), Optional.empty()));
        MusicEngineService.Snapshot snapshot = service.snapshot();
        assertEquals(2, snapshot.activeSessions());
        assertEquals(42L, snapshot.notesPlayed());
        assertEquals(3, snapshot.cachedSongs());
    }

    @Test
    void fadeCallsAreSafeWithoutAFadeManager() {
        MusicEngineService service = new NativeMusicEngineService(api(
                new PlaybackStartResult.NotFound("x"), Optional.empty()));
        assertDoesNotThrow(() -> service.fadeIn(playerId));
        assertDoesNotThrow(() -> service.fadeOut(playerId));
        assertDoesNotThrow(() -> service.cancelFade(playerId));
    }
}
