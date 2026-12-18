package com.tofemusic.modules.individual;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.ModuleEnvironment;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSource;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.DispatchResult;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.module.ModuleManager;
import com.tofemusic.core.module.ModuleState;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.messages.Messages;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.PlayerStats;
import com.tofemusic.stats.StatsAPI;
import com.tofemusic.test.FakePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Module lifecycle x command branches x listener seam for the Individual
 * module, plus the source-level guarantees (no death handling, no engine
 * internals).
 */
class IndividualModuleIntegrationTest {

    private static final Logger LOGGER = Logger.getLogger("individual-module-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final IndividualPlaybackManagerTest.FakeEngine engine =
            new IndividualPlaybackManagerTest.FakeEngine();
    private final ModuleCommandRegistry commands = new ModuleCommandRegistry();
    private final ServiceRegistry services = new ServiceRegistry();
    private final RecordingListeners listeners = new RecordingListeners();
    private final Settings settings = new Settings();
    private final Favorites favorites = new Favorites();
    private final PlaylistAPI playlists = playlistsProxy();
    private final FakePlayer fake = FakePlayer.of();

    private ModuleManager manager;

    @BeforeEach
    void setUp() {
        manager = new ModuleManager(new ModuleEnvironment(CoreConfig.defaults(), null, engine,
                commands, services, DIRECT, listeners, LOGGER));
        manager.register(IndividualModule.DESCRIPTOR, () -> new IndividualModule(
                settings, favorites, new Stats(), playlists, Messages.defaults()));
    }

    @Test
    void enablingPublishesTheServiceBranchesAndListener() {
        manager.enable(IndividualModule.DESCRIPTOR.id());

        assertTrue(services.find(IndividualPlaybackService.class).isPresent());
        assertEquals(List.of("fade", "next", "prev", "queue", "repeat", "session", "speed", "volume"),
                commands.branchesOf("music").stream().map(com.tofemusic.core.command.Subcommand::name)
                        .sorted().toList());
        assertEquals(1, listeners.registered.size());
        assertTrue(listeners.registered.get(0) instanceof IndividualQuitListener);
        assertEquals(ModuleState.ENABLED, manager.state(IndividualModule.DESCRIPTOR.id()));
    }

    @Test
    void disablingRemovesEverySurfaceAndStopsOwnedSessions() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        IndividualPlaybackService service = services.require(IndividualPlaybackService.class);
        service.play(fake.id(), "song-a").join();

        manager.disable(IndividualModule.DESCRIPTOR.id());

        assertTrue(engine.stopped.contains(fake.id()), "the session the module owned is stopped");
        assertTrue(commands.branchesOf("music").isEmpty(), "the /music branches are gone");
        assertTrue(services.find(IndividualPlaybackService.class).isEmpty(), "the service is gone");
        assertEquals(1, listeners.closed, "the quit listener is unregistered");
    }

    @Test
    void reEnablingCreatesFreshStateWithoutDuplicates() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        IndividualPlaybackService first = services.require(IndividualPlaybackService.class);

        manager.reload(IndividualModule.DESCRIPTOR.id());

