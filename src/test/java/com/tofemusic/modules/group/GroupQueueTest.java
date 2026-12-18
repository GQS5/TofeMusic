package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupQueueTest {

    private final GroupQueue queue = new GroupQueue(List.of("a", "b", "c"));

    @Test
    void startsAtTheFirstSong() {
        assertEquals("a", queue.current());
        assertEquals(3, queue.size());
        assertTrue(!queue.isEmpty());
    }

    @Test
    void playsSequentiallyAndEndsWithoutRepeat() {
        assertEquals("a", queue.current());
        assertEquals("b", queue.onFinished(RepeatMode.NONE));
        assertEquals("c", queue.onFinished(RepeatMode.NONE));
        assertNull(queue.onFinished(RepeatMode.NONE), "the playlist ends after the last song");
    }

    @Test
    void repeatOneKeepsTheSameSong() {
        assertEquals("a", queue.onFinished(RepeatMode.ONE));
        assertEquals("a", queue.onFinished(RepeatMode.ONE));
    }

    @Test
    void repeatAllWraps() {
        queue.onFinished(RepeatMode.ALL);
        queue.onFinished(RepeatMode.ALL);
        assertEquals("a", queue.onFinished(RepeatMode.ALL), "wraps back to the first song");
    }

    @Test
    void manualNextWrapsOnlyWithRepeatAll() {
        GroupQueue noRepeat = new GroupQueue(List.of("a", "b"));
        assertEquals("b", noRepeat.next(RepeatMode.NONE));
        assertNull(noRepeat.next(RepeatMode.NONE));

        GroupQueue repeatAll = new GroupQueue(List.of("a", "b"));
        assertEquals("b", repeatAll.next(RepeatMode.ALL));
        assertEquals("a", repeatAll.next(RepeatMode.ALL), "wraps with repeat all");
    }

    @Test
    void manualPreviousRestartsTheFirstSong() {
        assertEquals("a", queue.previous(RepeatMode.NONE), "at the first song it restarts it");
        assertEquals("c", queue.previous(RepeatMode.ALL), "repeat all wraps backwards");
    }

    @Test
    void emptyPlaylistNeverPlays() {
        GroupQueue empty = new GroupQueue(List.of());
        assertTrue(empty.isEmpty());
        assertNull(empty.current());
        assertNull(empty.onFinished(RepeatMode.ALL));
        assertNull(empty.next(RepeatMode.ALL));
        assertNull(empty.previous(RepeatMode.ALL));
    }
}
