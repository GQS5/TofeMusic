package com.tofemusic.disco;

import org.bukkit.Location;

/**
 * A cuboid "disco" region: while a player stands inside it, the assigned
 * server playlist is played for that player (looping). Coordinates are block
 * coordinates and inclusive.
 */
public record DiscoRegion(
        String name,
        String world,
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        String playlistName,
        boolean enabled) {

    public DiscoRegion {
        name = name == null ? "" : name.trim();
        world = world == null ? "" : world.trim();
        playlistName = playlistName == null ? "" : playlistName.trim();
        int x1 = Math.min(minX, maxX);
        int y1 = Math.min(minY, maxY);
        int z1 = Math.min(minZ, maxZ);
        int x2 = Math.max(minX, maxX);
        int y2 = Math.max(minY, maxY);
        int z2 = Math.max(minZ, maxZ);
        minX = x1;
        minY = y1;
        minZ = z1;
        maxX = x2;
        maxY = y2;
        maxZ = z2;
    }

    public boolean contains(Location location) {
        if (location == null || location.getWorld() == null) {
            return false;
        }
        if (!location.getWorld().getName().equalsIgnoreCase(world)) {
            return false;
        }
        return location.getX() >= minX && location.getX() <= maxX + 1.0
                && location.getY() >= minY && location.getY() <= maxY + 1.0
                && location.getZ() >= minZ && location.getZ() <= maxZ + 1.0;
    }

    public DiscoRegion withEnabled(boolean value) {
        return new DiscoRegion(name, world, minX, minY, minZ, maxX, maxY, maxZ, playlistName, value);
    }

    public DiscoRegion withPlaylist(String playlist) {
        return new DiscoRegion(name, world, minX, minY, minZ, maxX, maxY, maxZ, playlist, enabled);
    }
}
