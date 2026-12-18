package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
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
import com.tofemusic.core.service.ServiceRegistry;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.test.FakePlayer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@code /music default} branch: permissions, actions and completion. */
class DefaultMusicCommandsTest {

    private static final Logger LOGGER = Logger.getLogger("default-music-commands-test");

    static {
        LOGGER.setLevel(Level.OFF);
    }

    private final GroupTestSupport.FakeEngine engine = new GroupTestSupport.FakeEngine();
    private final ModuleCommandRegistry commands = new ModuleCommandRegistry();
    private final ServiceRegistry services = new ServiceRegistry();
    private final FakePlayer fake = FakePlayer.of();
    private final DefaultMusicTestSupport.FakeWorlds worlds =
            new DefaultMusicTestSupport.FakeWorlds().world("testworld", fake.worldId());
    private final PlaylistAPI playlists = DefaultMusicTestSupport.playlists(Map.of(
            "calm", List.of("song-a"),
            "forest", List.of("song-c")));

    private ModuleManager manager;

    @BeforeEach
    void setUp() {
        manager = new ModuleManager(new ModuleEnvironment(CoreConfig.defaults(), null, engine,
                commands, services, DefaultMusicTestSupport.DIRECT, ListenerRegistrar.NONE, LOGGER));
        manager.register(GroupModule.DESCRIPTOR, () -> new GroupModule(playlists,
                Messages.defaults(), new GroupConfig("BLAZE_ROD", 10, 100_000),
                () -> List.of(fake.player()), worlds));
        manager.enable(GroupModule.DESCRIPTOR.id());
    }

    private DefaultMusicService service() {
        return services.require(DefaultMusicService.class);
    }

    private DispatchResult branch(CommandSource source, String... args) {
        List<String> arguments = new ArrayList<>();
        arguments.add("default");
        arguments.addAll(List.of(args));
        return commands.dispatchBranch(new CommandInvocation("music", arguments, source));
    }

    private CommandSource source() {
        return new BukkitCommandSource(fake.player());
    }

    private boolean sent(String needle) {
        return fake.sentMessages().stream().anyMatch(line -> line.contains(needle));
    }

    @Test
    void theBranchExistsUnderTheMusicRoot() {
        assertEquals(List.of("disco", "default"), commands.branchesOf("music").stream()
                .map(com.tofemusic.core.command.Subcommand::name).toList());
    }

    @Test
    void theBranchRequiresItsPermission() {
        assertEquals(DispatchResult.NO_PERMISSION, branch(new DeniedSource(), "list"));
    }

    @Test
    void aRegularPlayerCannotManageDefaultMusic() {
        CommandSource regular = new CommandSource() {
            @Override
            public String name() {
                return "regular";
            }

            @Override
            public boolean hasPermission(String permission) {
                return false;
            }

            @Override
            public void sendMessage(String message) {
            }
        };

        assertEquals(DispatchResult.NO_PERMISSION, branch(regular, "global", "calm"));
        assertNull(service().assignments().globalPlaylist());
    }

    @Test
    void settingTheGlobalDefault() {
        assertEquals(DispatchResult.EXECUTED, branch(source(), "global", "calm"));

        assertEquals("calm", service().assignments().globalPlaylist());
        assertTrue(sent("calm"), fake.sentMessages().toString());
    }

    @Test
    void settingAWorldDefault() {
        assertEquals(DispatchResult.EXECUTED, branch(source(), "world", "testworld", "forest"));

        assertEquals("forest", service().assignments().forWorld(fake.worldId()).orElseThrow());
        assertTrue(sent("forest"));
    }

    @Test
    void anUnknownWorldIsRejected() {
        assertEquals(DispatchResult.EXECUTED, branch(source(), "world", "nowhere", "forest"));

        assertTrue(service().assignments().worldPlaylists().isEmpty());
        assertTrue(sent("nowhere"), fake.sentMessages().toString());
    }

    @Test
    void removingAGlobalAndWorldAssignment() {
        branch(source(), "global", "calm");
        branch(source(), "world", "testworld", "forest");

        branch(source(), "global", "remove");
        branch(source(), "world", "testworld", "remove");

        assertTrue(service().assignments().isEmpty());
    }

    @Test
    void fadeAndRepeatAreConfigurable() {
        branch(source(), "fade", "1.5");
        branch(source(), "repeat", "one");

        assertEquals(1500L, service().config().fadeMillis());
        assertEquals(RepeatMode.ONE, service().config().repeat());
    }

    @Test
    void invalidFadeValuesAreRefused() {
        long before = service().config().fadeMillis();

        branch(source(), "fade", "not-a-number");

        assertEquals(before, service().config().fadeMillis());
        assertTrue(sent("not-a-number"), fake.sentMessages().toString());
    }

    @Test
    void listShowsTheCurrentAssignments() {
        branch(source(), "global", "calm");
        branch(source(), "world", "testworld", "forest");
        fake.sentMessages().clear();

        branch(source(), "list");

        assertTrue(sent("calm"), fake.sentMessages().toString());
        assertTrue(sent("forest"), fake.sentMessages().toString());
        assertTrue(sent("testworld"), fake.sentMessages().toString());
    }

    @Test
    void playerShowsTheResolvedSource() {
        branch(source(), "player");

        assertTrue(sent("SILENT"), fake.sentMessages().toString());
    }

    @Test
    void completionOffersActionsPlaylistsAndWorlds() {
        List<String> actions = commands.completeBranch(new CompletionRequest("music",
                List.of("default", ""), source()));
        List<String> playlists = commands.completeBranch(new CompletionRequest("music",
                List.of("default", "global", ""), source()));
        List<String> worldNames = commands.completeBranch(new CompletionRequest("music",
                List.of("default", "world", ""), source()));

        assertTrue(actions.contains("global"));
        assertTrue(actions.contains("world"));
        assertTrue(playlists.contains("calm"));
        assertTrue(worldNames.contains("testworld"));
    }

    @Test
    void theBranchDisappearsWhenTheModuleIsDisabled() {
        manager.disable(GroupModule.DESCRIPTOR.id());

        assertEquals(DispatchResult.UNKNOWN, branch(source(), "list"));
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
}
