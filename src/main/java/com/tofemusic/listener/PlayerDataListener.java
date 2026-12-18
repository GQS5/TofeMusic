package com.tofemusic.listener;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.favorites.FavoritesService;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.SettingsService;
import com.tofemusic.stats.PlayerStatsTracker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * Keeps the evictable player data caches warm for the players that are online:
 * preload on join, unload on quit (after playback has stopped, so the final
 * stats event is not lost).
 */
public final class PlayerDataListener implements Listener {

    private final MusicAPI api;
    private final SettingsService settings;
    private final FavoritesService favorites;
    private final PlayerStatsTracker stats;

    public PlayerDataListener(MusicAPI api, SettingsService settings,
                              FavoritesService favorites, PlayerStatsTracker stats) {
        this.api = api;
        this.settings = settings;
        this.favorites = favorites;
        this.stats = stats;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        settings.preload(id);
        favorites.preload(id);
        stats.preload(id);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        api.setRepeat(id, RepeatMode.NONE);
        api.stopAsync(id).thenRun(() -> {
            api.releaseRequests(id);
            settings.unload(id);
            favorites.unload(id);
            stats.unload(id);
        });
    }
}
