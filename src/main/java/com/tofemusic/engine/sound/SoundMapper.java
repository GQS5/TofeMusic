package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;
import org.bukkit.Sound;

import java.util.Map;

public final class SoundMapper {

    private static final int CENTER_KEY = 45;

    static final Map<Integer, Sound> INSTRUMENTS = Map.ofEntries(
            Map.entry(0, Sound.BLOCK_NOTE_BLOCK_HARP),
            Map.entry(1, Sound.BLOCK_NOTE_BLOCK_BASS),
            Map.entry(2, Sound.BLOCK_NOTE_BLOCK_BASEDRUM),
            Map.entry(3, Sound.BLOCK_NOTE_BLOCK_SNARE),
            Map.entry(4, Sound.BLOCK_NOTE_BLOCK_HAT),
            Map.entry(5, Sound.BLOCK_NOTE_BLOCK_GUITAR),
            Map.entry(6, Sound.BLOCK_NOTE_BLOCK_FLUTE),
            Map.entry(7, Sound.BLOCK_NOTE_BLOCK_BELL),
            Map.entry(8, Sound.BLOCK_NOTE_BLOCK_CHIME),
            Map.entry(9, Sound.BLOCK_NOTE_BLOCK_XYLOPHONE),
            Map.entry(10, Sound.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE),
            Map.entry(11, Sound.BLOCK_NOTE_BLOCK_COW_BELL),
            Map.entry(12, Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO),
            Map.entry(13, Sound.BLOCK_NOTE_BLOCK_BIT),
            Map.entry(14, Sound.BLOCK_NOTE_BLOCK_BANJO),
            Map.entry(15, Sound.BLOCK_NOTE_BLOCK_PLING));

    static final Sound FALLBACK = Sound.BLOCK_NOTE_BLOCK_HARP;

    private SoundMapper() {
    }

    public record MappedSound(Sound sound, float pitch, float volume) {
    }

    public static MappedSound map(Note note) {
        return map(null, note);
    }

    public static MappedSound map(MappedSoundCache cache, Note note) {
        if (cache != null) {
            return new MappedSound(
                    cache.soundFor(note.instrumentId()),
                    cache.pitchFor(note.instrumentId(), note.key(), note.pitchCents()),
                    cache.volumeFor(note));
        }
        Sound sound = INSTRUMENTS.getOrDefault(note.instrumentId(), FALLBACK);
        double pitch = Math.pow(2.0, (note.key() - CENTER_KEY) / 12.0);
        if (note.pitchCents() != 0) {
            pitch *= Math.pow(2.0, note.pitchCents() / 1200.0);
        }
        pitch = Math.max(0.5, Math.min(2.0, pitch));
        float volume = Math.max(0.001f, 3.0f * note.volume());
        return new MappedSound(sound, (float) pitch, volume);
    }
}
