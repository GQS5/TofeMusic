package com.tofemusic.gui.menu;

import com.tofemusic.messages.Messages;
import com.tofemusic.test.TestText;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransportBarTest {

    private final Messages messages = Messages.defaults();

    @Test
    void barHasExactlyFourCentredSlots() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals(List.of(Slots.BAR_REPEAT, Slots.BAR_PREV, Slots.BAR_NOW_PLAYING, Slots.BAR_NEXT),
                bar.slots().stream().map(MenuSlot::slot).toList());
        for (MenuSlot slot : bar.slots()) {
            assertTrue(slot.slot() >= Slots.BAR_FIRST && slot.slot() <= Slots.BAR_LAST,
                    "bar slot " + slot.slot() + " must live inside the reserved row");
        }
    }

    @Test
    void idleBarWiresRepeatAndNowPlayingOnly() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertEquals(new MenuAction.Repeat(), action(bar, Slots.BAR_REPEAT));
        assertNull(action(bar, Slots.BAR_PREV), "no previous track without a playlist");
        assertNull(action(bar, Slots.BAR_NEXT), "no next track without a playlist");
        assertInstanceOf(MenuAction.Open.class, action(bar, Slots.BAR_NOW_PLAYING));
        assertTrue(action(bar, Slots.BAR_NOW_PLAYING) instanceof MenuAction.Open open
                && "now-playing".equals(open.viewId()));
    }

    @Test
    void idleNowPlayingExplainsTheEmptyState() {
        BarLayout bar = TransportBar.build(messages, TransportContext.idle());
        assertTrue(TestText.plain(item(bar, Slots.BAR_NOW_PLAYING).name()).contains("Nothing playing"));
        assertFalse(item(bar, Slots.BAR_NOW_PLAYING).lore().isEmpty());
    }

    @Test
    void playingShowsTheSongInTheCentralButton() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "my-song", "Zun",
                90, 210, false, false);
        BarLayout bar = TransportBar.build(messages, ctx);
        MenuItem now = item(bar, Slots.BAR_NOW_PLAYING);
        assertTrue(TestText.plain(now.name()).contains("my-song"), "central button names the song: " + now.name());
        String lore = String.join(" ", now.lore());
        assertTrue(lore.contains("Zun"), "artist line: " + lore);
        assertTrue(lore.contains("1:30"), "position formats as m:ss: " + lore);
        assertTrue(lore.contains("3:30"), "length formats as m:ss: " + lore);
    }

    @Test
    void pausedUsesThePausedMarker() {
        TransportContext ctx = new TransportContext(PlaybackState.PAUSED, "my-song", "Zun",
                0, 100, false, false);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertTrue(TestText.plain(item(bar, Slots.BAR_NOW_PLAYING).name()).contains("\u275A\u275A"),
                "paused state carries the paused marker");
    }

    @Test
    void activePlaylistEnablesTrackNavigation() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1", "Zun",
                0, 0, false, true);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertInstanceOf(MenuAction.PreviousTrack.class, action(bar, Slots.BAR_PREV));
        assertInstanceOf(MenuAction.NextTrack.class, action(bar, Slots.BAR_NEXT));
    }

    @Test
    void directSessionHasNoPrevNext() {
        TransportContext ctx = new TransportContext(PlaybackState.PLAYING, "song-1", "Zun",
                0, 0, false, false);
        BarLayout bar = TransportBar.build(messages, ctx);
        assertNull(action(bar, Slots.BAR_PREV));
        assertNull(action(bar, Slots.BAR_NEXT));
        assertTrue(item(bar, Slots.BAR_PREV).lore().get(0).contains("Nothing to skip"),
                "disabled controls explain why: " + item(bar, Slots.BAR_PREV).lore());
    }

    @Test
    void repeatOnShowsTheOnState() {
        TransportContext on = new TransportContext(PlaybackState.PLAYING, "song-1", "Zun",
                0, 0, true, false);
        TransportContext off = new TransportContext(PlaybackState.PLAYING, "song-1", "Zun",
                0, 0, false, false);
        assertTrue(TestText.plain(item(TransportBar.build(messages, on), Slots.BAR_REPEAT).name()).contains("On"));
        assertTrue(TestText.plain(item(TransportBar.build(messages, off), Slots.BAR_REPEAT).name()).contains("Off"));
    }

    @Test
    void repeatOnTreatsTheLegacyAllModeAsOn() {
        assertTrue(TransportContext.repeatOn(RepeatMode.ONE));
        assertTrue(TransportContext.repeatOn(RepeatMode.ALL), "the old ALL mode is still 'on'");
        assertFalse(TransportContext.repeatOn(RepeatMode.NONE));
        assertFalse(TransportContext.repeatOn(null));
    }

    private static MenuItem item(BarLayout bar, int slot) {
        for (MenuSlot entry : bar.slots()) {
            if (entry.slot() == slot) {
                return entry.item();
            }
        }
        throw new AssertionError("no bar slot " + slot);
    }

    private static MenuAction action(BarLayout bar, int slot) {
        for (MenuSlot entry : bar.slots()) {
            if (entry.slot() == slot) {
                return entry.action();
            }
        }
        throw new AssertionError("no bar slot " + slot);
    }
}
