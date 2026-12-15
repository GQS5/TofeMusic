package com.tofemusic.disco;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.SettingsAPI;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Plays a server playlist for every player standing inside a disco region.
 *
 * <p>Each player gets their own playback session, so the disco music is
 * isolated: leaving the region, disabling disco in the settings menu, or
 * starting another song only affects that player. A manual song start
 * suppresses the disco until the player leaves the region.</p>
 */
public final class DiscoManager implements Listener, PlaylistListener {

    private final Map<String, DiscoRegion> regions = new ConcurrentHashMap<>();
    private volatile List<DiscoRegion> ordered = List.of();
    private final Map<UUID, String> inside = new ConcurrentHashMap<>();
    private final Map<UUID, String> playing = new ConcurrentHashMap<>();
    private final Set<UUID> suppressed = ConcurrentHashMap.newKeySet();

    private final PlaylistAPI playlists;
    private final SettingsAPI settings;
    private final PlatformScheduler platform;
    private final Logger logger;

    public DiscoManager(PlaylistAPI playlists, SettingsAPI settings, PlatformScheduler platform, Logger logger) {
        this.playlists = playlists;
        this.settings = settings;
        this.platform = platform;
        this.logger = logger;
    }

    // ------------------------------------------------------------------
    // Region registry
    // ------------------------------------------------------------------

    public void setRegions(Collection<DiscoRegion> loaded) {
        regions.clear();
        if (loaded != null) {
            for (DiscoRegion region : loaded) {
                regions.put(region.name().toLowerCase(java.util.Locale.ROOT), region);
            }
        }
        rebuildOrdered();
    }

    public List<DiscoRegion> regions() {
        return ordered;
    }

    public Optional<DiscoRegion> region(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(regions.get(name.toLowerCase(java.util.Locale.ROOT)));
    }

    public void putRegion(DiscoRegion region) {
        regions.put(region.name().toLowerCase(java.util.Locale.ROOT), region);
        rebuildOrdered();
    }

    public void removeRegion(String name) {
        if (name != null) {
            regions.remove(name.toLowerCase(java.util.Locale.ROOT));
            rebuildOrdered();
        }
    }

    private void rebuildOrdered() {
        List<DiscoRegion> copy = new ArrayList<>(regions.values());
        copy.sort(Comparator.comparing(DiscoRegion::name, String.CASE_INSENSITIVE_ORDER));
        ordered = List.copyOf(copy);
    }

    // ------------------------------------------------------------------
    // Movement / lifecycle
    // ------------------------------------------------------------------

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()
                && from.getWorld() == to.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        DiscoRegion region = regionAt(to);
        UUID id = player.getUniqueId();
        String previous = inside.get(id);
        if (region == null) {
            if (previous != null) {
                leave(player);
            }
            return;
        }
        if (!region.name().equalsIgnoreCase(previous)) {
            if (previous != null) {
                leave(player);
            }
            inside.put(id, region.name());
        }
        sync(player, region);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        inside.remove(id);
        playing.remove(id);
        suppressed.remove(id);
    }

    private DiscoRegion regionAt(Location location) {
        for (DiscoRegion region : ordered) {
            if (region.enabled() && region.contains(location)) {
                return region;
            }
        }
        return null;
    }

    private void sync(Player player, DiscoRegion region) {
        UUID id = player.getUniqueId();
        boolean allowed = settings.getSettings(id).discoEnabled() && !suppressed.contains(id);
        if (!allowed) {
            if (playing.remove(id) != null) {
                playlists.stop(id);
            }
            return;
        }
        String current = playing.get(id);
        if (current != null) {
            if (current.equalsIgnoreCase(region.playlistName())) {
                return;
            }
            playing.remove(id);
            playlists.stop(id);
        }
        playing.put(id, region.playlistName());
        playlists.start(id, region.playlistName()).whenComplete((result, error) -> {
            boolean failed = error != null
                    || result instanceof PlaylistResult.NotFound
                    || result instanceof PlaylistResult.EmptyPlaylist
                    || result instanceof PlaylistResult.NoActive;
            if (failed) {
                playing.remove(id, region.playlistName());
                suppressed.add(id);
                if (error != null) {
                    logger.log(Level.WARNING, "TofeMusic: disco playback failed for " + id, error);
                } else {
                    logger.warning("TofeMusic: disco playlist '" + region.playlistName()
                            + "' could not be played for " + id + " (" + result + ")");
                }
            }
        });
    }

    private void leave(Player player) {
        UUID id = player.getUniqueId();
        inside.remove(id);
        suppressed.remove(id);
        if (playing.remove(id) != null) {
            playlists.stop(id);
        }
    }

    /** Re-evaluates every online player after a region or setting change. */
    public void refreshAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            platform.runOnEntity(player, () -> refresh(player));
        }
    }

    private void refresh(Player player) {
        if (!player.isOnline()) {
            return;
        }
        DiscoRegion region = regionAt(player.getLocation());
        UUID id = player.getUniqueId();
        if (region == null) {
            if (inside.remove(id) != null) {
                leave(player);
            }
            return;
        }
        inside.put(id, region.name());
        sync(player, region);
    }

    @Override
    public void onStopped(PlaylistSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        UUID id = snapshot.getPlayerId();
        String regionName = inside.get(id);
        if (regionName == null) {
            return;
        }
        DiscoRegion region = regions.get(regionName.toLowerCase(java.util.Locale.ROOT));
        if (region == null || !snapshot.getPlaylistName().equalsIgnoreCase(region.playlistName())) {
            return;
        }
        // The disco playlist stopped while the player is still inside and it
        // was not our own stop: the player took over. Stay quiet until leave.
        if (playing.remove(id) != null) {
            suppressed.add(id);
        }
    }
}
