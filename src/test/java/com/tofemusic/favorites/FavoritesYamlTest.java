package com.tofemusic.favorites;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FavoritesYamlTest {

    @Test
    void roundTripPreservesSongIds() {
        Set<String> ids = Set.of("bad-apple", "summer-breeze", "my tune.nbs");
        Set<String> reloaded = FavoritesYaml.deserialize(FavoritesYaml.serialize(ids));
        assertEquals(ids, reloaded);
    }

    @Test
    void serializeSortsDeterministically() {
        String content = FavoritesYaml.serialize(Set.of("zeta", "Alpha", "mid"));
        String again = FavoritesYaml.serialize(Set.of("mid", "Alpha", "zeta"));
        assertEquals(content, again, "output order must be stable across calls");
        assertTrue(content.indexOf("Alpha") < content.indexOf("mid"));
        assertTrue(content.indexOf("mid") < content.indexOf("zeta"));
    }

    @Test
    void serializeQuotesProblematicSongIds() {
        String content = FavoritesYaml.serialize(Set.of("a b", "true"));
        assertTrue(content.contains("\"a b\""));
        assertTrue(content.contains("\"true\""));
    }

    @Test
    void emptySetSerializesAndRoundTrips() {
        String content = FavoritesYaml.serialize(Set.of());
        assertTrue(content.contains("songs:"));
        assertEquals(Set.of(), FavoritesYaml.deserialize(content));
    }

    @Test
    void deserializeParsesHandWrittenFile() {
        String content = "songs:\n  - bad-apple\n  - \"summer breeze\"\n";
        assertEquals(Set.of("bad-apple", "summer breeze"), FavoritesYaml.deserialize(content));
    }

    @Test
    void deserializeIgnoresBlankLinesAndComments() {
        String content = "# favorites\nsongs:\n  - alpha\n\n  - beta # trailing note\n";
        assertEquals(Set.of("alpha", "beta"), FavoritesYaml.deserialize(content));
    }

    @Test
    void deduplicatesCaseInsensitively() {
        assertEquals(Set.of("Bad Apple"), FavoritesYaml.deserialize("songs:\n  - Bad Apple\n  - bad apple\n"));
    }

    @Test
    void blankContentThrows() {
        assertThrows(FavoritesFormatException.class, () -> FavoritesYaml.deserialize(""));
        assertThrows(FavoritesFormatException.class, () -> FavoritesYaml.deserialize("  \n"));
    }

    @Test
    void unknownTopLevelKeyThrows() {
        assertThrows(FavoritesFormatException.class,
                () -> FavoritesYaml.deserialize("playlist: x\nsongs:\n  - alpha\n"));
    }

    @Test
    void malformedEntryThrows() {
        assertThrows(FavoritesFormatException.class, () -> FavoritesYaml.deserialize("songs: inline\n"));
    }
}
