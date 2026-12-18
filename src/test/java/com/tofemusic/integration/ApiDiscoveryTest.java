package com.tofemusic.integration;

import com.tofemusic.api.v1.ApiVersion;
import com.tofemusic.api.v1.Availability;
import com.tofemusic.api.v1.MusicMode;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.core.service.ServiceRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** External discovery: version, mode and per-service availability. */
class ApiDiscoveryTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();

    @Test
    void reportsTheApiVersionAndPluginVersion() {
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);

        assertEquals(ApiVersion.CURRENT, provider.apiVersion());
        assertEquals(new ApiVersion(1, 0, 0), provider.apiVersion());
        assertEquals("0.9.0-test", provider.pluginVersion());
        assertTrue(provider.isEnabled());
    }

    @Test
    void individualModeExposesOnlyTheIndividualService() {
        ApiFakes.enableIndividual(registry);
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);

        assertEquals(Optional.of(MusicMode.INDIVIDUAL), provider.activeMode());
        assertEquals(Availability.AVAILABLE, provider.availability(ServiceType.INDIVIDUAL));
        assertEquals(Availability.INACTIVE_MODE, provider.availability(ServiceType.GROUP));
        assertEquals(Availability.INACTIVE_MODE, provider.availability(ServiceType.DEFAULT_MUSIC));
        assertTrue(provider.individual().isPresent());
        assertTrue(provider.group().isEmpty(), "never a dummy Group service in Individual mode");
        assertTrue(provider.defaultMusic().isEmpty());
        assertEquals(ServiceType.INDIVIDUAL, provider.individual().orElseThrow().type());
    }

    @Test
    void groupModeExposesGroupAndDefaultMusic() {
        ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);

        assertEquals(Optional.of(MusicMode.GROUP), provider.activeMode());
        assertEquals(Availability.INACTIVE_MODE, provider.availability(ServiceType.INDIVIDUAL));
        assertEquals(Availability.AVAILABLE, provider.availability(ServiceType.GROUP));
        assertEquals(Availability.AVAILABLE, provider.availability(ServiceType.DEFAULT_MUSIC));
        assertTrue(provider.individual().isEmpty());
        assertTrue(provider.group().isPresent());
        assertTrue(provider.defaultMusic().isPresent());
    }

    @Test
    void aModeServiceThatIsNotRegisteredIsModuleDisabledNotInactive() {
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);

        assertEquals(Availability.MODULE_DISABLED, provider.availability(ServiceType.GROUP));
        assertEquals(Availability.MODULE_DISABLED, provider.availability(ServiceType.DEFAULT_MUSIC));
        assertEquals(Availability.INACTIVE_MODE, provider.availability(ServiceType.INDIVIDUAL));
        assertTrue(provider.group().isEmpty());
    }

    @Test
    void theSameModuleActivationYieldsTheSameHandle() {
        ApiFakes.enableIndividual(registry);
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);

        assertSame(provider.individual().orElseThrow(), provider.individual().orElseThrow());
    }

    @Test
    void availabilityRejectsNull() {
        TofeMusicProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);

        assertThrows(NullPointerException.class, () -> provider.availability(null));
        assertThrows(NullPointerException.class, () -> provider.addAvailabilityListener(null));
    }

    @Test
    void theModeTellsWhichServicesItProvides() {
        assertTrue(MusicMode.INDIVIDUAL.provides(ServiceType.INDIVIDUAL));
        assertTrue(MusicMode.GROUP.provides(ServiceType.GROUP));
        assertTrue(MusicMode.GROUP.provides(ServiceType.DEFAULT_MUSIC));
        assertEquals(false, MusicMode.INDIVIDUAL.provides(ServiceType.DEFAULT_MUSIC));
        assertEquals(false, MusicMode.GROUP.provides(null));
    }
}
