package com.tofemusic.modules.group;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupRegionSelectionTest {

    private final UUID admin = UUID.randomUUID();
    private final UUID world = UUID.randomUUID();
    private final GroupRegionSelection selection = new GroupRegionSelection(1000);

    @Test
    void emptySelectionIsIncomplete() {
        assertInstanceOf(GroupRegionSelection.Incomplete.class, selection.evaluate(admin));
        assertFalse(selection.hasPos1(admin));
    }

    @Test
    void oneCornerIsIncompleteAndNamesTheMissingOne() {
        selection.setPos1(admin, world, 0, 0, 0);
        GroupRegionSelection.Incomplete incomplete = assertInstanceOf(
                GroupRegionSelection.Incomplete.class, selection.evaluate(admin));
        assertEquals("position 2", incomplete.missing());
    }

    @Test
    void bothCornersNormalizeIntoABounds() {
        selection.setPos1(admin, world, 10, 5, 10);
        selection.setPos2(admin, world, 0, 0, 0);

        GroupRegionSelection.Ready ready = assertInstanceOf(GroupRegionSelection.Ready.class,
                selection.evaluate(admin));

        assertEquals(world, ready.worldId());
        assertEquals(RegionBounds.between(0, 0, 0, 10, 5, 10), ready.bounds());
        assertEquals(11 * 6 * 11, ready.bounds().volume());
    }

    @Test
    void cornersInDifferentWorldsAreInvalid() {
        selection.setPos1(admin, world, 0, 0, 0);
        selection.setPos2(admin, UUID.randomUUID(), 1, 1, 1);

        assertInstanceOf(GroupRegionSelection.Invalid.class, selection.evaluate(admin));
        assertTrue(selection.hasPos1(admin) && selection.hasPos2(admin),
                "both corners are kept so the admin sees the actual problem");
    }

    @Test
    void tooLargeSelectionIsInvalid() {
        GroupRegionSelection small = new GroupRegionSelection(10);
        small.setPos1(admin, world, 0, 0, 0);
        small.setPos2(admin, world, 0, 0, 100);

        GroupRegionSelection.Invalid invalid = assertInstanceOf(
                GroupRegionSelection.Invalid.class, small.evaluate(admin));
        assertTrue(invalid.reason().contains("too large"), invalid.reason());
    }

    @Test
    void clearForgetsBothCorners() {
        selection.setPos1(admin, world, 0, 0, 0);
        selection.setPos2(admin, world, 1, 1, 1);
        selection.clear(admin);
        assertFalse(selection.hasPos1(admin));
        assertFalse(selection.hasPos2(admin));
    }

    @Test
    void describeReportsTheCurrentState() {
        selection.setPos1(admin, world, 0, 0, 0);
        assertTrue(selection.describe(admin).contains("pos1=0,0,0"));
        assertTrue(selection.describe(admin).contains("pos2=-"));
    }
}
