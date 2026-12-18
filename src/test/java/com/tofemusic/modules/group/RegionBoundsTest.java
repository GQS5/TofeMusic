package com.tofemusic.modules.group;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionBoundsTest {

    @Test
    void betweenNormalizesAnyCornerOrder() {
        RegionBounds expected = new RegionBounds(1, 2, 3, 10, 20, 30);
        assertEquals(expected, RegionBounds.between(10, 20, 30, 1, 2, 3));
        assertEquals(expected, RegionBounds.between(1, 20, 3, 10, 2, 30));
        assertEquals(expected, RegionBounds.between(10, 2, 3, 1, 20, 30));
    }

    @Test
    void invertedBoundsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(5, 0, 0, 4, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(0, 5, 0, 1, 4, 1));
        assertThrows(IllegalArgumentException.class, () -> new RegionBounds(0, 0, 5, 1, 1, 4));
    }

    @Test
    void volumeAndContainsAreInclusive() {
        RegionBounds bounds = RegionBounds.between(0, 0, 0, 1, 1, 1);
        assertEquals(8, bounds.volume());
        assertTrue(bounds.contains(0, 0, 0));
        assertTrue(bounds.contains(1, 1, 1));
        assertFalse(bounds.contains(2, 0, 0));
        assertFalse(bounds.contains(0, -1, 0));
    }

    @Test
    void adjacentCuboidsDoNotOverlap() {
        RegionBounds first = RegionBounds.between(0, 0, 0, 9, 9, 9);
        RegionBounds touching = RegionBounds.between(10, 0, 0, 19, 9, 9);
        RegionBounds touchingDiagonal = RegionBounds.between(10, 10, 10, 19, 19, 19);

        assertFalse(first.overlaps(touching), "boxes that only touch on a face are separate");
        assertFalse(first.overlaps(touchingDiagonal), "diagonal neighbours are separate");
    }

    @Test
    void sharedBoundaryBlockOverlaps() {
        RegionBounds first = RegionBounds.between(0, 0, 0, 9, 9, 9);
        RegionBounds sharesX = RegionBounds.between(9, 0, 0, 19, 9, 9);
        RegionBounds sharesCorner = RegionBounds.between(9, 9, 9, 12, 12, 12);

        assertTrue(first.overlaps(sharesX), "a shared boundary block is an overlap");
        assertTrue(first.overlaps(sharesCorner), "a shared corner block is an overlap");
    }

    @Test
    void containingBoxOverlaps() {
        assertTrue(RegionBounds.between(0, 0, 0, 10, 10, 10)
                .overlaps(RegionBounds.between(2, 2, 2, 3, 3, 3)));
    }

    @Test
    void regionsInDifferentWorldsCannotOverlap() {
        UUID worldA = UUID.randomUUID();
        UUID worldB = UUID.randomUUID();
        GroupRegion a = new GroupRegion("a", worldA, RegionBounds.between(0, 0, 0, 9, 9, 9),
                GroupPlaybackMode.SYNC, null, null, 0);
        GroupRegion b = new GroupRegion("b", worldB, RegionBounds.between(0, 0, 0, 9, 9, 9),
                GroupPlaybackMode.SYNC, null, null, 0);
        assertFalse(a.overlaps(b));
    }

    @Test
    void regionNamesAreNormalizedAndValidated() {
        assertEquals("arena", GroupRegion.normalizeName("  ArEnA "));
        assertTrue(GroupRegion.isValidName("spawn-1"));
        assertFalse(GroupRegion.isValidName("with space"));
        assertFalse(GroupRegion.isValidName("a".repeat(33)));
        assertFalse(GroupRegion.isValidName(null));
        assertThrows(IllegalArgumentException.class, () -> GroupRegion.normalizeName("bad.name"));
    }
}
