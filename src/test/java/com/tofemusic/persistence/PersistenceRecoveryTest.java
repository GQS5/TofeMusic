package com.tofemusic.persistence;

import com.tofemusic.favorites.FavoritesFormatException;
import com.tofemusic.favorites.FavoritesYaml;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.playlist.PlaylistFormatException;
import com.tofemusic.playlist.PlaylistYaml;
import com.tofemusic.settings.OverlayStyle;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsFormatException;
import com.tofemusic.settings.SettingsYaml;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistenceRecoveryTest {

    @Test
    void settingsEmptyFileIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize(""));
    }

    @Test
    void settingsReturnsDefaultsWhenNoFieldsPresent() {
        PlayerSettings result = SettingsYaml.deserialize("# empty with comment\n");
        assertEquals(PlayerSettings.defaults(), result);
    }

    @Test
    void settingsUnknownKeyIsRejected() {
        assertThrows(SettingsFormatException.class, () ->
                SettingsYaml.deserialize("volume: 100\ngarbage: yes\n"));
    }

    @Test
    void settingsMalformedNumberIsRejected() {
        assertThrows(SettingsFormatException.class, () ->
                SettingsYaml.deserialize("volume: not-a-number\n"));
    }

    @Test
    void settingsMalformedBooleanIsRejected() {
        assertThrows(SettingsFormatException.class, () ->
                SettingsYaml.deserialize("shuffle: maybe\n"));
    }

    @Test
    void settingsPartialFileUsesDefaultsForMissing() {
        PlayerSettings result = SettingsYaml.deserialize("volume: 40\n");
        assertEquals(40, result.volume());
        assertEquals(1.0, result.playbackSpeed());
        assertEquals(RepeatMode.NONE, result.repeatMode());
    }

    @Test
    void favoritesEmptyFileIsRejected() {
        assertThrows(FavoritesFormatException.class, () -> FavoritesYaml.deserialize(""));
    }

    @Test
    void favoritesUnknownTopLevelKeyIsRejected() {
        assertThrows(FavoritesFormatException.class, () ->
                FavoritesYaml.deserialize("garbage: yes\n"));
    }

    @Test
    void favoritesNonEmptyInlineValueIsRejected() {
        assertThrows(FavoritesFormatException.class, () ->
                FavoritesYaml.deserialize("songs: inline-value\n"));
    }

    @Test
    void favoritesCommentOnlyResultsInEmptySet() {
        Set<String> result = FavoritesYaml.deserialize("# no favorites yet\n");
        assertTrue(result.isEmpty());
    }

    @Test
    void playlistEmptyFileIsRejected() {
        assertThrows(PlaylistFormatException.class, () -> PlaylistYaml.deserialize(""));
    }

    @Test
    void playlistMissingNameIsRejected() {
        assertThrows(PlaylistFormatException.class, () ->
                PlaylistYaml.deserialize("entries:\n"));
    }

    @Test
    void playlistInvalidShuffleValueIsRejected() {
        assertThrows(PlaylistFormatException.class, () ->
                PlaylistYaml.deserialize("name: Test\nshuffle: maybe\n"));
    }

    @Test
    void playlistUnknownTopLevelKeyIsRejected() {
        assertThrows(PlaylistFormatException.class, () ->
                PlaylistYaml.deserialize("name: Test\ngarbage: yes\n"));
    }

    @Test
    void favoritesRoundTripPreservesQuotedSongId() {
        Set<String> original = Set.of("Song # 5", "Song: Best", "True Blue");
        String serialized = FavoritesYaml.serialize(original);
        Set<String> restored = FavoritesYaml.deserialize(serialized);
        assertEquals(original, restored);
    }

    @Test
    void settingsRoundTripPreservesUnusualValues() {
        PlayerSettings original = new PlayerSettings(75, 1.75, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, true, 48);
        PlayerSettings restored = SettingsYaml.deserialize(SettingsYaml.serialize(original));
        assertEquals(original, restored);
    }
}
