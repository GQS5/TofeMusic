package com.tofemusic.integration;

import com.tofemusic.api.v1.Availability;
import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.ServiceUnavailableException;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicListener;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.core.service.ServiceRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Registration and unregistration follow the module lifecycle; nobody keeps an
 * apparently valid but stale implementation.
 */
class ApiLifecycleTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();
    private final UUID player = UUID.randomUUID();
    private final List<AvailabilityChange> changes = new CopyOnWriteArrayList<>();

    @BeforeEach
    void online() {
        presence.online.add(player);
    }

    // ------------------------------------------------------------------
    // Module disable / re-enable
    // ------------------------------------------------------------------

    @Test
    void disablingTheModuleInvalidatesTheHandleBeforeListenersHearIt() {
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        IndividualMusicService handle = provider.individual().orElseThrow();
        List<Boolean> availableDuringEvent = new CopyOnWriteArrayList<>();
        provider.addAvailabilityListener(change -> availableDuringEvent.add(handle.isAvailable()));
        provider.addAvailabilityListener(changes::add);

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);

        assertFalse(handle.isAvailable());
        assertEquals(List.of(false), availableDuringEvent);
        assertEquals(List.of(new AvailabilityChange(ServiceType.INDIVIDUAL, Availability.AVAILABLE,
                Availability.MODULE_DISABLED)), changes);
        assertEquals(Availability.MODULE_DISABLED, provider.availability(ServiceType.INDIVIDUAL));
        assertTrue(provider.individual().isEmpty());
    }

    @Test
    void aStaleHandleRejectsOperationsAndThrowsOnQueries() {
        ApiFakes.FakeIndividual internal = ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        IndividualMusicService handle = provider.individual().orElseThrow();

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);

        IndividualResult play = handle.play(player, "intro").toCompletableFuture().join();
        assertEquals(new IndividualResult.Rejected(IndividualResult.Reason.UNAVAILABLE,
                "Individual service is not available"), play);
        assertEquals(IndividualResult.Reason.UNAVAILABLE,
                ((IndividualResult.Rejected) handle.setVolume(player, 10)).reason());
        ServiceUnavailableException error = assertThrows(ServiceUnavailableException.class,
                () -> handle.queue(player));
        assertEquals(ServiceType.INDIVIDUAL, error.service());
        assertThrows(ServiceUnavailableException.class, () -> handle.progress(player));
        assertTrue(internal.calls.isEmpty(), "nothing reached the disabled module: " + internal.calls);
    }

    @Test
    void reEnablingGivesANewHandleAndTheOldOneStaysInvalid() {
        ApiFakes.FakeIndividual first = ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        provider.addAvailabilityListener(changes::add);
        IndividualMusicService oldHandle = provider.individual().orElseThrow();

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);
        ApiFakes.FakeIndividual second = ApiFakes.enableIndividual(registry);

        IndividualMusicService newHandle = provider.individual().orElseThrow();
        assertNotSame(oldHandle, newHandle);
        assertFalse(oldHandle.isAvailable(), "an old handle never comes back to life");
        assertTrue(newHandle.isAvailable());
        newHandle.play(player, "intro").toCompletableFuture().join();
        assertTrue(first.calls.isEmpty());
        assertEquals(List.of("play:intro"), second.calls);
        assertEquals(2, changes.size());
        assertTrue(changes.get(0).becameUnavailable());
        assertTrue(changes.get(1).becameAvailable());
    }

    @Test
    void aReloadThatSwapsTheInstanceInvalidatesEvenWithoutAnEventInBetween() {
        // Defensive: a handle checks the instance identity on every call, so a
        // swapped registration cannot be reached through an old handle.
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        IndividualMusicService handle = provider.individual().orElseThrow();
        provider.shutdown(); // stop listening to the registry
        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);
        ApiFakes.enableIndividual(registry);

        assertFalse(handle.isAvailable());
    }

    @Test
    void moduleDisableCancelsListenerSubscriptions() {
        ApiFakes.FakeDefaults defaults = new ApiFakes.FakeDefaults();
        ApiFakes.FakeGroup group = ApiFakes.enableGroup(registry, defaults);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);
        Subscription groupSubscription = provider.group().orElseThrow().addListener(new GroupListener() {
        });
        Subscription defaultSubscription = provider.defaultMusic().orElseThrow()
                .addListener(new DefaultMusicListener() {
                });
        assertEquals(1, group.listeners.size());
        assertEquals(1, defaults.listeners.size());

        registry.removeAll(ApiFakes.GROUP_MODULE);

        assertFalse(groupSubscription.isActive());
        assertFalse(defaultSubscription.isActive());
        assertTrue(group.listeners.isEmpty(), "the internal listener was removed");
        assertTrue(defaults.listeners.isEmpty());
    }

    @Test
    void subscribingOnAStaleHandleRegistersNothing() {
        ApiFakes.FakeGroup group = ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);
        GroupMusicService handle = provider.group().orElseThrow();
        registry.removeAll(ApiFakes.GROUP_MODULE);

        Subscription subscription = handle.addListener(new GroupListener() {
        });

        assertFalse(subscription.isActive());
        assertTrue(group.listeners.isEmpty());
        assertEquals(GroupResult.Reason.UNAVAILABLE, ((GroupResult.Rejected) handle.start("arena")
                .toCompletableFuture().join()).reason());
    }

    @Test
    void groupDisableTakesDefaultMusicWithIt() {
        ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);
        DefaultMusicService defaults = provider.defaultMusic().orElseThrow();
        provider.addAvailabilityListener(changes::add);

        registry.removeAll(ApiFakes.GROUP_MODULE);

        assertEquals(2, changes.size());
        assertTrue(changes.stream().allMatch(AvailabilityChange::becameUnavailable));
        assertEquals(DefaultMusicResult.Reason.UNAVAILABLE, ((DefaultMusicResult.Rejected) defaults
                .setGlobalPlaylist("calm").toCompletableFuture().join()).reason());
        assertThrows(ServiceUnavailableException.class, defaults::assignments);
    }

    // ------------------------------------------------------------------
    // Plugin shutdown
    // ------------------------------------------------------------------

    @Test
    void shutdownClosesEverythingOnceAndIsIdempotent() {
        ApiFakes.FakeDefaults defaults = new ApiFakes.FakeDefaults();
        ApiFakes.FakeGroup group = ApiFakes.enableGroup(registry, defaults);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);
        GroupMusicService handle = provider.group().orElseThrow();
        Subscription events = handle.addListener(new GroupListener() {
        });
        Subscription availability = provider.addAvailabilityListener(changes::add);

        provider.shutdown();
        provider.shutdown();

        assertFalse(provider.isEnabled());
        assertTrue(provider.activeMode().isEmpty());
        for (ServiceType type : ServiceType.values()) {
            assertEquals(Availability.PLUGIN_DISABLED, provider.availability(type));
        }
        assertEquals(3, changes.size(), "one PLUGIN_DISABLED event per service: " + changes);
        assertTrue(changes.stream().allMatch(change -> change.current() == Availability.PLUGIN_DISABLED));
        assertFalse(handle.isAvailable());
        assertFalse(events.isActive());
        assertFalse(availability.isActive());
        assertTrue(group.listeners.isEmpty());
        assertEquals(0, provider.availabilityListenerCount());
        assertTrue(provider.group().isEmpty());
        assertTrue(provider.defaultMusic().isEmpty());
        assertFalse(provider.addAvailabilityListener(changes::add).isActive());
    }

    @Test
    void registryChangesAfterShutdownAreIgnored() {
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        provider.addAvailabilityListener(changes::add);
        provider.shutdown();
        changes.clear();

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);
        ApiFakes.enableIndividual(registry);

        assertTrue(changes.isEmpty());
        assertTrue(provider.individual().isEmpty());
    }

    // ------------------------------------------------------------------
    // Subscriptions
    // ------------------------------------------------------------------

    @Test
    void unsubscribeIsIdempotentAndStopsDelivery() {
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        Subscription subscription = provider.addAvailabilityListener(changes::add);

        subscription.unsubscribe();
        subscription.close();
        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);

        assertFalse(subscription.isActive());
        assertTrue(changes.isEmpty());
        assertEquals(0, provider.availabilityListenerCount());
    }

    @Test
    void aFailingAvailabilityListenerDoesNotStopTheOthers() {
        ApiFakes.enableIndividual(registry);
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.INDIVIDUAL, presence);
        provider.addAvailabilityListener(change -> {
            throw new IllegalStateException("consumer bug");
        });
        provider.addAvailabilityListener(changes::add);

        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);

        assertEquals(1, changes.size());
    }

    @Test
    void groupHandleUnsubscribeRemovesTheInternalListener() {
        ApiFakes.FakeGroup group = ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        ExternalApiProvider provider = ApiFakes.provider(registry,
                com.tofemusic.core.mode.MusicMode.GROUP, presence);
        try (Subscription subscription = provider.group().orElseThrow().addListener(new GroupListener() {
        })) {
            assertTrue(subscription.isActive());
            assertEquals(1, group.listeners.size());
        }
        assertTrue(group.listeners.isEmpty());
        assertSame(provider.group().orElseThrow(), provider.group().orElseThrow());
        assertInstanceOf(GroupMusicService.class, provider.group().orElseThrow());
    }
}
