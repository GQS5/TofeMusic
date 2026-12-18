package com.tofemusic.core.module;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleIdTest {

    @Test
    void bareNamesAreCoreModules() {
        ModuleId id = ModuleId.parse("Individual");
        assertEquals("tofemusic", id.namespace());
        assertEquals("individual", id.name());
        assertEquals("tofemusic:individual", id.key());
        assertTrue(id.isCore());
    }

    @Test
    void namespacedIdsKeepTheirNamespace() {
        ModuleId id = ModuleId.parse("Vendor:Extra");
        assertEquals("vendor:extra", id.key());
        assertFalse(id.isCore());
    }

    @Test
    void invalidCharactersAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ModuleId.parse("bad name"));
        assertThrows(IllegalArgumentException.class, () -> ModuleId.parse("a:b:c"));
        assertThrows(IllegalArgumentException.class, () -> ModuleId.parse(""));
        assertThrows(IllegalArgumentException.class, () -> new ModuleId("bad namespace", "ok"));
    }

    @Test
    void idsAreOrderedByTheirKey() {
        assertTrue(ModuleId.parse("a:z").compareTo(ModuleId.parse("b:a")) < 0);
        assertEquals(0, ModuleId.parse("x:y").compareTo(ModuleId.parse("x:y")));
    }
}
