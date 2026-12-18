package com.tofemusic.core;

import com.tofemusic.core.command.CommandBackend;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSource;
import com.tofemusic.core.command.CommandSpec;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.DispatchResult;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.module.ModuleDescriptor;
import com.tofemusic.core.module.ModuleException;
import com.tofemusic.core.module.ModuleId;
import com.tofemusic.core.module.ModuleManager;
import com.tofemusic.core.module.ModuleState;
import com.tofemusic.core.module.TofeModule;
import com.tofemusic.core.module.ModuleContext;
import com.tofemusic.core.service.ServiceRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Module lifecycle x command registry: commands appear with their module,
 * disappear with it (execution, completion, help and the server mirror), roll
 * back on failed initialization, and never duplicate on reload.
 */
class ModuleCommandIntegrationTest {

    private final Logger logger = Logger.getLogger("module-command-test");
    private final List<Throwable> reported = new ArrayList<>();
    private final ModuleCommandRegistry registry = new ModuleCommandRegistry(reported::add);
    private final RecordingBackend backend = new RecordingBackend();
    private final ModuleManager manager = new ModuleManager(new ModuleEnvironment(
            CoreConfig.defaults(), null, null, registry, new ServiceRegistry(), null, logger));

    @BeforeEach
    void setUp() {
        logger.setLevel(Level.OFF);
        registry.bind(backend);
    }

    @Test
    void enablingAModuleRegistersItsCommands() {
        Fixture fixture = fixture("radio");
        register(fixture);

        manager.enable(fixture.id);

        assertTrue(registry.find("cmd-radio").isPresent());
        assertEquals(1, registry.commandsOf(fixture.id).size());
        assertEquals(List.of("cmd-radio"), backend.last());
        assertEquals(1, fixture.moduleCount());
    }

    @Test
    void disablingAModuleRemovesEverySurface() {
        Fixture fixture = fixture("radio");
        register(fixture);
        manager.enable(fixture.id);
        Source source = new Source(true, "test.cmd");

        manager.disable(fixture.id);

        assertTrue(registry.find("cmd-radio").isEmpty(), "execution");
        assertEquals(List.of(), backend.last(), "server mirror");
        assertEquals(List.of(), registry.complete(new CompletionRequest("cmd-radio",
                List.of(""), source)), "completion");
        assertEquals(DispatchResult.UNKNOWN, registry.dispatch(new CommandInvocation(
                "cmd-radio", List.of(), source)), "execution is rejected");
        assertTrue(registry.help(source).stream().noneMatch(line -> line.contains("cmd-radio")),
                "help");
    }

    @Test
    void failedInitializationRollsBackCommandRegistrations() {
        Fixture fixture = fixture("radio");
        fixture.failAfterRegister = true;
        register(fixture);

        assertThrows(ModuleException.class, () -> manager.enable(fixture.id));

        assertEquals(ModuleState.FAILED, manager.state(fixture.id));
        assertTrue(registry.find("cmd-radio").isEmpty(), "the registration is rolled back");
        assertEquals(List.of(), backend.last());
    }

    @Test
    void reloadNeverDuplicatesCommands() {
        Fixture fixture = fixture("radio");
        register(fixture);
        manager.enable(fixture.id);

        for (int i = 0; i < 4; i++) {
            manager.reload(fixture.id);
        }

        assertEquals(1, registry.all().size());
        assertEquals(List.of("cmd-radio"), backend.last());
        assertEquals(ModuleState.ENABLED, manager.state(fixture.id));
    }

    @Test
    void oneModulesCommandsSurviveAnothersDisable() {
        Fixture first = fixture("first");
        Fixture second = fixture("second");
        register(first);
        register(second);
        manager.enable(first.id);
        manager.enable(second.id);

        manager.disable(first.id);

        assertTrue(registry.find("cmd-first").isEmpty());
        assertTrue(registry.find("cmd-second").isPresent());
    }

