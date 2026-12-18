package com.tofemusic.integration;

import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.api.v1.group.RegionStatus;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.modules.group.GroupPlaybackMode;
import com.tofemusic.modules.group.GroupRegion;
import com.tofemusic.modules.group.GroupStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Group public contract: validation, result mapping, queries and events. */
class GroupApiAdapterTest {

    private final ServiceRegistry registry = new ServiceRegistry();
    private final ApiFakes.Presence presence = new ApiFakes.Presence();
    private final UUID world = UUID.randomUUID();
    private final UUID player = UUID.randomUUID();
    private ApiFakes.FakeGroup internal;
    private GroupMusicService api;

    @BeforeEach
    void setUp() {
        internal = ApiFakes.enableGroup(registry, new ApiFakes.FakeDefaults());
        presence.worlds.add(world);
        api = ApiFakes.provider(registry, com.tofemusic.core.mode.MusicMode.GROUP, presence)
                .group().orElseThrow();
    }

    private static GroupResult.Reason reason(GroupResult result) {
        return assertInstanceOf(GroupResult.Rejected.class, result).reason();
    }

    private GroupResult join(java.util.concurrent.CompletionStage<GroupResult> stage) {
        return stage.toCompletableFuture().join();
    }

    @Test
    void createRegionMapsEverythingToTheModule() {
        GroupResult result = join(api.createRegion("arena", world, RegionBounds.between(9, 9, 9, 0, 0, 0),
                PlaybackMode.ON_ENTRY, "calm", RepeatMode.OFF));

        Region region = assertInstanceOf(GroupResult.RegionSaved.class, result).region();
        assertEquals("arena", region.name());
        assertEquals(new RegionBounds(0, 0, 0, 9, 9, 9), region.bounds());
        assertEquals(PlaybackMode.ON_ENTRY, region.mode());
        assertEquals(RepeatMode.OFF, region.repeat());
        assertEquals(List.of("create:arena:ON_ENTRY:calm:NONE"), internal.calls);
    }

    @Test
    void createRegionDefaultsModeAndRepeat() {
        join(api.createRegion("arena", world, new RegionBounds(0, 0, 0, 1, 1, 1), null, null, null));

        assertEquals(List.of("create:arena:SYNC:null:NONE"), internal.calls);
    }

    @Test
    void createRegionValidatesNameWorldAndBounds() {
        RegionBounds box = new RegionBounds(0, 0, 0, 1, 1, 1);
        assertEquals(GroupResult.Reason.INVALID_NAME, reason(join(api.createRegion("Bad Name!", world, box,
                null, null, null))));
        assertEquals(GroupResult.Reason.INVALID_WORLD, reason(join(api.createRegion("arena", null, box,
                null, null, null))));
        assertEquals(GroupResult.Reason.INVALID_WORLD, reason(join(api.createRegion("arena", UUID.randomUUID(),
                box, null, null, null))));
        assertEquals(GroupResult.Reason.INVALID_BOUNDS, reason(join(api.createRegion("arena", world, null,
                null, null, null))));
        assertTrue(internal.calls.isEmpty());
    }

    @Test
    void everyInternalReasonHasAPublicCounterpart() {
        internal.add("arena", world, new com.tofemusic.modules.group.RegionBounds(0, 0, 0, 1, 1, 1));
        for (com.tofemusic.modules.group.GroupResult.Reason value
                : com.tofemusic.modules.group.GroupResult.Reason.values()) {
            internal.nextResult = new com.tofemusic.modules.group.GroupResult.Rejected(value, "x");
            assertEquals(value.name(), reason(join(api.start("arena"))).name());
        }
    }

    @Test
    void operationsMapTheirSuccessVariants() {
        internal.add("arena", world, new com.tofemusic.modules.group.RegionBounds(0, 0, 0, 1, 1, 1));

        assertInstanceOf(GroupResult.Started.class, join(api.start("arena")));
        assertEquals(new GroupResult.Stopped("arena"), join(api.stop("arena")));
        assertEquals(GroupResult.Reason.NO_SESSION, reason(join(api.next("arena"))));
        assertEquals(GroupResult.Reason.NO_SESSION, reason(join(api.previous("arena"))));
        assertEquals("calm2", assertInstanceOf(GroupResult.RegionSaved.class,
                join(api.assignPlaylist("arena", "calm2"))).region().playlist());
        assertEquals(PlaybackMode.ON_ENTRY, assertInstanceOf(GroupResult.RegionSaved.class,
                join(api.setMode("arena", PlaybackMode.ON_ENTRY))).region().mode());
        assertEquals(RepeatMode.ONE, assertInstanceOf(GroupResult.RegionSaved.class,
                join(api.setRepeat("arena", RepeatMode.ONE))).region().repeat());
        assertTrue(assertInstanceOf(GroupResult.RegionSaved.class,
                join(api.setSilent("arena", true))).region().silent());
        assertEquals(new GroupResult.RegionDeleted("arena"), join(api.deleteRegion("arena")));
    }

