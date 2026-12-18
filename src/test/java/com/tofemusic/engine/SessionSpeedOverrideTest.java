package com.tofemusic.engine;

import com.tofemusic.model.LoopPolicy;
import com.tofemusic.model.Song;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** R-08: a session's fixed speed replaces the listener's personal speed; null keeps it. */
class SessionSpeedOverrideTest {

    private final UUID player = UUID.randomUUID();
    private final SettingsAPI twiceAsFast = (SettingsAPI) Proxy.newProxyInstance(
            SettingsAPI.class.getClassLoader(), new Class<?>[]{SettingsAPI.class},
            (target, method, args) -> switch (method.getName()) {
                case "getSettings", "getSnapshot" -> PlayerSettings.defaults().withSpeed(2.0);
                default -> throw new UnsupportedOperationException(method.getName());
            });
    private final Song song = TestSongs.syntheticSong("long", 1000, 10.0);

    @Test
    void personalSpeedAppliesWithoutAnOverride() {
        PlaybackEngine engine = new PlaybackEngine(new TestSongs.CountingNotePlayer(), twiceAsFast);
        engine.playAt(player, song, LoopPolicy.disabled(), 0.0);

        engine.advanceAll(1.0);

        assertEquals(20.0, engine.getSession(player).orElseThrow().getPositionTicks(), 1e-9);
    }

    @Test
    void aFixedSpeedIgnoresThePersonalSetting() {
        PlaybackEngine engine = new PlaybackEngine(new TestSongs.CountingNotePlayer(), twiceAsFast);
        engine.playAt(player, song, LoopPolicy.disabled(), 0.0, 1.0);

        engine.advanceAll(1.0);

        assertEquals(10.0, engine.getSession(player).orElseThrow().getPositionTicks(), 1e-9);
    }
}
