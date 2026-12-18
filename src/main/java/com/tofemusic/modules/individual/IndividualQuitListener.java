package com.tofemusic.modules.individual;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Stops a player's Individual session when they leave the server.
 *
 * <p>Player death is deliberately not handled: dying must not stop the music.
 * There is no respawn logic either, because the session never belonged to a
 * region or an entity lifecycle - only the player id does.</p>
 */
final class IndividualQuitListener implements Listener {

    private final IndividualPlaybackService service;

    IndividualQuitListener(IndividualPlaybackService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        service.stop(event.getPlayer().getUniqueId());
    }
}
