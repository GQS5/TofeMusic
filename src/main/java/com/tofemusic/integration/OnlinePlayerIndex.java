package com.tofemusic.integration;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A concurrent set of online player ids, kept by join and quit events. The
 * public API reads it from any thread instead of calling into Bukkit, which
 * keeps the online check thread-safe on Folia.
 */
public final class OnlinePlayerIndex implements PlayerPresence, Listener {

    private final Set<UUID> online = ConcurrentHashMap.newKeySet();

    /** Seeds the index with players already online (plugin enabled late or reloaded). */
    public void seed(Collection<? extends Player> players) {
        for (Player player : players) {
            online.add(player.getUniqueId());
        }
    }

    @Override
    public boolean isOnline(UUID playerId) {
        return playerId != null && online.contains(playerId);
    }

    /** Lowest priority: the player counts as online before other plugins react to the join. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        online.add(event.getPlayer().getUniqueId());
    }

    /** Monitor priority: the player stays online for every other quit handler. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        online.remove(event.getPlayer().getUniqueId());
    }

    public void clear() {
        online.clear();
    }
}
