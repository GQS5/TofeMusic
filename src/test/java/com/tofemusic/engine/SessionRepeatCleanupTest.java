package com.tofemusic.engine;

import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SessionRepeatCleanupTest {

    @Test
    void setRepeatModeStoresValue() {
        SessionRepeat repeat = new SessionRepeat();
        UUID player = UUID.randomUUID();
        assertEquals(RepeatMode.NONE, repeat.get(player));
        assertEquals(RepeatMode.ONE, repeat.set(player, RepeatMode.ONE));
        assertEquals(RepeatMode.ONE, repeat.get(player));
    }

    @Test
    void setNoneRemovesEntry() {
        SessionRepeat repeat = new SessionRepeat();
        UUID player = UUID.randomUUID();
        repeat.set(player, RepeatMode.ALL);
        assertEquals(1, repeat.size());
        repeat.set(player, RepeatMode.NONE);
        assertEquals(0, repeat.size());
        assertEquals(RepeatMode.NONE, repeat.get(player));
    }

    @Test
    void clearRemovesEntry() {
        SessionRepeat repeat = new SessionRepeat();
        UUID player = UUID.randomUUID();
        repeat.set(player, RepeatMode.ALL);
        assertEquals(1, repeat.size());
        repeat.clear(player);
        assertEquals(0, repeat.size());
        assertEquals(RepeatMode.NONE, repeat.get(player));
    }

    @Test
    void clearOnNonexistentPlayerIsNoop() {
        SessionRepeat repeat = new SessionRepeat();
        repeat.clear(UUID.randomUUID());
        assertEquals(0, repeat.size());
    }

    @Test
    void clearNullPlayerIdIsNoop() {
        SessionRepeat repeat = new SessionRepeat();
        repeat.clear(null);
        assertEquals(0, repeat.size());
    }

    @Test
    void cycleAdvancesCorrectly() {
        SessionRepeat repeat = new SessionRepeat();
        UUID player = UUID.randomUUID();
        assertEquals(RepeatMode.ONE, repeat.cycle(player));
        assertEquals(RepeatMode.ALL, repeat.cycle(player));
        assertEquals(RepeatMode.NONE, repeat.cycle(player));
    }

    @Test
    void multiplePlayersAreIndependent() {
        SessionRepeat repeat = new SessionRepeat();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        repeat.set(a, RepeatMode.ALL);
        repeat.set(b, RepeatMode.ONE);
        assertEquals(RepeatMode.ALL, repeat.get(a));
        assertEquals(RepeatMode.ONE, repeat.get(b));
        assertEquals(2, repeat.size());
        repeat.cycle(a);
        assertEquals(RepeatMode.NONE, repeat.get(a));
        assertEquals(RepeatMode.ONE, repeat.get(b));
        assertEquals(1, repeat.size());
    }
}
