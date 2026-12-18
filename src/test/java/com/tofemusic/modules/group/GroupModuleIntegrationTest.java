package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.ModuleEnvironment;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSource;
import com.tofemusic.core.command.DispatchResult;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.listener.ListenerRegistrar;
import com.tofemusic.core.module.ModuleManager;
import com.tofemusic.core.module.ModuleState;
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.messages.Messages;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.test.FakePlayer;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Module lifecycle and the {@code /music disco} branch, headless. */
class GroupModuleIntegrationTest {

    private static final Logger LOGGER = Logger.getLogger("group-module-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final ModuleCommandRegistry commands = new ModuleCommandRegistry();
    private final ServiceRegistry services = new ServiceRegistry();
    private final RecordingListeners listeners = new RecordingListeners();
    private final FakePlayer fake = FakePlayer.of();
    private final PlaylistAPI playlists = playlistsProxy();

    private ModuleManager manager;

    @BeforeEach
    void setUp() {
        manager = new ModuleManager(new ModuleEnvironment(CoreConfig.defaults(), null, engine,
                commands, services, DIRECT, listeners, LOGGER));
        manager.register(GroupModule.DESCRIPTOR, () -> new GroupModule(playlists,
                Messages.defaults(), new GroupConfig("BLAZE_ROD", 10, 100_000), List::of));
    }

    @Test
    void enablingPublishesTheServiceBranchAndListeners() {
        manager.enable(GroupModule.DESCRIPTOR.id());

        assertTrue(services.find(GroupPlaybackService.class).isPresent());
        assertTrue(services.find(DefaultMusicService.class).isPresent());
        assertEquals(List.of("disco", "default"), commands.branchesOf("music").stream()
                .map(Subcommand::name).toList());
        assertEquals(2, listeners.registered.size(),
                "the selection listener and the movement listener are registered");
        assertEquals(ModuleState.ENABLED, manager.state(GroupModule.DESCRIPTOR.id()));
    }

    @Test
    void disablingRemovesEveryRegistration() {
        manager.enable(GroupModule.DESCRIPTOR.id());

        manager.disable(GroupModule.DESCRIPTOR.id());

        assertTrue(commands.branchesOf("music").isEmpty());
        assertTrue(services.find(GroupPlaybackService.class).isEmpty());
        assertEquals(2, listeners.closed);
    }

    @Test
    void reEnablingCreatesFreshRegistrationsWithoutDuplicates() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        GroupPlaybackService first = services.require(GroupPlaybackService.class);

        manager.reload(GroupModule.DESCRIPTOR.id());

        GroupPlaybackService second = services.require(GroupPlaybackService.class);
        assertNotSame(first, second);
        assertEquals(2, commands.branchesOf("music").size());
        assertEquals(4, listeners.registered.size());
        assertEquals(2, listeners.closed);
    }

    @Test
    void theDiscoBranchCreatesARegionFromTheSelection() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        CommandSource source = new BukkitCommandSource(fake.player());

        assertEquals(DispatchResult.EXECUTED, branch(source, "pos1", "0", "0", "0"));
        assertEquals(DispatchResult.EXECUTED, branch(source, "pos2", "9", "9", "9"));
        assertEquals(DispatchResult.EXECUTED, branch(source, "create", "arena", "sync", "calm"));

        GroupRegion region = services.require(GroupPlaybackService.class).region("arena").orElseThrow();
        assertEquals(fake.worldId(), region.worldId());
        assertEquals(RegionBounds.between(0, 0, 0, 9, 9, 9), region.bounds());
        assertEquals(GroupPlaybackMode.SYNC, region.mode());
        assertEquals("calm", region.playlist());
        assertTrue(fake.sentMessages().stream().anyMatch(line -> line.contains("arena")),
                "the admin gets feedback: " + fake.sentMessages());
    }

    @Test
    void theDiscoBranchListsAndDeletesRegions() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        CommandSource source = new BukkitCommandSource(fake.player());
        branch(source, "pos1", "0", "0", "0");
        branch(source, "pos2", "9", "9", "9");
        branch(source, "create", "arena");

        branch(source, "list");
        assertTrue(fake.sentMessages().stream().anyMatch(line -> line.contains("arena")),
                fake.sentMessages().toString());

        branch(source, "delete", "arena");
        assertTrue(services.require(GroupPlaybackService.class).region("arena").isEmpty());
    }

    @Test
    void aBranchOnlyExistsWhileTheModuleIsEnabled() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        manager.disable(GroupModule.DESCRIPTOR.id());

        DispatchResult result = branch(new BukkitCommandSource(fake.player()), "list");

        assertEquals(DispatchResult.UNKNOWN, result);
    }

    @Test
    void theDiscoBranchRequiresItsPermission() {
        manager.enable(GroupModule.DESCRIPTOR.id());
        CommandSource denied = new DeniedSource();

        assertEquals(DispatchResult.NO_PERMISSION,
                branch(denied, "list"));
    }

    private DispatchResult branch(CommandSource source, String... args) {
        List<String> arguments = new ArrayList<>();
        arguments.add("disco");
        arguments.addAll(List.of(args));
        return commands.dispatchBranch(new CommandInvocation("music", arguments, source));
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

    private static final class DeniedSource implements CommandSource {
        @Override
        public String name() {
            return "denied";
        }

        @Override
        public boolean hasPermission(String permission) {
            return false;
        }

        @Override
        public void sendMessage(String message) {
        }
    }

    private static PlaylistAPI playlistsProxy() {
        PlaylistAPI[] holder = new PlaylistAPI[1];
        holder[0] = (PlaylistAPI) Proxy.newProxyInstance(PlaylistAPI.class.getClassLoader(),
                new Class<?>[]{PlaylistAPI.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "forPlayer" -> holder[0];
                    case "playlistNames" -> List.of("calm");
                    case "show" -> CompletableFuture.completedFuture(
                            new PlaylistResult.NotFound(String.valueOf(args[0])));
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
}
