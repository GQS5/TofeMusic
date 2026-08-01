package com.tofemusic.engine.sound;

import com.tofemusic.model.Note;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

public final class BukkitNotePlayer implements NotePlayer {

    private final PlatformScheduler platform;

    public BukkitNotePlayer(PlatformScheduler platform) {
        this.platform = platform;
    }

    @Override
    public void playBatch(UUID playerId, List<Note> notes) {
        if (notes == null || notes.isEmpty()) {
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        platform.runOnEntity(player, () -> {
            for (Note note : notes) {
                SoundMapper.MappedSound mapped = SoundMapper.map(note);
                player.playSound(player.getLocation(), mapped.sound(), mapped.volume(), mapped.pitch());
            }
        });
    }
}
