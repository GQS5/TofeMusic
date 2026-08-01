package com.tofemusic.command;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistEntry;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaylistFormatterTest {

    private final Messages messages = Messages.defaults();

    @Test
    void crudMessagesIncludePlaylistName() {
        Playlist playlist = new Playlist("Roadtrip", List.of(PlaylistEntry.of("alpha")), PlaylistRepeat.ALL, true);
        assertTrue(PlaylistFormatter.created(messages, playlist).contains("Roadtrip"));
        assertTrue(PlaylistFormatter.deleted(messages, playlist).contains("Roadtrip"));
        assertTrue(PlaylistFormatter.renamed(messages, playlist).contains("Roadtrip"));
        assertTrue(PlaylistFormatter.added(messages, playlist).contains("1"));
        assertTrue(PlaylistFormatter.removed(messages, playlist, 2).contains("2"));
        assertTrue(PlaylistFormatter.cleared(messages, playlist).contains("Roadtrip"));
        assertTrue(PlaylistFormatter.updated(messages, playlist).contains("Roadtrip"));
    }

    @Test
    void listedRendersEachPlaylistAndEmptyState() {
        List<String> lines = PlaylistFormatter.listed(messages, List.of(
                new PlaylistInfo("Roadtrip", 3, PlaylistRepeat.ALL, true),
                new PlaylistInfo("Chill", 0, PlaylistRepeat.NONE, false)));
        assertTrue(lines.size() >= 3);
        assertTrue(String.join("\n", lines).contains("Roadtrip"));
        assertTrue(String.join("\n", lines).contains("Chill"));
        assertTrue(String.join("\n", lines).contains("all"));

        List<String> empty = PlaylistFormatter.listed(messages, List.of());
        assertTrue(String.join("\n", empty).contains("No playlists"));
    }

    @Test
    void shownRendersEntriesInOrder() {
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), "Roadtrip", -1,
                List.of("alpha", "beta"), null, PlaylistRepeat.NONE, false, PlaybackState.STOPPED, 0.0);
        List<String> lines = PlaylistFormatter.shown(messages, snapshot);
        assertTrue(lines.get(0).contains("Roadtrip"));
        assertTrue(lines.get(1).contains("1.") && lines.get(1).contains("alpha"), "first entry numbered");
        assertTrue(lines.get(2).contains("2.") && lines.get(2).contains("beta"), "second entry numbered");
        assertTrue(String.join("\n", lines).contains("off"));
    }

    @Test
    void statusUsesPlayingStateAndPosition() {
        PlaylistSnapshot snapshot = new PlaylistSnapshot(UUID.randomUUID(), "Roadtrip", 1,
                List.of("alpha", "beta"), "beta", PlaylistRepeat.ONE, false, PlaybackState.PLAYING, 0.0);
        String status = String.join("\n", PlaylistFormatter.status(messages, snapshot));
        assertTrue(status.contains("Roadtrip"));
        assertTrue(status.contains("beta"));
        assertTrue(status.contains("2/2"));
    }

    @Test
    void helpListsEveryAction() {
        List<String> lines = PlaylistFormatter.help(messages);
        String joined = String.join("\n", lines);
        for (PlaylistAction action : PlaylistAction.values()) {
            if (action != PlaylistAction.HELP) {
                assertTrue(joined.contains(action.action()), "help mentions " + action.action());
            }
        }
    }
}
