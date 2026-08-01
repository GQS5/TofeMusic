package com.tofemusic.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistModelTest {

    @Test
    void playlistTrimsAndRejectsBlankName() {
        assertEquals("My Mix", new Playlist("  My Mix  ", List.of(), null, false).getName());
        assertThrows(IllegalArgumentException.class, () -> new Playlist("   ", List.of(), null, false));
        assertThrows(IllegalArgumentException.class, () -> new Playlist(null, List.of(), null, false));
    }

    @Test
    void playlistDefaultsRepeatToNone() {
        Playlist playlist = new Playlist("p", List.of(), null, false);
        assertEquals(PlaylistRepeat.NONE, playlist.getRepeat());
        assertTrue(playlist.isEmpty());
    }

    @Test
    void playlistCopiesEntriesDefensively() {
        List<PlaylistEntry> mutable = new ArrayList<>(List.of(PlaylistEntry.of("alpha")));
        Playlist playlist = new Playlist("p", mutable, PlaylistRepeat.ALL, false);
        mutable.add(PlaylistEntry.of("beta"));
        assertEquals(1, playlist.size());
        assertThrows(UnsupportedOperationException.class, () -> playlist.getEntries().add(PlaylistEntry.of("x")));
    }

    @Test
    void playlistSongIdsReflectsEntriesInOrder() {
        Playlist playlist = new Playlist("p", List.of(
                PlaylistEntry.of("alpha"), PlaylistEntry.of("beta"), PlaylistEntry.of("alpha")), null, false);
        assertEquals(List.of("alpha", "beta", "alpha"), playlist.getSongIds());
    }

    @Test
    void duplicateSongIdsAreDistinctEntries() {
        List<PlaylistEntry> entries = List.of(PlaylistEntry.of("alpha"), PlaylistEntry.of("alpha"));
        assertNotSame(entries.get(0).entryId(), entries.get(1).entryId());
        Playlist playlist = new Playlist("p", entries, null, false);
        assertEquals(2, playlist.size());
    }

    @Test
    void playlistWithersReturnIndependentInstances() {
        Playlist base = new Playlist("p", List.of(PlaylistEntry.of("alpha")), PlaylistRepeat.NONE, false);
        Playlist shuffled = base.withShuffle(true);
        Playlist repeated = base.withRepeat(PlaylistRepeat.ONE);
        assertTrue(shuffled.isShuffle());
        assertFalse(base.isShuffle());
        assertEquals(PlaylistRepeat.ONE, repeated.getRepeat());
        assertEquals(PlaylistRepeat.NONE, base.getRepeat());
        assertEquals("renamed", base.withName("  renamed  ").getName());
    }

    @Test
    void playlistEntryNormalizesSongId() {
        PlaylistEntry entry = PlaylistEntry.of("  My Song.NBS  ");
        assertEquals("my song.nbs", entry.songId());
        assertEquals("my song.nbs", PlaylistEntry.of(UUID.randomUUID(), "MY SONG.nbs").songId());
    }

    @Test
    void playlistEqualsIgnoresObjectIdentityButNotContent() {
        Playlist a = new Playlist("p", List.of(PlaylistEntry.of("alpha")), PlaylistRepeat.ALL, true);
        Playlist b = new Playlist("p", List.of(PlaylistEntry.of("alpha")), PlaylistRepeat.ALL, true);
        assertEquals(a, b);
        assertFalse(a.equals(new Playlist("p", List.of(), PlaylistRepeat.ALL, true)));
    }

    @Test
    void snapshotDefaultsAreSane() {
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), "p", -1,
                List.of("alpha"), null, null, false, null, 0.0);
        assertEquals(PlaylistRepeat.NONE, snapshot.getRepeat());
        assertEquals(PlaybackState.STOPPED, snapshot.getState());
        assertEquals(-1, snapshot.getCurrentIndex());
        assertFalse(snapshot.isActive());
    }

    @Test
    void snapshotDefendsAgainstCallerMutation() {
        List<String> order = new ArrayList<>(List.of("a", "b"));
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), "p", 0, order, "a",
                PlaylistRepeat.ALL, true, PlaybackState.PLAYING, 10.0);
        order.add("c");
        assertEquals(List.of("a", "b"), snapshot.getEffectiveOrder());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.getEffectiveOrder().add("z"));
    }

    @Test
    void snapshotClampsIndexAndPosition() {
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), "p", -7,
                List.of("a"), "a", null, false, null, -3.0);
        assertEquals(-1, snapshot.getCurrentIndex());
        assertEquals(0.0, snapshot.getPositionTicks());
    }
}
