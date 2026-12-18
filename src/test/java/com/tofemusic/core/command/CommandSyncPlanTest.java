package com.tofemusic.core.command;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandSyncPlanTest {

    @Test
    void computesAddedRemovedAndKept() {
        CommandSyncPlan plan = CommandSyncPlan.between(List.of("a", "b"), List.of("b", "c", "d"));
        assertEquals(List.of("c", "d"), plan.added());
        assertEquals(List.of("a"), plan.removed());
        assertEquals(List.of("b"), plan.kept());
        assertTrue(plan.hasChanges());
    }

    @Test
    void identicalSetsNeedNoWork() {
        CommandSyncPlan plan = CommandSyncPlan.between(List.of("a", "b"), List.of("b", "a"));
        assertFalse(plan.hasChanges());
        assertEquals(List.of(), plan.added());
        assertEquals(List.of(), plan.removed());
    }

    @Test
    void nullInputsAreTreatedAsEmpty() {
        CommandSyncPlan plan = CommandSyncPlan.between(null, null);
        assertFalse(plan.hasChanges());
        assertEquals(List.of(), plan.added());
        assertEquals(List.of(), plan.removed());
    }

    @Test
    void resultsAreSortedAndImmutable() {
        CommandSyncPlan plan = CommandSyncPlan.between(List.of(), List.of("z", "a", "m"));
        assertEquals(List.of("a", "m", "z"), plan.added());
        assertThrows(UnsupportedOperationException.class, () -> plan.added().add("x"));
    }
}
