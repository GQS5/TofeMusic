package com.tofemusic.stats;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Codec tests for {@link StatsYaml}: deterministic round trips, sorted output,
 * and rejection of malformed content.
 */
class StatsYamlTest {

    @Test
    void roundTripPreservesEveryField() {
        PlayerStatsData data = new PlayerStatsData();
        data.recordSongStart("bad-apple", "Zun", 1000);
        data.recordSongStart("summer-breeze", "Zed", 2000);
        data.recordSongStart("bad-apple", "Zun", 3000);
        data.stop(5000);

        String yaml = StatsYaml.serialize(data);
        PlayerStatsData restored = StatsYaml.deserialize(yaml);
        PlayerStats stats = restored.snapshot();

        assertEquals(data.songsPlayed(), stats.songsPlayed());
        assertEquals(data.listeningMillis(), stats.totalListeningMillis());
        assertEquals(data.songPlays(), restored.songPlays());
        assertEquals(data.artistPlays(), restored.artistPlays());
        assertEquals(data.recentlyPlayed(), restored.recentlyPlayed());
        assertEquals(data.firstSeen(), restored.firstSeen());
    }

    @Test
    void outputIsSortedAndDeterministic() {
        PlayerStatsData data = new PlayerStatsData();
        data.recordSongStart("zebra", "Zed", 1000);
        data.recordSongStart("apple", "Ace", 2000);
        data.recordSongStart("mango", "Bee", 3000);
        data.stop(4000);

        String first = StatsYaml.serialize(data);
        String second = StatsYaml.serialize(data);
        assertEquals(first, second, "serialization is deterministic");

        int apple = first.indexOf("apple");
        int mango = first.indexOf("mango");
        int zebra = first.indexOf("zebra");
        assertTrue(apple >= 0 && mango > apple && zebra > mango, "play map is sorted by key");
    }

    @Test
    void emptyDataRoundTrips() {
        PlayerStatsData data = new PlayerStatsData();
        PlayerStats restored = StatsYaml.deserialize(StatsYaml.serialize(data)).snapshot();
        assertEquals(0, restored.songsPlayed());
        assertEquals(0, restored.totalListeningMillis());
        assertTrue(restored.recentlyPlayed().isEmpty());
        assertTrue(restored.firstSeen().isEmpty());
    }

    @Test
    void blankContentIsRejected() {
        assertThrows(StatsFormatException.class, () -> StatsYaml.deserialize("   \n"));
        assertThrows(StatsFormatException.class, () -> StatsYaml.deserialize(null));
    }

    @Test
    void unknownTopLevelKeyIsRejected() {
        assertThrows(StatsFormatException.class, () -> StatsYaml.deserialize("bogus: 1\n"));
    }

    @Test
    void malformedNumberIsRejected() {
        assertThrows(StatsFormatException.class, () -> StatsYaml.deserialize("listening-ms: nope\n"));
    }

    @Test
    void negativeCountsAreClampedToZero() {
        PlayerStats restored = StatsYaml.deserialize("listening-ms: -5\nsongs-played: -3\n").snapshot();
        assertEquals(0, restored.totalListeningMillis());
        assertEquals(0, restored.songsPlayed());
    }

    @Test
    void quotedKeysAndValuesSurvive() {
        PlayerStatsData data = new PlayerStatsData();
        data.recordSongStart("bad apple: part 2", "Zun", 1000);
        data.stop(2000);
        PlayerStats restored = StatsYaml.deserialize(StatsYaml.serialize(data)).snapshot();
        assertEquals("bad apple: part 2", restored.mostPlayedSong());
        assertEquals(1000L, restored.firstSeen().get("bad apple: part 2"));
        assertEquals(List.of("bad apple: part 2"), restored.recentlyPlayed());
    }
}
