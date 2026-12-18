package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.v1.Availability;
import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionBounds;
import com.tofemusic.core.ModuleEnvironment;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.module.ModuleManager;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.integration.ExternalApiProvider;
import com.tofemusic.integration.PlayerPresence;
import com.tofemusic.integration.WorldPresence;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The public API on top of the real Group module, enabled, disabled and
 * reloaded by the real ModuleManager. Proves the provider follows the module
 * lifecycle without any test-only hook.
 */
class ExternalApiGroupModuleTest {

    private static final Logger LOGGER = Logger.getLogger("external-api-group-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final ServiceRegistry services = new ServiceRegistry();
    private final List<AvailabilityChange> changes = new CopyOnWriteArrayList<>();
    private ModuleManager manager;
    private ExternalApiProvider provider;

    @BeforeEach
    void setUp() {
        manager = new ModuleManager(new ModuleEnvironment(CoreConfig.defaults(), null,
                new GroupTestSupport.FakeEngine(), new ModuleCommandRegistry(), services,
                GroupModuleIntegrationTest.DIRECT, ListenerRegistrar.NONE, LOGGER));
        manager.register(GroupModule.DESCRIPTOR, () -> new GroupModule(playlists(),
                Messages.defaults(), new GroupConfig("BLAZE_ROD", 10, 100_000), List::of));
        provider = new ExternalApiProvider(services, MusicMode.GROUP, "test", PlayerPresence.everyone(),
                WorldPresence.any(), LOGGER);
        provider.addAvailabilityListener(changes::add);
    }

    @Test
    void enablingTheRealModulePublishesGroupAndDefaultMusic() {
        assertEquals(Availability.MODULE_DISABLED, provider.availability(ServiceType.GROUP));

        manager.enable(GroupModule.DESCRIPTOR.id());

        assertEquals(Availability.AVAILABLE, provider.availability(ServiceType.GROUP));
        assertEquals(Availability.AVAILABLE, provider.availability(ServiceType.DEFAULT_MUSIC));
        assertEquals(Availability.INACTIVE_MODE, provider.availability(ServiceType.INDIVIDUAL));
        assertTrue(changes.stream().anyMatch(change -> change.service() == ServiceType.GROUP
                && change.becameAvailable()));
    }

    @Test
    void aRegionCreatedThroughThePublicApiIsTheModulesRegion() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        GroupMusicService group = provider.group().orElseThrow();
        List<Region> saved = new CopyOnWriteArrayList<>();
        group.addListener(new GroupListener() {
            @Override
            public void onRegionSaved(Region region) {
                saved.add(region);
            }
        });
        UUID world = UUID.randomUUID();

        GroupResult result = group.createRegion("arena", world, RegionBounds.between(0, 0, 0, 9, 9, 9),
                PlaybackMode.ON_ENTRY, null, com.tofemusic.api.v1.RepeatMode.ALL).toCompletableFuture().join();

        assertInstanceOf(GroupResult.RegionSaved.class, result);
        GroupRegion internal = services.require(GroupPlaybackService.class).region("arena").orElseThrow();
        assertEquals(GroupPlaybackMode.ON_ENTRY, internal.mode());
        assertEquals(RepeatMode.ALL, internal.repeat());
        assertEquals(List.of("arena"), saved.stream().map(Region::name).toList());
        assertEquals("arena", group.regionAt(world, 3, 3, 3).orElseThrow().name());

        GroupResult overlap = group.createRegion("arena2", world, RegionBounds.between(5, 5, 5, 12, 12, 12),
                PlaybackMode.SYNC, null, null).toCompletableFuture().join();
        assertEquals(GroupResult.Reason.OVERLAP, assertInstanceOf(GroupResult.Rejected.class, overlap).reason());

        GroupResult missing = group.assignPlaylist("arena", "nope").toCompletableFuture().join();
        assertEquals(GroupResult.Reason.PLAYLIST_NOT_FOUND,
                assertInstanceOf(GroupResult.Rejected.class, missing).reason());
    }

    @Test
    void disablingTheRealModuleInvalidatesHandlesAndSubscriptions() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        GroupMusicService group = provider.group().orElseThrow();
        Subscription subscription = group.addListener(new GroupListener() {
        });
        changes.clear();

        manager.disable(GroupModule.DESCRIPTOR.id());

