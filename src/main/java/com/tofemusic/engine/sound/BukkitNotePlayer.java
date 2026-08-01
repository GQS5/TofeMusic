package com.tofemusic.engine.sound;

import com.tofemusic.engine.debug.PlaybackProfiler;
import com.tofemusic.model.Note;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.playback.FadeManager;
import com.tofemusic.settings.SettingsAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public final class BukkitNotePlayer implements NotePlayer {

    private final PlatformScheduler platform;
    private final PlaybackProfiler profiler;
    private final MappedSoundCache soundCache;
    private final SettingsAPI settingsApi;
    private final FadeManager fadeManager;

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
        this.platform = platform;
        this.profiler = profiler == null ? PlaybackProfiler.noop() : profiler;
        this.soundCache = new MappedSoundCache();
        this.settingsApi = settingsApi;
        this.fadeManager = fadeManager;
    }

    BukkitNotePlayer(PlatformScheduler platform, PlaybackProfiler profiler, MappedSoundCache soundCache,
                     SettingsAPI settingsApi, FadeManager fadeManager) {
        this.platform = platform;
        this.profiler = profiler == null ? PlaybackProfiler.noop() : profiler;
        this.soundCache = soundCache;
        this.settingsApi = settingsApi;
        this.fadeManager = fadeManager;
    }

    @Override
    public void playBatch(UUID playerId, List<Note> notes) {
        if (notes == null || notes.isEmpty()) {
            return;
        }
        profiler.beginPlayBatch();
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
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
        final long batchTimestamp = System.nanoTime();
        final org.bukkit.Location loc = player.getLocation();
        final MappedSoundCache cache = this.soundCache;
        final float multiplier = effectiveMultiplier;
        platform.runOnEntity(player, () -> {
            long delayNs = System.nanoTime() - batchTimestamp;
            profiler.recordDispatchDelay(delayNs);
            for (Note note : notes) {
                SoundMapper.MappedSound mapped = SoundMapper.map(cache, note);
                player.playSound(loc, mapped.sound(), mapped.volume() * multiplier, mapped.pitch());
            }
        });
        profiler.endPlayBatch();
    }
}
