package com.tofemusic.core;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Source-level guardrails for the modular core:
 * <ul>
 *   <li>Core never depends on a module implementation or on the GUI;</li>
 *   <li>modules never reach into the playback engine internals;</li>
 *   <li>Core talks to playback only through the public engine contracts;</li>
 *   <li>the module/command/mode/service core stays free of Bukkit types.</li>
 * </ul>
 */
class CoreArchitectureTest {

    private static final Path MAIN = Paths.get(System.getProperty("user.dir"), "src/main/java");

    @Test
    void coreNeverImportsModuleOrGuiCode() throws IOException {
        assumeTrue(Files.isDirectory(MAIN), "source tree not available");
        List<String> offenders = files(MAIN.resolve("com/tofemusic/core")).stream()
                .filter(file -> content(file).contains("import com.tofemusic.modules")
                        || content(file).contains("import com.tofemusic.gui"))
                .map(CoreArchitectureTest::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(), "core must not depend on modules or the GUI: " + offenders);
    }

    @Test
    void modulesNeverImportEngineInternals() throws IOException {
        assumeTrue(Files.isDirectory(MAIN), "source tree not available");
        List<String> offenders = files(MAIN.resolve("com/tofemusic/modules")).stream()
                .filter(file -> content(file).contains("import com.tofemusic.engine"))
                .map(CoreArchitectureTest::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(), "modules must use the engine contract, never its internals: " + offenders);
    }

    @Test
    void coreTalksToPlaybackOnlyThroughPublicContracts() throws IOException {
        assumeTrue(Files.isDirectory(MAIN), "source tree not available");
        List<String> offenders = new ArrayList<>();
        for (Path file : files(MAIN.resolve("com/tofemusic/core"))) {
            String text = content(file);
            if (text.contains("PlaybackDispatcher") || text.contains("SessionState")
                    || text.contains("import com.tofemusic.engine")) {
                offenders.add(relative(file));
            }
        }
        assertTrue(offenders.isEmpty(), "core must not touch engine internals: " + offenders);
    }

    @Test
    void moduleCommandModeAndServiceCoreStayBukkitFree() throws IOException {
        assumeTrue(Files.isDirectory(MAIN), "source tree not available");
        List<String> offenders = new ArrayList<>();
        for (String packageDir : List.of("module", "command", "mode", "service")) {
            Path dir = MAIN.resolve("com/tofemusic/core").resolve(packageDir);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            for (Path file : files(dir)) {
                if (content(file).contains("import org.bukkit")) {
                    offenders.add(relative(file));
                }
            }
        }
        assertTrue(offenders.isEmpty(), "these core packages must stay Bukkit-free: " + offenders);
    }

    private static List<Path> files(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(path -> path.toString().endsWith(".java")).collect(Collectors.toList());
        }
    }

    private static String content(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static String relative(Path file) {
        Path base = Paths.get(System.getProperty("user.dir"), "src/main/java");
        return base.relativize(file).toString().replace(File.separatorChar, '/');
    }
}
