package com.tofemusic.settings;

import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Codec tests for {@link SettingsYaml}: deterministic round trips and
 * rejection of malformed content.
 */
class SettingsYamlTest {

    @Test
    void roundTripPreservesEveryField() {
        PlayerSettings settings = new PlayerSettings(80, 1.25, RepeatMode.ALL, true, false,
                OverlayStyle.BOSSBAR, true, false, 36);
        PlayerSettings restored = SettingsYaml.deserialize(SettingsYaml.serialize(settings));
        assertEquals(settings, restored);
    }

    @Test
    void outputIsDeterministicAndOrdered() {
        PlayerSettings settings = new PlayerSettings(50, 0.75, RepeatMode.ONE, true, true,
                OverlayStyle.ACTIONBAR, false, true, 18);
        assertEquals(SettingsYaml.serialize(settings), SettingsYaml.serialize(settings));
        String first = SettingsYaml.serialize(settings);
        int volume = first.indexOf("volume");
        int speed = first.indexOf("speed");
        int pageSize = first.indexOf("page-size");
        assertTrue(volume >= 0 && speed > volume && pageSize > speed, "keys serialize in schema order");
    }

    @Test
    void commentOnlyContentResolvesToDefaults() {
        PlayerSettings restored = SettingsYaml.deserialize("# nothing configured yet\n");
        assertEquals(PlayerSettings.defaults(), restored);
    }

    @Test
    void blankContentIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("   \n\n"));
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize(null));
    }

    @Test
    void unknownTopLevelKeyIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("bogus: 1\n"));
    }

    @Test
    void malformedNumberIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("volume: nope\n"));
    }

    @Test
    void malformedBooleanIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("shuffle: maybe\n"));
    }

    @Test
    void invalidRepeatValueIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("repeat: sometimes\n"));
    }

    @Test
    void invalidOverlayStyleIsRejected() {
        assertThrows(SettingsFormatException.class, () -> SettingsYaml.deserialize("overlay-style: chat\n"));
    }

    @Test
    void outOfRangeVolumeIsClampedAndStepped() {
        PlayerSettings high = SettingsYaml.deserialize("volume: 150\n");
        assertEquals(100, high.volume());
        PlayerSettings low = SettingsYaml.deserialize("volume: -20\n");
        assertEquals(0, low.volume());
        PlayerSettings stepped = SettingsYaml.deserialize("volume: 45\n");
        assertEquals(50, stepped.volume(), "volume rounds to the nearest 10% step");
    }

    @Test
    void unknownSpeedSnapsToNearestAllowedValue() {
        PlayerSettings settings = SettingsYaml.deserialize("speed: 0.9\n");
        assertEquals(1.0, settings.playbackSpeed());
    }

    @Test
    void outOfRangePageSizeSnapsToConfiguredValue() {
        PlayerSettings settings = SettingsYaml.deserialize("page-size: -5\n");
        assertEquals(12, settings.pageSize());
    }

    @Test
    void quotedValuesSurvive() {
        PlayerSettings restored = SettingsYaml.deserialize(
                "volume: \"80\"\nspeed: \"1.5\"\nrepeat: \"all\"\nshuffle: \"true\"\n");
        assertEquals(80, restored.volume());
        assertEquals(1.5, restored.playbackSpeed());
        assertEquals(RepeatMode.ALL, restored.repeatMode());
        assertTrue(restored.shuffle());
    }

    @Test
    void commentsAreStripped() {
        PlayerSettings restored = SettingsYaml.deserialize(
                "# player settings\nvolume: 60 # loud\npage-size: 12\n");
        assertEquals(60, restored.volume());
        assertEquals(12, restored.pageSize());
    }
}
