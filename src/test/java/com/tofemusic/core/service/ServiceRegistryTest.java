package com.tofemusic.core.service;

import com.tofemusic.core.module.ModuleId;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceRegistryTest {

    interface Marker {
        String value();
    }

    interface Other {
    }

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ModuleId owner = ModuleId.core("alpha");

    @Test
    void servicesResolveByType() {
        registry.register(owner, Marker.class, () -> "hello");

        assertEquals("hello", registry.find(Marker.class).orElseThrow().value());
        assertEquals("hello", registry.require(Marker.class).value());
        assertEquals(owner, registry.ownerOf(Marker.class).orElseThrow());
        assertEquals(Set.of(Marker.class), registry.typesOf(owner));
    }

    @Test
    void duplicateTypeIsRejected() {
        registry.register(owner, Marker.class, () -> "first");
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.register(ModuleId.core("beta"), Marker.class, () -> "second"));
        assertTrue(error.getMessage().contains("already provided"), error.getMessage());
        assertEquals("first", registry.require(Marker.class).value());
    }

    @Test
    void serviceMustImplementItsType() {
        assertThrows(IllegalArgumentException.class,
                () -> registry.register(owner, Marker.class, (Marker) null));
    }

    @Test
    void removeAllOnlyTouchesThatOwner() {
        ModuleId other = ModuleId.core("beta");
        registry.register(owner, Marker.class, () -> "mine");
        registry.register(other, Other.class, new Other() {
        });

        registry.removeAll(owner);

        assertTrue(registry.find(Marker.class).isEmpty());
        assertTrue(registry.find(Other.class).isPresent());
        assertEquals(1, registry.size());
    }

    @Test
    void missingServiceFailsWithAClearMessage() {
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> registry.require(Marker.class));
        assertTrue(error.getMessage().contains("Marker"), error.getMessage());
    }
}