        assertFalse(group.isAvailable());
        assertFalse(subscription.isActive());
        assertTrue(provider.group().isEmpty());
        assertTrue(provider.defaultMusic().isEmpty());
        assertEquals(GroupResult.Reason.UNAVAILABLE, assertInstanceOf(GroupResult.Rejected.class,
                group.start("arena").toCompletableFuture().join()).reason());
        assertEquals(2, changes.stream().filter(AvailabilityChange::becameUnavailable).count());
    }

    @Test
    void reloadingTheRealModuleYieldsAFreshHandle() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        GroupMusicService before = provider.group().orElseThrow();

        manager.reload(GroupModule.DESCRIPTOR.id());

        GroupMusicService after = provider.group().orElseThrow();
        assertNotSame(before, after);
        assertFalse(before.isAvailable());
        assertTrue(after.isAvailable());
    }

    @Test
    void membershipChangesAreReportedOnceWithPreviousAndCurrentRegion() {
        GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
        GroupSessionManager sessions = new GroupSessionManager(new GroupTestSupport.FakeEngine(),
                name -> CompletableFuture.completedFuture(List.of()), LOGGER);
        GroupPlaybackApi api = new GroupPlaybackApi(regions, sessions, playlists(), LOGGER);
        List<String> events = new CopyOnWriteArrayList<>();
        api.addListener(new com.tofemusic.modules.group.GroupListener() {
            @Override
            public void onMembershipChanged(UUID playerId, String previous, String current, boolean quit) {
                events.add(previous + ">" + current + (quit ? ":quit" : ""));
            }
        });
        GroupSessionManager.MembershipObserver observer = api.membershipEvents();
        UUID player = UUID.randomUUID();
        GroupRegion arena = GroupTestSupport.region("arena", GroupPlaybackMode.SYNC, null);
        GroupRegion lobby = GroupTestSupport.region("lobby", GroupPlaybackMode.SYNC, null);

        observer.onMembershipChanged(player, arena.worldId(), arena, false);
        observer.onMembershipChanged(player, arena.worldId(), arena, false); // same region: no event
        observer.onMembershipChanged(player, lobby.worldId(), lobby, true);
        observer.onMembershipChanged(player, lobby.worldId(), null, true);
        observer.onMembershipChanged(player, lobby.worldId(), null, false); // still outside: no event
        observer.onMembershipChanged(player, arena.worldId(), arena, false);
        observer.onPlayerQuit(player);
        observer.onPlayerQuit(player); // already gone: no event

        assertEquals(List.of("null>arena", "arena>lobby", "lobby>null", "null>arena", "arena>null:quit"), events);
    }

    @Test
    void theMembershipFanOutKeepsDefaultMusicFirst() {
        List<String> order = new CopyOnWriteArrayList<>();
        GroupSessionManager.MembershipObserver primary = new GroupSessionManager.MembershipObserver() {
            @Override
            public void onMembershipChanged(UUID p, UUID w, GroupRegion r, boolean s) {
                order.add("default");
            }

            @Override
            public void onRegionSourceStopped(UUID p, String region) {
                order.add("default-stopped");
            }

            @Override
            public void onPlayerQuit(UUID p) {
                order.add("default-quit");
            }
        };
        GroupSessionManager.MembershipObserver reporter = (p, w, r, s) -> order.add("api");
        GroupSessionManager.MembershipObserver fanOut = GroupModule.fanOut(primary, reporter);

        fanOut.onMembershipChanged(UUID.randomUUID(), null, null, false);
        fanOut.onRegionSourceStopped(UUID.randomUUID(), "arena");
        fanOut.onPlayerQuit(UUID.randomUUID());

        assertEquals(List.of("default", "api", "default-stopped", "default-quit"), order);
    }

    @Test
    void groupMembershipQueriesComeFromTheSessionManager() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        GroupPlaybackService internal = services.require(GroupPlaybackService.class);

        assertTrue(internal.regionOf(UUID.randomUUID()).isEmpty());
        assertTrue(internal.membersOf("arena").isEmpty());
        assertTrue(provider.group().orElseThrow().participants("arena").isEmpty());
    }

    private static PlaylistAPI playlists() {
        PlaylistAPI[] holder = new PlaylistAPI[1];
        holder[0] = (PlaylistAPI) Proxy.newProxyInstance(PlaylistAPI.class.getClassLoader(),
                new Class<?>[]{PlaylistAPI.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "forPlayer" -> holder[0];
                    case "playlistNames" -> List.of("calm");
                    case "show" -> CompletableFuture.completedFuture(
                            new PlaylistResult.NotFound(String.valueOf(args[0])));
                    case "stop" -> CompletableFuture.completedFuture(new PlaylistResult.NoActive());
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0
                            : method.getReturnType() == CompletableFuture.class
                            ? CompletableFuture.completedFuture(null) : null;
                });
        return holder[0];
    }
}
