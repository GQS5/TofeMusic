package com.tofemusic.playlist;

import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistYamlTest {

    @Test
    void roundTripPreservesEverything() {
        Playlist playlist = new Playlist("My Mix 2024", List.of(
                PlaylistEntry.of(UUID.fromString("00000000-0000-0000-0000-000000000001"), "alpha"),
                PlaylistEntry.of(UUID.fromString("00000000-0000-0000-0000-000000000002"), "beta"),
                PlaylistEntry.of(UUID.fromString("00000000-0000-0000-0000-000000000003"), "alpha")),
                PlaylistRepeat.ALL, true);

        Playlist reloaded = PlaylistYaml.deserialize(PlaylistYaml.serialize(playlist));

        assertEquals("My Mix 2024", reloaded.getName());
        assertEquals(PlaylistRepeat.ALL, reloaded.getRepeat());
        assertTrue(reloaded.isShuffle());
        assertEquals(3, reloaded.size());
        assertEquals(playlist.getEntries(), reloaded.getEntries());
        assertEquals("00000000-0000-0000-0000-000000000001", reloaded.getEntries().get(0).entryId().toString());
        assertEquals("alpha", reloaded.getEntries().get(2).songId());
    }

    @Test
    void roundTripPreservesEmptyPlaylist() {
        Playlist playlist = new Playlist("empty", List.of(), PlaylistRepeat.NONE, false);
        Playlist reloaded = PlaylistYaml.deserialize(PlaylistYaml.serialize(playlist));
        assertEquals("empty", reloaded.getName());
        assertTrue(reloaded.isEmpty());
    }

    @Test
    void songIdsWithSpecialCharactersAreQuotedAndRoundTrip() {
        Playlist playlist = new Playlist("quotes", List.of(PlaylistEntry.of("a b#c:d")), null, false);
        Playlist reloaded = PlaylistYaml.deserialize(PlaylistYaml.serialize(playlist));
        assertEquals("a b#c:d", reloaded.getEntries().get(0).songId());
    }

    @Test
    void rejectsBlankAndMissingName() {
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize(""));
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize("repeat: ALL\nshuffle: false\nentries: []"));
    }

    @Test
    void rejectsUnknownTopLevelKeys() {
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize("name: p\nbogus: true\nentries: []"));
    }

    @Test
    void rejectsMalformedEntry() {
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize(
                "name: p\nentries:\n  - id: not-a-uuid\n    song: alpha"));
    }

    @Test
    void rejectsInvalidRepeatValue() {
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize(
                "name: p\nrepeat: SOMETIMES\nshuffle: false\nentries: []"));
    }

    @Test
    void ignoresCommentsAndBlankLines() {
        String yaml = "# comment\n\nname: p\nrepeat: NONE\nshuffle: false\nentries: []\n";
        Playlist playlist = PlaylistYaml.deserialize(yaml);
        assertEquals("p", playlist.getName());
    }
}