        IndividualPlaybackService second = services.require(IndividualPlaybackService.class);
        assertNotSame(first, second, "a reload never reuses the old manager");
        assertEquals(8, commands.branchCount(), "branches are not duplicated");
        assertEquals(2, listeners.registered.size());
        assertEquals(1, listeners.closed);
    }

    @Test
    void aModuleBranchDispatchesThroughTheCoreRoot() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        CommandSource source = new BukkitCommandSource(fake.player());

        DispatchResult result = commands.dispatchBranch(
                new CommandInvocation("music", List.of("volume", "50"), source));

        assertEquals(DispatchResult.EXECUTED, result);
        assertEquals(50, settings.value.volume());
        assertTrue(fake.sentMessages().stream().anyMatch(line -> line.contains("50")),
                "the player gets the new value: " + fake.sentMessages());
    }

    @Test
    void aDisabledModuleCannotRunItsBranch() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        manager.disable(IndividualModule.DESCRIPTOR.id());

        DispatchResult result = commands.dispatchBranch(new CommandInvocation("music",
                List.of("volume", "50"), new BukkitCommandSource(fake.player())));

        assertEquals(DispatchResult.UNKNOWN, result);
    }

    @Test
    void aBranchRespectsItsPermission() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        CommandSource denied = new TestSource(false);
        CommandSource allowed = new TestSource(true);

        assertEquals(DispatchResult.NO_PERMISSION, commands.dispatchBranch(
                new CommandInvocation("music", List.of("volume"), denied)));
        assertEquals(DispatchResult.EXECUTED, commands.dispatchBranch(
                new CommandInvocation("music", List.of("volume"), allowed)));
    }

    @Test
    void completionIsBranchAwareAndPermissionFiltered() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        CommandSource source = new BukkitCommandSource(fake.player());

        assertTrue(commands.completeBranch(new CompletionRequest("music", List.of(""), source))
                .contains("session"), "branch names complete at the root");
        assertTrue(commands.completeBranch(new CompletionRequest("music",
                List.of("session", ""), source)).contains("play"), "nested actions complete");
        assertTrue(commands.completeBranch(new CompletionRequest("music",
                List.of("session", "play", ""), source)).contains("song-a"), "song names complete");
        assertEquals(List.of(), commands.completeBranch(new CompletionRequest("music",
                List.of(""), new TestSource(false))), "no permission, no suggestions");
    }

    @Test
    void branchesOnlyExtendCoreOwnedRoots() {
        com.tofemusic.core.module.ModuleId module = com.tofemusic.core.module.ModuleId.core("radio");

        assertThrows(IllegalStateException.class, () -> commands.registerBranch(module,
                "musicdev", com.tofemusic.core.command.Subcommand.of("x", "x", invocation -> {
                })));
        assertThrows(IllegalStateException.class, () -> commands.registerBranch(module,
                "not-a-root", com.tofemusic.core.command.Subcommand.of("x", "x", invocation -> {
                })));
    }

    @Test
    void quittingStopsTheSession() {
        manager.enable(IndividualModule.DESCRIPTOR.id());
        services.require(IndividualPlaybackService.class).play(fake.id(), "song-a").join();
        IndividualQuitListener quit = (IndividualQuitListener) listeners.registered.get(0);

        quit.onQuit(new PlayerQuitEvent(fake.player(), "bye"));

        assertTrue(engine.stopped.contains(fake.id()));
    }

    @Test
    void deathIsNotHandledAnywhere() throws IOException {
        Path root = Paths.get(System.getProperty("user.dir"),
                "src/main/java/com/tofemusic/modules/individual");
        assumeTrue(Files.isDirectory(root), "source tree not available");
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (source.contains("PlayerDeathEvent") || source.contains("PlayerRespawnEvent")) {
                    offenders.add(file.getFileName().toString());
                }
            }
        }
        assertTrue(offenders.isEmpty(),
                "dying must never stop the music, so no death/respawn hook may exist: " + offenders);
    }

    // ------------------------------------------------------------------
    // Doubles
    // ------------------------------------------------------------------

    static final PlatformScheduler DIRECT = new PlatformScheduler() {
        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            task.run();
        }
    };

    private static final class RecordingListeners implements ListenerRegistrar {
        private final List<Object> registered = new ArrayList<>();
        private int closed;

        @Override
        public AutoCloseable register(Object listener) {
            registered.add(listener);
            return () -> closed++;
        }
    }

    private static final class Settings implements SettingsAPI {
        private PlayerSettings value = PlayerSettings.defaults();

        @Override
        public PlayerSettings getSettings(UUID playerId) {
            return value;
        }

        @Override
        public PlayerSettings getSnapshot(UUID playerId) {
            return value;
        }

        @Override
        public PlayerSettings next(UUID playerId, SettingKey key) {
            value = value.next(key);
            return value;
        }

        @Override
        public PlayerSettings previous(UUID playerId, SettingKey key) {
            value = value.previous(key);
            return value;
        }

        @Override
        public PlayerSettings update(UUID playerId, UnaryOperator<PlayerSettings> change) {
            value = change.apply(value);
            return value;
        }
    }

    private static final class Favorites implements FavoritesAPI {
        private final Set<String> songs = new HashSet<>();

        @Override
        public boolean isFavorite(UUID playerId, String songId) {
            return songs.contains(songId);
        }

        @Override
        public boolean add(UUID playerId, String songId) {
            return songs.add(songId);
        }

        @Override
        public boolean remove(UUID playerId, String songId) {
            return songs.remove(songId);
        }

        @Override
        public boolean toggle(UUID playerId, String songId) {
            return songs.contains(songId) ? !songs.remove(songId) : songs.add(songId);
        }

        @Override
        public Set<String> list(UUID playerId) {
            return Set.copyOf(songs);
        }

        @Override
        public int count(UUID playerId) {
            return songs.size();
        }
    }

    private static final class Stats implements StatsAPI {
        @Override
        public PlayerStats getStats(UUID playerId) {
            return PlayerStats.empty();
        }

        @Override
        public PlayerStats getSnapshot(UUID playerId) {
            return PlayerStats.empty();
        }
    }

    private static PlaylistAPI playlistsProxy() {
        PlaylistAPI[] holder = new PlaylistAPI[1];
        holder[0] = (PlaylistAPI) Proxy.newProxyInstance(PlaylistAPI.class.getClassLoader(),
                new Class<?>[]{PlaylistAPI.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "forPlayer" -> holder[0];
                    case "playlistNames" -> List.of("Roadtrip");
                    case "stop" -> CompletableFuture.completedFuture(new PlaylistResult.NoActive());
                    default -> defaultValue(method.getReturnType());
                });
        return holder[0];
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0.0;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == CompletableFuture.class) {
            return CompletableFuture.completedFuture(null);
        }
        return null;
    }

    /** A sender that grants or denies every permission, without Bukkit. */
    private record TestSource(boolean permitted) implements CommandSource {
        @Override
        public String name() {
            return "tester";
        }

        @Override
        public boolean hasPermission(String permission) {
            return permitted;
        }

        @Override
        public void sendMessage(String message) {
        }
    }
}
