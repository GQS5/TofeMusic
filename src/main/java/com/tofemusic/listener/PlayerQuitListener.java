package com.tofemusic.listener;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.model.RepeatMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerQuitListener implements Listener {

    private final MusicAPI api;

    public PlayerQuitListener(MusicAPI api) {
        this.api = api;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        api.stop(event.getPlayer().getUniqueId());
        api.setRepeat(event.getPlayer().getUniqueId(), RepeatMode.NONE);
    }
}
