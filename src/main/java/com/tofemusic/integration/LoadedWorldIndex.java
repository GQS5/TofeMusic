package com.tofemusic.integration;

import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A concurrent set of loaded world ids, kept by load and unload events, so the
 * public API can validate a world UUID from any thread without iterating the
 * server's world map.
 */
public final class LoadedWorldIndex implements WorldPresence, Listener {

    private final Set<UUID> loaded = ConcurrentHashMap.newKeySet();

    public void seed(Collection<? extends World> worlds) {
        for (World world : worlds) {
            loaded.add(world.getUID());
        }
    }

    @Override
    public boolean exists(UUID worldId) {
        return worldId != null && loaded.contains(worldId);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(WorldLoadEvent event) {
        loaded.add(event.getWorld().getUID());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onUnload(WorldUnloadEvent event) {
        loaded.remove(event.getWorld().getUID());
    }

    public void clear() {
        loaded.clear();
    }
}
