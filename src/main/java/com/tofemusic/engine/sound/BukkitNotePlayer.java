package com.tofemusic.engine.sound;

import com.tofemusic.engine.debug.PlaybackProfiler;
import com.tofemusic.model.Note;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.playback.FadeManager;
import com.tofemusic.settings.SettingsAPI;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class BukkitNotePlayer implements NotePlayer {

    /** Horizontal offset (blocks) applied at full left/right panning. */
    static final double PAN_DISTANCE = 1.5;

    private final PlatformScheduler platform;
    private final PlaybackProfiler profiler;
    private final MappedSoundCache soundCache;
    private final SettingsAPI settingsApi;
    private final FadeManager fadeManager;
    private final DispatchGate gate = new DispatchGate();

    public BukkitNotePlayer(PlatformScheduler platform) {
        this(platform, PlaybackProfiler.noop());
    }

    public BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler) {
        this(platform, profiler, new MappedSoundCache());
    }

    BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler, MappedSoundCache soundCache) {
        this(platform, profiler, soundCache, null, null);
    }

    public BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler, SettingsAPI settingsApi) {
        this(platform, profiler, settingsApi, null);
    }

    public BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler, SettingsAPI settingsApi,
                            FadeManager fadeManager) {
        this(platform, profiler, new MappedSoundCache(), settingsApi, fadeManager);
    }

    BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler, MappedSoundCache soundCache,
                     SettingsAPI settingsApi, FadeManager fadeManager) {
        this.platform = platform;
        this.profiler = profiler == null ? PlaybackProfiler.noop() : profiler;
        this.soundCache = soundCache;
        this.settingsApi = settingsApi;
        this.fadeManager = fadeManager;
    }

    /** A note with its sound already resolved, ready to be placed and played. */
    private record PreparedNote(Sound sound, float volume, float pitch, float panning) {
    }

    @Override
    public void playBatch(UUID playerId, List<Note> notes) {
        if (notes == null || notes.isEmpty()) {
            return;
        }
        profiler.beginPlayBatch();
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            profiler.endPlayBatch();
            return;
        }
        final float volumeMultiplier = (settingsApi != null
                ? settingsApi.getSettings(playerId).volume() : 100) / 100.0f;
        final float fadeMultiplier = fadeManager != null ? fadeManager.getMultiplier(playerId) : 1.0f;
        final float effectiveMultiplier = volumeMultiplier * fadeMultiplier;
        if (effectiveMultiplier <= 0.0f) {
            profiler.endPlayBatch();
            return;
        }
        // Resolve the (sound, pitch, volume) tuples on the playback thread so the
        // entity thread only positions and plays them.
        List<PreparedNote> prepared = new ArrayList<>(notes.size());
        for (Note note : notes) {
            SoundMapper.MappedSound mapped = SoundMapper.map(soundCache, note);
            prepared.add(new PreparedNote(mapped.sound(), mapped.volume() * effectiveMultiplier,
                    mapped.pitch(), note.panning()));
        }
        final long batchTimestamp = System.nanoTime();
        final long generation = gate.current(playerId);
        platform.runOnEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            // The player's location may only be read on its owning thread.
            Location base = player.getLocation();
            double yaw = Math.toRadians(base.getYaw());
            // Right-hand direction for the player's yaw (Minecraft: yaw 0 = south/+Z).
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            profiler.recordDispatchDelay(System.nanoTime() - batchTimestamp);
            for (PreparedNote note : prepared) {
                Location where = note.panning() == 0.0f
                        ? base
                        : base.clone().add(rightX * note.panning() * PAN_DISTANCE, 0.0,
                                rightZ * note.panning() * PAN_DISTANCE);
                boolean played = gate.runIfCurrent(playerId, generation,
                        () -> player.playSound(where, note.sound(), note.volume(), note.pitch()));
                if (!played) {
                    return;
                }
            }
        });
        profiler.endPlayBatch();
    }

    @Override
    public void cancel(UUID playerId) {
        gate.cancel(playerId);
    }
}
