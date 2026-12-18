package com.tofemusic.core.module;

import com.tofemusic.core.ModuleEnvironment;
import com.tofemusic.core.command.ModuleCommandRegistry;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.service.ServiceRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleManagerTest {

    interface Marker {
        String value();
    }

    private final Logger logger = Logger.getLogger("module-manager-test");
    private final ServiceRegistry services = new ServiceRegistry();
    private final ModuleCommandRegistry commands = new ModuleCommandRegistry();
    private final List<String> globalEvents = new ArrayList<>();
    private final ModuleManager manager = new ModuleManager(new ModuleEnvironment(
            CoreConfig.defaults(), null, null, commands, services, null, logger));

    @BeforeEach
    void quietLogger() {
        logger.setLevel(Level.OFF);
    }

    @Test
    void aClosedContextCannotRegisterCommands() {
        Fixture a = fixture("alpha");
        register(a);
        manager.enable(a.id);
        ModuleContext context = manager.context(a.id).orElseThrow();
        manager.disable(a.id);

        // A late callback of a disabled module must not add a reachable route (R-26).
        assertThrows(IllegalStateException.class, () -> context.commands().register(
                com.tofemusic.core.command.CommandSpec.builder("zombie").build()));
        assertTrue(commands.commandsOf(a.id).isEmpty());
        assertTrue(commands.all().stream().noneMatch(spec -> spec.name().equals("zombie")));
    }

    @Test
    void registrationStartsInLoadedState() {
        Fixture a = fixture("alpha");
        register(a);

        assertEquals(ModuleState.LOADED, manager.state(a.id));
        assertFalse(manager.isEnabled(a.id));
        assertTrue(manager.enabled().isEmpty());
        assertTrue(manager.module(a.id).isEmpty());
        assertTrue(manager.lastFailure(a.id).isEmpty());
    }

    @Test
    void enablingActivatesTheModuleAndItsServices() {
        Fixture a = fixture("alpha");
        register(a);

        manager.enable(a.id);

        assertEquals(ModuleState.ENABLED, manager.state(a.id));
        assertEquals(List.of("enable:alpha"), a.events);
        assertEquals("marker-alpha", services.require(Marker.class).value());
        assertTrue(manager.module(a.id).isPresent());
        assertTrue(manager.context(a.id).orElseThrow().isActive());
    }

    @Test
    void disablingReleasesResourcesAndServices() {
        Fixture a = fixture("alpha");
        register(a);
        manager.enable(a.id);
        ModuleContext context = manager.context(a.id).orElseThrow();

        manager.disable(a.id);

        assertEquals(ModuleState.DISABLED, manager.state(a.id));
        assertEquals(1, a.disableCount);
        assertEquals(1, a.resourceCloseCount);
        assertEquals(List.of("enable:alpha", "disable:alpha", "resource:alpha"), a.events,
                "onDisable runs before the context releases resources");
        assertTrue(services.find(Marker.class).isEmpty(), "services of a disabled module are gone");
        assertTrue(manager.module(a.id).isEmpty());
        assertFalse(context.isActive());
    }

    @Test
    void doubleEnableAndDoubleDisableAreIdempotent() {
        Fixture a = fixture("alpha");
        register(a);

        manager.enable(a.id);
        manager.enable(a.id);
        assertEquals(1, a.enableCount, "enable runs once");

        manager.disable(a.id);
        manager.disable(a.id);
        assertEquals(1, a.disableCount, "disable runs once");
        assertEquals(1, a.resourceCloseCount, "resources close once");
    }

    @Test
    void dependenciesEnableBeforeTheirDependents() {
        Fixture base = fixture("base");
        Fixture feature = fixture("feature");
        base.providesService = false;
        feature.dependencies.add(base.id);
        register(feature);
        register(base);

        manager.enable(feature.id);

        assertEquals(List.of(base.id, feature.id), manager.activationHistory());
        assertTrue(manager.isEnabled(base.id));
        assertTrue(manager.isEnabled(feature.id));
    }

    @Test
    void missingDependencyIsRecordedAsFailure() {
        Fixture feature = fixture("feature");
        feature.dependencies.add(ModuleId.core("missing"));
        register(feature);

        ModuleException error = assertThrows(ModuleException.class, () -> manager.enable(feature.id));

        assertEquals(ModuleState.FAILED, manager.state(feature.id));
        assertTrue(error.getMessage().contains("missing"), error.getMessage());
        assertEquals(ModuleFailure.Phase.ENABLE, manager.lastFailure(feature.id).orElseThrow().phase());
    }

    @Test
    void circularDependenciesAreRejected() {
        Fixture a = fixture("a");
        Fixture b = fixture("b");
        a.dependencies.add(b.id);
        b.dependencies.add(a.id);
        register(a);
        register(b);

        ModuleException error = assertThrows(ModuleException.class, () -> manager.enable(a.id));

        assertTrue(error.getMessage().contains("Circular"), error.getMessage());
        assertFalse(manager.isEnabled(a.id));
        assertFalse(manager.isEnabled(b.id));
    }

    @Test
    void exclusiveModulesCannotRunTogether() {
        Fixture individual = fixture("individual");
        Fixture group = fixture("group");
        individual.excludes.add(group.id);
        group.excludes.add(individual.id);
        register(individual);
        register(group);

        manager.enable(individual.id);
        ModuleException error = assertThrows(ModuleException.class, () -> manager.enable(group.id));

        assertTrue(error.getMessage().contains("cannot run together"), error.getMessage());
        assertTrue(manager.isEnabled(individual.id), "the first mode keeps running");
        assertFalse(manager.isEnabled(group.id), "no priority is invented");
    }

    @Test
    void enableFailureCleansUpAndCanBeRetried() {
        Fixture a = fixture("alpha");
        a.failNextEnable = true;
        register(a);

        assertThrows(ModuleException.class, () -> manager.enable(a.id));

        assertEquals(ModuleState.FAILED, manager.state(a.id));
        assertEquals(1, a.resourceCloseCount, "the partial activation is released");
        assertTrue(services.find(Marker.class).isEmpty(), "its service is removed");
        assertTrue(manager.lastFailure(a.id).isPresent());

        manager.enable(a.id);
        assertEquals(ModuleState.ENABLED, manager.state(a.id), "a failed module can be retried");
        assertEquals(2, a.enableCount);
    }

    @Test
    void reloadCreatesAFreshInstanceAndReleasesTheOldOne() {
        Fixture a = fixture("alpha");
        register(a);
        manager.enable(a.id);
        TofeModule first = manager.module(a.id).orElseThrow();

        manager.reload(a.id);

        TofeModule second = manager.module(a.id).orElseThrow();
        assertNotSame(first, second, "reload never reuses the old module object");
        assertEquals(ModuleState.ENABLED, manager.state(a.id));
        assertEquals(2, a.enableCount);
        assertEquals(1, a.disableCount);
        assertEquals(1, a.resourceCloseCount, "the old activation was released exactly once");
        assertTrue(services.find(Marker.class).isPresent());
    }

    @Test
    void reloadFailureLeavesTheModuleFailed() {
        Fixture a = fixture("alpha");
        register(a);
        manager.enable(a.id);
        a.failNextEnable = true;

        assertThrows(ModuleException.class, () -> manager.reload(a.id));

        assertEquals(ModuleState.FAILED, manager.state(a.id));
        assertFalse(manager.isEnabled(a.id));
        assertTrue(services.find(Marker.class).isEmpty());
    }

    @Test
    void disableIsRefusedWhileDependentsAreEnabled() {
        Fixture base = fixture("base");
        Fixture feature = fixture("feature");
        base.providesService = false;
        feature.dependencies.add(base.id);
        register(base);
        register(feature);
        manager.enable(feature.id);

        ModuleException error = assertThrows(ModuleException.class, () -> manager.disable(base.id));

        assertTrue(error.getMessage().contains("depend"), error.getMessage());
        assertTrue(manager.isEnabled(base.id));
    }

    @Test
    void shutdownReleasesInReverseDependencyOrder() {
        Fixture a = fixture("a");
        Fixture b = fixture("b");
        Fixture c = fixture("c");
        a.providesService = false;
        b.providesService = false;
        b.dependencies.add(a.id);
        c.dependencies.add(b.id);
        register(a);
        register(b);
        register(c);
        manager.enable(c.id);

        manager.shutdownAll();

        List<String> disables = globalEvents.stream().filter(e -> e.startsWith("disable:")).toList();
        assertEquals(List.of("disable:c", "disable:b", "disable:a"), disables,
                "dependents are released before their dependencies");
        assertTrue(manager.isShutdown());
        assertTrue(manager.enabled().isEmpty());
    }

    @Test
    void shutdownIsIdempotent() {
        Fixture a = fixture("alpha");
        register(a);
        manager.enable(a.id);

        manager.shutdownAll();
        manager.shutdownAll();

        assertEquals(1, a.disableCount);
        assertEquals(1, a.resourceCloseCount);
    }

    @Test
    void duplicateRegistrationIsRejected() {
        Fixture a = fixture("alpha");
        register(a);
        assertThrows(IllegalStateException.class, () -> register(a));
    }

    @Test
    void anExternalModuleCannotOverrideACoreService() {
        Fixture core = fixture("core-feature");
        Fixture external = new Fixture(ModuleId.parse("vendor:extra"), globalEvents);
        register(core);
        register(external);
        manager.enable(core.id);

        assertThrows(ModuleException.class, () -> manager.enable(external.id));

        assertEquals(ModuleState.FAILED, manager.state(external.id));
        assertEquals("marker-core-feature", services.require(Marker.class).value(),
                "the core service is untouched");
        assertTrue(manager.isEnabled(core.id));
    }

    @Test
    void unknownModuleIsAProgrammingError() {
        assertThrows(IllegalArgumentException.class, () -> manager.enable(ModuleId.core("nope")));
    }

    // ------------------------------------------------------------------
    // Fixtures
    // ------------------------------------------------------------------

    private Fixture fixture(String name) {
        return new Fixture(ModuleId.core(name), globalEvents);
    }

    private void register(Fixture fixture) {
        manager.register(new ModuleDescriptor(fixture.id, "Test " + fixture.id.name(), "1.0.0",
                "test module", fixture.dependencies, fixture.excludes),
                () -> new TestModule(fixture));
    }

    private static final class Fixture {

        private final ModuleId id;
        private final List<String> globalEvents;
        private final List<String> events = new ArrayList<>();
        private final List<ModuleId> dependencies = new ArrayList<>();
        private final Set<ModuleId> excludes = new HashSet<>();
        private boolean failNextEnable;
        private boolean providesService = true;
        private int enableCount;
        private int disableCount;
        private int resourceCloseCount;

        private Fixture(ModuleId id, List<String> globalEvents) {
            this.id = id;
            this.globalEvents = globalEvents;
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
                    "test module", fixture.dependencies, fixture.excludes);
        }

        @Override
        public void onEnable(ModuleContext context) {
            fixture.enableCount++;
            fixture.events.add("enable:" + fixture.id.name());
            fixture.globalEvents.add("enable:" + fixture.id.name());
            context.resources().track(() -> {
                fixture.resourceCloseCount++;
                fixture.events.add("resource:" + fixture.id.name());
                fixture.globalEvents.add("resource:" + fixture.id.name());
            });
            if (fixture.failNextEnable) {
                fixture.failNextEnable = false;
                throw new IllegalStateException("boom " + fixture.id);
            }
            if (fixture.providesService) {
                context.provide(Marker.class, () -> "marker-" + fixture.id.name());
            }
        }

        @Override
        public void onDisable(ModuleContext context) {
            fixture.disableCount++;
            fixture.events.add("disable:" + fixture.id.name());
            fixture.globalEvents.add("disable:" + fixture.id.name());
        }
    }
}
