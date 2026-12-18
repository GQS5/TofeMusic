package com.tofemusic.api.v1.group;

/**
 * An inclusive block cuboid. Construction rejects an inverted box; use
 * {@link #between} to build one from two arbitrary corners. Immutable.
 *
 * @since 1.0
 */
public record RegionBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public RegionBounds {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("Inverted region bounds: (" + minX + "," + minY + ","
                    + minZ + ") -> (" + maxX + "," + maxY + "," + maxZ + ")");
        }
    }

    /** Normalizes two corners into a valid box. */
    public static RegionBounds between(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new RegionBounds(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    /** Number of blocks in the box. */
    public long volume() {
        return (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    /** True when the two boxes share at least one block. */
    public boolean overlaps(RegionBounds other) {
        return other != null
                && minX <= other.maxX && maxX >= other.minX
                && minY <= other.maxY && maxY >= other.minY
                && minZ <= other.maxZ && maxZ >= other.minZ;
    }
}
