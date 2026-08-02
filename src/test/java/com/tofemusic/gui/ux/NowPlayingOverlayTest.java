package com.tofemusic.gui.ux;

import com.tofemusic.messages.Messages;
import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NowPlayingOverlayTest {

    private static final long DURATION = 1000;

    private final RecordingDisplay display = new RecordingDisplay();
    private final Messages messages = Messages.defaults();
    private final GradientAnimator gradient = new GradientAnimator(
            new int[]{0xFF0000, 0x00FF00, 0x0000FF}, 600);

    private NowPlayingOverlay overlay() {
        return new NowPlayingOverlay(display, messages, gradient, DURATION);
    }

    private static PlaybackSession playing(UUID playerId, String songId) {
        Song song = TestSongs.syntheticSong(songId, 100, 10);
        return new PlaybackSession(UUID.randomUUID(), playerId, song, LoopPolicy.disabled(),
                System.currentTimeMillis(), PlaybackState.PLAYING, 0, 0);
    }

    @Test
    void songStartEventActivatesOverlay() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        assertTrue(overlay.isActive(id), "song start should activate the overlay");
        assertEquals("bad apple", overlay.session(id).songName());
        assertEquals(1, overlay.activeCount());
    }

    @Test
    void songChangedRestartsOverlay() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "first"));
        OverlaySession before = overlay.session(id);
        long firstStart = before.startedAtMillis();
        overlay.onLoop(playing(id, "second"));
        OverlaySession after = overlay.session(id);
        assertTrue(after.startedAtMillis() >= firstStart, "loop/change restarts the timer");
        assertEquals("second", after.songName());
        assertTrue(overlay.isActive(id));
    }

    @Test
    void stopEventDismissesAndClears() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        overlay.onStop(playing(id, "bad apple"));
        assertFalse(overlay.isActive(id));
        assertTrue(display.cleared.contains(id), "stop should clear the display");
    }

    @Test
    void pauseEventDismissesAndClears() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        overlay.onPause(playing(id, "bad apple"));
        assertFalse(overlay.isActive(id));
        assertTrue(display.cleared.contains(id), "pause should clear the display");
    }

    @Test
    void resumeEventReactivatesOverlay() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        overlay.onPause(playing(id, "bad apple"));
        overlay.onResume(playing(id, "bad apple"));
        assertTrue(overlay.isActive(id), "resume should show the toast again");
    }

    @Test
    void tickSendsGradientTextWithFadeAlpha() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        long start = overlay.session(id).startedAtMillis();

        overlay.tick(start + 100); // halfway through the 200ms fade-in
        assertEquals(1, display.shown.size());
        RecordingDisplay.Shown shown = display.shown.get(0);
        assertEquals(id, shown.id());
        assertEquals(0.5, shown.progress(), 0.001, "fade alpha passed through as progress");
        assertTrue(shown.text().startsWith("&x"), "text is gradient color-coded");
        String plain = shown.text().replaceAll("&x(&[0-9A-Fa-f]){6}", "");
        assertTrue(plain.contains("bad apple"), "song name present in the toast, got: " + plain);
    }

    @Test
    void tickReRendersEveryStep() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        long start = overlay.session(id).startedAtMillis();
        overlay.tick(start + 100);
        overlay.tick(start + 300);
        assertEquals(2, display.shown.size());
    }

    @Test
    void tickExpiresAndClearsAfterDuration() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        long start = overlay.session(id).startedAtMillis();

        overlay.tick(start + DURATION);
        assertFalse(overlay.isActive(id), "overlay should expire after the duration");
        assertTrue(display.cleared.contains(id), "expiry should clear the display");
        assertEquals(0, overlay.activeCount());
    }

    @Test
    void tickAfterExpirySendsNothing() {
        NowPlayingOverlay overlay = overlay();
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        long start = overlay.session(id).startedAtMillis();
        overlay.tick(start + DURATION);
        int shownBefore = display.shown.size();
        overlay.tick(start + DURATION + 500);
        assertEquals(shownBefore, display.shown.size(), "no further renders after expiry");
    }

    @Test
    void playersAreIndependent() {
        NowPlayingOverlay overlay = overlay();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        overlay.onStart(playing(a, "alpha"));
        assertTrue(overlay.isActive(a));
        assertFalse(overlay.isActive(b));
        overlay.onStop(playing(a, "alpha"));
        assertFalse(overlay.isActive(a));
        assertTrue(display.cleared.contains(a));
        assertFalse(display.cleared.contains(b));
    }

    @Test
    void nullAndEmptyEventsAreIgnored() {
        NowPlayingOverlay overlay = overlay();
        overlay.onStart(null);
        overlay.onStop(null);
        overlay.onPause(null);
        assertEquals(0, overlay.activeCount());
    }

    @Test
    void closeAllDismissesEveryPlayer() {
        NowPlayingOverlay overlay = overlay();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        overlay.onStart(playing(a, "alpha"));
        overlay.onStart(playing(b, "beta"));
        overlay.closeAll();
        assertFalse(overlay.isActive(a));
        assertFalse(overlay.isActive(b));
        assertTrue(display.cleared.contains(a));
        assertTrue(display.cleared.contains(b));
        assertEquals(0, overlay.activeCount());
    }

    @Test
    void closeAllWithNoSessionsIsSafe() {
        overlay().closeAll();
    }

    @Test
    void tickDoesNotBlockOnAsyncSessionRead() {
        CompletableFuture<Optional<PlaybackSession>> pending = new CompletableFuture<>();
        NowPlayingOverlay overlay = new NowPlayingOverlay(display, messages, gradient, DURATION,
                stubMusicApi(pending), null);
        UUID id = UUID.randomUUID();
        overlay.onStart(playing(id, "bad apple"));
        long start = overlay.session(id).startedAtMillis();

        overlay.tick(start + 100);
        assertEquals(0, display.shown.size(), "no render while the async session read is pending");

        pending.complete(Optional.of(playing(id, "bad apple")));
        assertEquals(1, display.shown.size(), "render happens once the session snapshot resolves");
    }

    private static com.tofemusic.api.MusicAPI stubMusicApi(CompletableFuture<Optional<PlaybackSession>> sessionFuture) {
        return (com.tofemusic.api.MusicAPI) java.lang.reflect.Proxy.newProxyInstance(
                com.tofemusic.api.MusicAPI.class.getClassLoader(),
                new Class<?>[]{com.tofemusic.api.MusicAPI.class},
                (target, method, args) -> {
                    if (method.getName().equals("getSessionAsync")) {
                        return sessionFuture;
                    }
                    if (method.getName().equals("getSession")) {
                        return Optional.empty();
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
                    return null;
                });
    }

    private static final class RecordingDisplay implements OverlayDisplay {

        final List<Shown> shown = new ArrayList<>();
        final List<UUID> cleared = new ArrayList<>();

        @Override
        public void show(UUID playerId, String formattedText, double progress) {
            shown.add(new Shown(playerId, formattedText, progress));
        }

        @Override
        public void clear(UUID playerId) {
            cleared.add(playerId);
        }

        record Shown(UUID id, String text, double progress) {
        }
    }
}