    @Test
    void nullArgumentsAreRejectedNotThrown() {
        assertEquals(GroupResult.Reason.INVALID_ARGUMENT, reason(join(api.start(null))));
        assertEquals(GroupResult.Reason.INVALID_ARGUMENT, reason(join(api.assignPlaylist("arena", " "))));
        assertEquals(GroupResult.Reason.INVALID_ARGUMENT, reason(join(api.setMode("arena", null))));
        assertEquals(GroupResult.Reason.INVALID_ARGUMENT, reason(join(api.setRepeat("arena", null))));
        assertTrue(internal.calls.isEmpty());
    }

    @Test
    void queriesExposeRegionsMembershipAndSessions() {
        internal.add("arena", world, new com.tofemusic.modules.group.RegionBounds(0, 0, 0, 9, 9, 9));
        internal.membership.put(player, "arena");

        assertEquals(1, api.regions().size());
        assertThrows(UnsupportedOperationException.class, () -> api.regions().clear());
        assertEquals("arena", api.region("ARENA").orElseThrow().name());
        assertEquals("arena", api.regionAt(world, 5, 5, 5).orElseThrow().name());
        assertTrue(api.regionAt(world, 50, 5, 5).isEmpty());
        assertTrue(api.regionAt(UUID.randomUUID(), 5, 5, 5).isEmpty());
        assertEquals(Optional.of("arena"), api.regionOf(player));
        assertEquals(Set.of(player), api.participants("arena"));
        assertThrows(UnsupportedOperationException.class, () -> api.participants("arena").clear());
        RegionStatus status = api.activeSessions().get(0);
        assertEquals(List.of(player), status.participants());
        assertEquals(12.5, status.positionSeconds());
        assertFalse(api.status("arena").orElseThrow().sessionActive());
        assertTrue(api.region(null).isEmpty());
    }

    @Test
    void listenersReceiveMappedImmutableEvents() {
        List<Object> events = new CopyOnWriteArrayList<>();
        api.addListener(new GroupListener() {
            @Override
            public void onRegionSaved(Region region) {
                events.add(region);
            }

            @Override
            public void onRegionDeleted(String regionName) {
                events.add("deleted:" + regionName);
            }

            @Override
            public void onSessionChanged(RegionStatus status) {
                events.add(status);
            }

            @Override
            public void onMembershipChanged(MembershipChange change) {
                events.add(change);
            }
        });
        GroupRegion region = internal.add("arena", world,
                new com.tofemusic.modules.group.RegionBounds(0, 0, 0, 1, 1, 1));
        com.tofemusic.modules.group.GroupListener bridge = internal.listeners.get(0);

        bridge.onRegionSaved(region);
        bridge.onRegionDeleted("arena");
        bridge.onSessionChanged(GroupStatus.idle(region.withMode(GroupPlaybackMode.ON_ENTRY)));
        bridge.onMembershipChanged(player, null, "arena", false);
        bridge.onMembershipChanged(player, "arena", null, true);

        assertEquals(5, events.size());
        assertEquals("arena", ((Region) events.get(0)).name());
        assertEquals("deleted:arena", events.get(1));
        assertEquals(PlaybackMode.ON_ENTRY, ((RegionStatus) events.get(2)).mode());
        MembershipChange entered = (MembershipChange) events.get(3);
        assertTrue(entered.entered("arena"));
        MembershipChange quit = (MembershipChange) events.get(4);
        assertTrue(quit.left("arena"));
        assertTrue(quit.quit());
    }

    @Test
    void aThrowingListenerIsIsolatedAndUnsubscribeStopsDelivery() {
        List<String> received = new CopyOnWriteArrayList<>();
        api.addListener(new GroupListener() {
            @Override
            public void onRegionDeleted(String regionName) {
                throw new IllegalStateException("consumer bug");
            }
        });
        Subscription second = api.addListener(new GroupListener() {
            @Override
            public void onRegionDeleted(String regionName) {
                received.add(regionName);
            }
        });

        com.tofemusic.modules.group.GroupListener secondBridge = internal.listeners.get(1);
        internal.listeners.forEach(listener -> listener.onRegionDeleted("arena"));
        second.unsubscribe();
        // An internal reference kept past unsubscribe still delivers nothing.
        secondBridge.onRegionDeleted("other");

        assertEquals(List.of("arena"), received);
        assertEquals(1, internal.listeners.size());
    }
}
