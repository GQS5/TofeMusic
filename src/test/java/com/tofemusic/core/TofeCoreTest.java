package com.tofemusic.core;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.config.ModuleConfigurationException;
import com.tofemusic.core.mode.MusicMode;
import com.tofemusic.core.mode.MusicModeService;
import com.tofemusic.core.module.ModuleStartupException;
import com.tofemusic.core.module.ModuleState;
import com.tofemusic.modules.group.GroupModule;
import com.tofemusic.modules.individual.IndividualModule;
import com.tofemusic.test.TestSongs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TofeCoreTest {

    @TempDir
    Path temp;

    private final Logger logger = Logger.getLogger("tofe-core-test");

    @BeforeEach
    void quietLogger() {
        logger.setLevel(Level.OFF);
    }

    private TofeCore core(CoreConfig config) {
        return new TofeCore(config, temp, new TestSongs.FakePlatform(), musicApi(), null, logger);
    }

    private TofeCore coreWithModes(CoreConfig config) {
        TofeCore core = core(config);
        core.register(IndividualModule.DESCRIPTOR,
                () -> new TestModeModule(IndividualModule.DESCRIPTOR, MusicMode.INDIVIDUAL));
        core.register(GroupModule.DESCRIPTOR,
                () -> new TestModeModule(GroupModule.DESCRIPTOR, MusicMode.GROUP));
        return core;
    }

    @Test
    void individualModeIsEnabledByDefault() throws Exception {
        try (TofeCore core = coreWithModes(CoreConfig.defaults())) {
            core.start();

            assertTrue(core.isRunning());
            assertEquals(MusicMode.INDIVIDUAL, core.services().require(MusicModeService.class).mode());
            assertTrue(core.modules().isEnabled(MusicMode.INDIVIDUAL.moduleId()));
            assertFalse(core.modules().isEnabled(MusicMode.GROUP.moduleId()));
            assertTrue(Files.isDirectory(temp.resolve("data")), "the shared storage root exists");
        }
    }

    @Test
    void groupModeIsEnabledWhenConfigured() throws Exception {
        try (TofeCore core = coreWithModes(new CoreConfig(false, true, "data"))) {
            core.start();
            assertEquals(MusicMode.GROUP, core.services().require(MusicModeService.class).mode());
        }
    }

    @Test
    void bothModesRefuseToStartBeforeAnythingIsAllocated() {
        TofeCore core = coreWithModes(new CoreConfig(true, true, "data"));

        ModuleConfigurationException error = assertThrows(ModuleConfigurationException.class, core::start);

        assertTrue(error.getMessage().contains("both"), error.getMessage());
        assertFalse(core.isRunning());
        assertFalse(Files.exists(temp.resolve("data")), "validation happens before storage starts");
        core.shutdown();
    }

    @Test
    void noModeRefusesToStart() {
        TofeCore core = coreWithModes(new CoreConfig(false, false, "data"));
        assertThrows(ModuleConfigurationException.class, core::start);
        assertFalse(core.isRunning());
        core.shutdown();
    }

    @Test
    void aMissingModeModuleFailsStartup() {
        try (TofeCore core = core(CoreConfig.defaults())) {
            assertThrows(ModuleStartupException.class, core::start);
            assertFalse(core.isRunning());
        }
    }

    @Test
    void aFailingModeModuleFailsStartupAndIsCleanedUp() {
        TofeCore core = core(CoreConfig.defaults());
        core.register(IndividualModule.DESCRIPTOR, () -> {
            throw new IllegalStateException("boom");
        });

        ModuleStartupException error = assertThrows(ModuleStartupException.class, core::start);

        assertTrue(error.getMessage().contains("boom"), error.getMessage());
        assertEquals(ModuleState.FAILED, core.modules().state(MusicMode.INDIVIDUAL.moduleId()));
        assertFalse(core.isRunning());
        core.shutdown();
    }

    @Test
    void shutdownIsIdempotent() throws Exception {
        TofeCore core = coreWithModes(CoreConfig.defaults());
        core.start();

        core.shutdown();
        core.shutdown();

        assertTrue(core.modules().isShutdown());
        assertTrue(core.storage().isClosed());
        assertFalse(core.isRunning());
    }

    @Test
    void storageDirectoryCannotEscapeThePluginFolder() {
        assertThrows(IllegalArgumentException.class, () -> new CoreConfig(true, false, "../outside"));
        assertThrows(IllegalArgumentException.class, () -> new CoreConfig(true, false,
                java.nio.file.Paths.get("").toAbsolutePath().toString()));
    }

    /** A mode module without the Individual/Group feature wiring, for core tests. */
    private record TestModeModule(com.tofemusic.core.module.ModuleDescriptor descriptor,
                                  MusicMode mode) implements com.tofemusic.core.module.TofeModule {
        @Override
        public void onEnable(com.tofemusic.core.module.ModuleContext context) {
            context.provide(MusicModeService.class, () -> mode);
        }
    }

    private static MusicAPI musicApi() {
        return (MusicAPI) Proxy.newProxyInstance(
                MusicAPI.class.getClassLoader(),
                new Class<?>[]{MusicAPI.class},
                (proxy, method, args) -> {
                    Class<?> type = method.getReturnType();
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
                    return null;
                });
    }
}
