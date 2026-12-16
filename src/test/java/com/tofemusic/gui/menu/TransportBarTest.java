package com.tofemusic.gui.menu;

import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransportBarTest {

    private final Messages messages = Messages.defaults();

    @Test
    void idleBarCoversTheWholeBottomRow() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals(9, bar.slots().size());
        assertEquals(Slots.BAR_CLOSE, bar.slots().get(0).slot());
        assertEquals(Slots.BAR_STATUS, bar.slots().get(8).slot());
        for (MenuSlot slot : bar.slots()) {
            assertTrue(slot.slot() >= Slots.BAR_FIRST && slot.slot() <= Slots.BAR_LAST,
                    "bar slot " + slot.slot() + " must live inside the reserved row");
        }
    }

    @Test
    void idleBarHasTransportActionsButInertTracks() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals(new MenuAction.Close(), action(bar, Slots.BAR_CLOSE));
        assertEquals(new MenuAction.Repeat(), action(bar, Slots.BAR_REPEAT));
        assertEquals(new MenuAction.PlayPause(), action(bar, Slots.BAR_PLAY));
        assertEquals(new MenuAction.Shuffle(), action(bar, Slots.BAR_SHUFFLE));
        assertInstanceOf(MenuAction.Open.class, action(bar, Slots.BAR_NOW_PLAYING));
        assertTrue(action(bar, Slots.BAR_NOW_PLAYING) instanceof MenuAction.Open open
                && "now-playing".equals(open.viewId()));
        assertNull(action(bar, Slots.BAR_STATUS), "status is display-only");
    }

    @Test
    void idleBarShowsPlayIconAndNothingPlayingStatus() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals("play", icon(bar, Slots.BAR_PLAY));
        assertTrue(item(bar, Slots.BAR_STATUS).lore().get(0).contains("Nothing playing"));
    }

    @Test
    void playingShowsPauseIconAndPlayingStatus() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "my-song",
                false, PlaylistRepeat.NONE, false, true, 0, 0);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertEquals("pause", icon(bar, Slots.BAR_PLAY));
        assertTrue(item(bar, Slots.BAR_STATUS).lore().get(0).contains("my-song"));
        assertInstanceOf(MenuAction.FavoriteCurrent.class, action(bar, Slots.BAR_FAVORITE));
        assertNull(action(bar, Slots.BAR_PREV), "direct session still has no prev/next");
    }

    @Test
    void pausedShowsPlayIconAndPausedMarker() {
        TransportContext ctx = new TransportContext(PlaybackState.PAUSED, "my-song",
                false, PlaylistRepeat.NONE, false, false, 0, 0);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertEquals("play", icon(bar, Slots.BAR_PLAY), "paused state shows play (resume)");
        assertTrue(item(bar, Slots.BAR_STATUS).lore().get(0).contains("\u23F8"),
                "paused status carries the paused marker");
    }

    @Test
    void activePlaylistWiresTrackNavigation() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1",
                true, PlaylistRepeat.ALL, true, false, 0, 0);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertInstanceOf(MenuAction.PreviousTrack.class, action(bar, Slots.BAR_PREV));
        assertInstanceOf(MenuAction.NextTrack.class, action(bar, Slots.BAR_NEXT));
        assertInstanceOf(MenuAction.FavoriteCurrent.class, action(bar, Slots.BAR_FAVORITE));
    }

    @Test
    void repeatShowsActivePlaylistMode() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1",
                true, PlaylistRepeat.ONE, false, false, 0, 0);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertTrue(item(bar, Slots.BAR_REPEAT).name().contains("One"),
                "bar repeat shows the playlist's active mode: " + item(bar, Slots.BAR_REPEAT).name());
    }

    @Test
    void directSessionShowsSessionRepeatAndRandomShuffle() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1", false,
                PlaylistRepeat.NONE, false, false, 0, 0, com.tofemusic.model.RepeatMode.ALL);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertTrue(item(bar, Slots.BAR_REPEAT).name().contains("All"),
                "direct session shows its own repeat mode: " + item(bar, Slots.BAR_REPEAT).name());
        assertTrue(item(bar, Slots.BAR_SHUFFLE).name().contains("Random"),
                "direct session shuffle means a random song");
    }

    @Test
    void idleTrackControlsAreVisuallyDisabled() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertTrue(item(bar, Slots.BAR_PREV).lore().get(0).contains("Unavailable"));
        assertTrue(item(bar, Slots.BAR_NEXT).lore().get(0).contains("Unavailable"));
        assertTrue(item(bar, Slots.BAR_FAVORITE).lore().get(0).contains("Unavailable"));
    }

    @Test
    void favoriteShowsOnStateWhenCurrentSongIsFavorite() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1",
                true, PlaylistRepeat.NONE, false, true, 0, 0);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertTrue(item(bar, Slots.BAR_FAVORITE).name().contains("\u2665"),
                "favorite-on state carries the filled heart");
    }

    @Test
    void activeSessionShowsLiveProgressLine() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "my-song",
                false, PlaylistRepeat.NONE, false, false, 90, 210);
        BarLayout bar = TransportBar.build(messages, ctx);
        List<String> lore = item(bar, Slots.BAR_STATUS).lore();
        assertEquals(2, lore.size(), "status shows song + progress, got: " + lore);
        assertTrue(lore.get(1).contains("1:30"), "position formats as m:ss, got: " + lore.get(1));
        assertTrue(lore.get(1).contains("3:30"), "length formats as m:ss, got: " + lore.get(1));
    }

    @Test
    void idleStatusHasNoProgressLine() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals(1, item(bar, Slots.BAR_STATUS).lore().size(),
                "idle status is a single line, no progress");
    }

    private static MenuItem item(BarLayout bar, int slot) {
        for (MenuSlot entry : bar.slots()) {
            if (entry.slot() == slot) {
                return entry.item();
            }
        }
        throw new AssertionError("no bar slot " + slot);
    }

    private static String icon(BarLayout bar, int slot) {
        return item(bar, slot).icon().key();
    }

    private static MenuAction action(BarLayout bar, int slot) {
        for (MenuSlot entry : bar.slots()) {
            if (entry.slot() == slot) {
                return entry.action();
            }
        }
        return null;
    }
}
