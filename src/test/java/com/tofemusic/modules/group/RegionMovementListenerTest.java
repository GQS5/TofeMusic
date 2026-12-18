package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.test.TestSongs;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-06 / R-21: region membership and Default Music driven through the real
 * Bukkit listener, not the session manager's three-argument overload.
 */
class RegionMovementListenerTest {

    private static final Logger LOGGER = Logger.getLogger("region-movement-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final DefaultMusicTestSupport.ManualTransitionScheduler scheduler =
            new DefaultMusicTestSupport.ManualTransitionScheduler();
    private final GroupRegionManager regions = new GroupRegionManager(10, 100_000, LOGGER);
    private final Map<String, List<String>> playlistSongs = new HashMap<>(Map.of(
            "calm", List.of("song-a"),
            "forest", List.of("song-b"),
            "nether", List.of("song-c")));
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(playlistSongs);
    private final GroupSessionManager sessions = new GroupSessionManager(engine,
            name -> CompletableFuture.completedFuture(playlistSongs.getOrDefault(name, List.of())), LOGGER);
    private final World overworld = world();
    private final World nether = world();
    private final UUID aliceId = UUID.randomUUID();
    private final Location[] aliceAt = {new Location(overworld, 50, 64, 50)};
    private final Player alice = player(aliceId, aliceAt);
    /** Alice comes online only when she joins, so setup alone never starts her music. */
    private final List<Player> online = new ArrayList<>();

    private DefaultMusicManager defaults;
    private RegionMovementListener listener;

    @BeforeEach
    void setUp() {
        defaults = new DefaultMusicManager(engine, playlists, regions, sessions,
                DefaultMusicTestSupport.DIRECT, () -> online,
                new DefaultMusicConfig(0L, RepeatMode.ALL), LOGGER, scheduler);
        sessions.setMembershipObserver(defaults);
        sessions.setEntryGate(defaults::prepareRegionStart);
        engine.observe(sessions);
        engine.observe(defaults);
        listener = new RegionMovementListener(regions, sessions, new TestSongs.FakePlatform());
        defaults.setGlobalPlaylist("calm").join();
    }

    private static World world() {
        UUID id = UUID.randomUUID();
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (target, method, args) -> switch (method.getName()) {
                    case "getUID" -> id;
                    case "equals" -> target == args[0];
                    case "hashCode" -> System.identityHashCode(target);
                    default -> defaultValue(method);
                });
    }

    private static Player player(UUID id, Location[] location) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (target, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "isOnline" -> true;
                    case "getLocation" -> location[0].clone();
                    case "getWorld" -> location[0].getWorld();
                    case "getName" -> "alice";
                    case "equals" -> target == args[0];
                    case "hashCode" -> System.identityHashCode(target);
                    default -> defaultValue(method);
                });
    }

    private static Object defaultValue(Method method) {
        Class<?> type = method.getReturnType();
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class || type == long.class || type == short.class || type == byte.class) {
            return 0;
        }
        if (type == double.class || type == float.class) {
            return 0.0;
        }
        return null;
    }

    private void join() {
        online.add(alice);
        listener.onJoin(new PlayerJoinEvent(alice, "joined"));
    }

    private GroupRegion arena(World world) {
        return new GroupRegion("arena", world.getUID(), RegionBounds.between(0, 0, 0, 9, 99, 9),
                GroupPlaybackMode.SYNC, "forest", RepeatMode.ALL, 0L);
    }

    private String playing() {
        scheduler.runAll();
        var session = engine.sessions.get(aliceId);
        return session == null ? null : session.getSong().id();
    }

    @Test
    void joinOutsideEveryRegionStartsTheDefaultMusic() {
        assertEquals(null, playing(), "nothing plays before the join");
        join();

        assertEquals("song-a", playing(), "the global default must start on join: " + engine.log);
    }

    @Test
    void teleportToAnotherWorldOutsideRegionsSwitchesToThatWorldsDefault() {
        defaults.setWorldPlaylist(nether.getUID(), "nether").join();
        join();
        assertEquals("song-a", playing());

        Location target = new Location(nether, 50, 64, 50);
        listener.onTeleport(new PlayerTeleportEvent(alice, aliceAt[0], target));
        aliceAt[0] = target;

        assertEquals("song-c", playing(), "the nether default must replace the overworld one: " + engine.log);
    }

    @Test
    void worldChangeWithoutATeleportEventIsStillFollowed() {
        defaults.setWorldPlaylist(nether.getUID(), "nether").join();
        join();
        assertEquals("song-a", playing());

        World from = aliceAt[0].getWorld();
        aliceAt[0] = new Location(nether, 50, 64, 50);
        listener.onWorldChange(new PlayerChangedWorldEvent(alice, from));

        assertEquals("song-c", playing(), "a portal trip must re-resolve the world default: " + engine.log);
    }

    @Test
    void refreshEntersAStationaryPlayerInsideANewRegion() {
        aliceAt[0] = new Location(overworld, 5, 64, 5);
        join();
        assertEquals("song-a", playing());

        regions.create(arena(overworld)).join();
        listener.refreshAll(online);

        assertEquals(List.of(aliceId), sessions.status(arena(overworld)).participants(),
                "a player standing still inside a new region must be entered");
        assertEquals("song-b", playing());
    }

    @Test
    void respawnIntoARegionEntersIt() {
        regions.create(arena(overworld)).join();
        join();
        assertEquals("song-a", playing());

        Location spawn = new Location(overworld, 5, 64, 5);
        listener.onRespawn(new PlayerRespawnEvent(alice, spawn, false));
        aliceAt[0] = spawn;

        assertEquals(List.of(aliceId), sessions.status(arena(overworld)).participants());
        assertEquals("song-b", playing());
    }

    @Test
    void sameBlockMovesStayCheap() {
        join();
        playing();
        long before = engine.log.size();

        Location from = new Location(overworld, 50.1, 64, 50.1);
        Location to = new Location(overworld, 50.7, 64, 50.7);
        listener.onMove(new PlayerMoveEvent(alice, from, to));

        assertEquals(before, engine.log.size(), "a move inside one block does nothing");
    }

    @Test
    void movementIsReadAfterOtherPluginsCouldCancelIt() throws Exception {
        for (String name : List.of("onMove", "onTeleport")) {
            Method handler = null;
            for (Method method : RegionMovementListener.class.getMethods()) {
                if (method.getName().equals(name)) {
                    handler = method;
                }
            }
            EventHandler annotation = handler.getAnnotation(EventHandler.class);
            assertEquals(EventPriority.MONITOR, annotation.priority(), name + " priority");
            assertTrue(annotation.ignoreCancelled(), name + " must ignore cancelled events");
        }
    }
}
