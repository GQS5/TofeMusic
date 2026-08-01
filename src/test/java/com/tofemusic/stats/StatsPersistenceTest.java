package com.tofemusic.stats;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsPersistenceTest {

    @Test
    void emptyFileIsRejected() {
        assertThrows(StatsFormatException.class, () -> StatsYaml.deserialize(""));
    }

    @Test
    void unknownTopLevelKeyIsRejected() {
        assertThrows(StatsFormatException.class, () ->
                StatsYaml.deserialize("garbage: 1\n"));
    }

    @Test
    void negativeTopLevelValuesAreClamped() {
        String content = "listening-ms: -1000\nsongs-played: -5\n";
        PlayerStatsData data = StatsYaml.deserialize(content);
        assertEquals(0, data.listeningMillis());
        assertEquals(0, data.songsPlayed());
    }

    @Test
    void negativeMapEntryValuesAreClamped() {
        String content = "listening-ms: 5000\nsongs-played: 3\nplays:\n  good: 5\n  bad: -2\n";
        PlayerStatsData data = StatsYaml.deserialize(content);
        assertEquals(5000, data.listeningMillis());
        assertEquals(3, data.songsPlayed());
        assertTrue(data.songPlays().get("good") == 5);
        assertTrue(data.songPlays().get("bad") == 0);
    }

    @Test
    void emptyContentReturnsZeroStats() {
        String content = "# stats for player\nplays:\nartists:\nrecently-played:\nfirst-seen:\n";
        PlayerStatsData data = StatsYaml.deserialize(content);
        assertEquals(0, data.listeningMillis());
        assertEquals(0, data.songsPlayed());
    }

    @Test
    void stripCommentPreservesHashInsideQuotedValues() {
        String content = "plays:\n  \"Song # 5\": 10\n";
        PlayerStatsData data = StatsYaml.deserialize(content);
        assertEquals(10, data.songPlays().get("Song # 5"));
    }
}