    @Test
    void aModuleCanOnlyRemoveItsOwnCommands() {
        Fixture first = fixture("first");
        Fixture second = fixture("second");
        register(first);
        register(second);
        manager.enable(first.id);
        manager.enable(second.id);
        // The second module's context has no way to name the first owner; the
        // only removal it can request is for itself.
        manager.context(second.id).orElseThrow().commands().unregisterAll();

        assertTrue(registry.find("cmd-first").isPresent(), "another module's command is untouched");
        assertTrue(registry.find("cmd-second").isEmpty());
    }

    @Test
    void aReservedCorePathIsRejectedThroughAModule() {
        Fixture fixture = fixture("sneaky");
        fixture.commandName = "music";
        register(fixture);

        assertThrows(ModuleException.class, () -> manager.enable(fixture.id));

        assertEquals(ModuleState.FAILED, manager.state(fixture.id));
        assertTrue(registry.find("music").isEmpty());
    }

    @Test
    void aDisabledModuleCannotRunItsCommand() {
        Fixture fixture = fixture("radio");
        register(fixture);
        manager.enable(fixture.id);
        Source source = new Source(true, "test.cmd");
        assertEquals(DispatchResult.EXECUTED, registry.dispatch(new CommandInvocation(
                "cmd-radio", List.of(), source)));

        manager.disable(fixture.id);

        assertEquals(DispatchResult.UNKNOWN, registry.dispatch(new CommandInvocation(
                "cmd-radio", List.of(), source)));
        assertTrue(fixture.events.stream().filter(event -> event.equals("run")).count() == 1,
                "the handler ran exactly once, before the disable");
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private Fixture fixture(String name) {
        return new Fixture(name);
    }

    private void register(Fixture fixture) {
        manager.register(new ModuleDescriptor(fixture.id, "Test " + fixture.id.name(), "1.0.0",
                "test module", List.of(), Set.of()), () -> new TestModule(fixture));
    }

    private static final class Fixture {
        private final ModuleId id;
        private final List<String> events = new ArrayList<>();
        private String commandName;
        private boolean failAfterRegister;
        private int enableCount;

        private Fixture(String name) {
            this.id = ModuleId.core(name);
            this.commandName = "cmd-" + name;
        }

        private int moduleCount() {
            return enableCount;
        }
    }

    private static final class TestModule implements TofeModule {

        private final Fixture fixture;

        private TestModule(Fixture fixture) {
            this.fixture = fixture;
        }

        @Override
        public ModuleDescriptor descriptor() {
            return new ModuleDescriptor(fixture.id, "Test " + fixture.id.name(), "1.0.0",
                    "test module", List.of(), Set.of());
        }

        @Override
        public void onEnable(ModuleContext context) {
            fixture.enableCount++;
            fixture.events.add("enable");
            context.commands().register(CommandSpec.builder(fixture.commandName)
                    .description("Test command")
                    .permission("test.cmd")
                    .handler(invocation -> fixture.events.add("run"))
                    .subcommand(Subcommand.of("sub", "A subcommand",
                            invocation -> fixture.events.add("sub")))
                    .build());
            if (fixture.failAfterRegister) {
                throw new IllegalStateException("boom");
            }
        }

        @Override
        public void onDisable(ModuleContext context) {
            fixture.events.add("disable");
        }
    }

    private record Source(boolean player, String... permissions) implements CommandSource {

        @Override
        public String name() {
            return "tester";
        }

        @Override
        public boolean hasPermission(String permission) {
            return List.of(permissions).contains(permission);
        }

        @Override
        public void sendMessage(String message) {
        }

        @Override
        public boolean isPlayer() {
            return player;
        }
    }

    private static final class RecordingBackend implements CommandBackend {

        private final List<List<String>> snapshots = new ArrayList<>();

        @Override
        public void sync(List<CommandSpec> commands) {
            snapshots.add(commands.stream().map(CommandSpec::name).toList());
        }

        private List<String> last() {
            return snapshots.isEmpty() ? List.of() : snapshots.get(snapshots.size() - 1);
        }
    }
}
