package com.tofemusic.modules.group;

/**
 * A normalized, inclusive cuboid in block coordinates. Construction rejects an
 * inverted box, so every instance satisfies {@code min <= max} on each axis;
 * {@link #between} normalizes arbitrary corners for the selection tool.
 */
public record RegionBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public RegionBounds {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("Inverted region bounds: (" + minX + "," + minY + ","
                    + minZ + ") -> (" + maxX + "," + maxY + "," + maxZ + ")");
        }
    }

    /** Normalizes two corners so the minimum is always first on every axis. */
    public static RegionBounds between(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new RegionBounds(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    /** Number of blocks in the box (inclusive on every axis). */
    public long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    /**
     * True when the two boxes share at least one block. Boxes that merely touch
     * (one's max is the other's min minus one) do not overlap, but boxes that
     * share a boundary block do.
     */
    public boolean overlaps(RegionBounds other) {
        return other != null
                && minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }

    /** Number of 16x16 chunks the box covers horizontally (for the region index). */
    public long horizontalChunks() {
        long chunksX = (maxX >> 4) - (minX >> 4) + 1;
        long chunksZ = (maxZ >> 4) - (minZ >> 4) + 1;
        return chunksX * chunksZ;
    }

    public String describe() {
        return minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ
                + " (" + volume() + " blocks)";
    }
}
