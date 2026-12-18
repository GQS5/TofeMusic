package com.tofemusic.modules.group;

import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Region membership from player movement, teleports, joins and quits.
 *
 * <p>Cheap by design: a move only does work when the player changed block, and
 * the lookup goes through the region manager's chunk index instead of scanning
 * every region. Movement events run on the player's region thread (Folia), so
 * the only shared work is an in-memory index read and a session transition; no
 * storage is touched here.</p>
 *
 * <p>Transitions are idempotent: the same region never produces a duplicate
 * enter, and moving between two regions exits the first completely before the
 * second starts (one membership per player, no audio overlap).</p>
 *
 * <p>Movement and teleports are read at MONITOR priority, so another plugin can
 * still cancel them first. Joins, respawns, world changes and refreshes always
 * re-resolve the player (they skip the same-block shortcut), and every
 * evaluation carries the player's world so Default Music also follows a player
 * who is outside every region.</p>
 */
public final class RegionMovementListener implements Listener {

    private final GroupRegionManager regions;
    private final GroupSessionManager sessions;
    private final PlatformScheduler platform;
    private final Map<UUID, Block> lastBlock = new ConcurrentHashMap<>();

    private record Block(UUID world, int x, int y, int z) {
    }

    public RegionMovementListener(GroupRegionManager regions, GroupSessionManager sessions,
                                  PlatformScheduler platform) {
        this.regions = regions;
        this.sessions = sessions;
        this.platform = platform;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == to.getWorld()
                && from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }
        evaluate(event.getPlayer(), to, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo() != null) {
            evaluate(event.getPlayer(), event.getTo(), false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        platform.runOnEntity(player, () -> evaluateAt(player));
    }

    /** Portals and other world changes that do not raise a teleport event this listener sees. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        platform.runOnEntity(player, () -> evaluateAt(player));
    }

    /** A respawn moves the player without a move or teleport event. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Location target = event.getRespawnLocation();
        if (target != null) {
            evaluate(event.getPlayer(), target, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        lastBlock.remove(playerId);
        sessions.playerQuit(playerId);
    }

    /** Re-evaluates every online player (after activation or a region change). */
    public void refreshAll(java.util.Collection<? extends Player> online) {
        for (Player player : online) {
            platform.runOnEntity(player, () -> evaluateAt(player));
        }
    }

    private void evaluateAt(Player player) {
        if (!player.isOnline()) {
            return;
        }
        Location location = player.getLocation();
        if (location != null) {
            evaluate(player, location, true);
        }
    }

    /**
     * Resolves the player's region at {@code location}. {@code force} skips the
     * same-block shortcut: used when the player may not have moved but the
     * answer can differ (join, respawn, world change, region changes).
     */
    private void evaluate(Player player, Location location, boolean force) {
        if (location.getWorld() == null) {
            return;
        }
        UUID worldId = location.getWorld().getUID();
        Block block = new Block(worldId, location.getBlockX(), location.getBlockY(),
                location.getBlockZ());
        Block previous = lastBlock.put(player.getUniqueId(), block);
        if (!force && block.equals(previous)) {
            return;
        }
        GroupRegion region = regions.regionAt(worldId, block.x(), block.y(), block.z()).orElse(null);
        sessions.playerMoved(player.getUniqueId(), worldId, region);
    }
}
