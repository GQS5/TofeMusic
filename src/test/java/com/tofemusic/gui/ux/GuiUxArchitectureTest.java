package com.tofemusic.gui.ux;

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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Source-level architecture guardrails for the overlay feature:
 * <ul>
 *   <li>runRepeating may only appear in GuiTicker (the one global ticker) and
 *       the engine's PlaybackScheduler;</li>
 *   <li>everything in gui.ux except the Bukkit display adapter stays pure
 *       (no Bukkit imports, no engine imports).</li>
 * </ul>
 */
class GuiUxArchitectureTest {

    private static final Path MAIN = Paths.get(System.getProperty("user.dir"), "src/main/java");
    private static final Path UX = MAIN.resolve("com/tofemusic/gui/ux");

    @Test
    void onlyApprovedLocationsUseRunRepeating() throws IOException {
        assumeTrue(Files.isDirectory(MAIN), "source tree not available (tests must run from the project root)");

        List<String> offenders = new ArrayList<>();
        List<Path> files;
        try (Stream<Path> stream = Files.walk(MAIN)) {
            files = stream.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        for (Path file : files) {
            String relative = MAIN.relativize(file).toString().replace(File.separatorChar, '/');
            String content = Files.readString(file);
            boolean approved = relative.equals("com/tofemusic/gui/ux/GuiTicker.java")
                    || relative.equals("com/tofemusic/engine/PlaybackScheduler.java")
                    || relative.startsWith("com/tofemusic/platform/");
            if (content.contains("runRepeating(") && !approved) {
                offenders.add(relative);
            }
        }
        assertTrue(offenders.isEmpty(),
                "runRepeating outside the approved ticker locations: " + offenders);
    }

    @Test
    void everyUxClassIsEitherTheBukkitAdapterOrPure() throws IOException {
        assumeTrue(Files.isDirectory(UX), "source tree not available (tests must run from the project root)");

        List<Path> files;
        try (Stream<Path> stream = Files.list(UX)) {
            files = stream.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        }
        assertFalse(files.isEmpty(), "gui.ux must contain the overlay classes");
        for (Path file : files) {
            String name = file.getFileName().toString();
            String content = Files.readString(file);
            if (name.equals("BukkitOverlayDisplay.java") || name.equals("BukkitActionBarDisplay.java")) {
                assertTrue(content.contains("import org.bukkit"),
                        name + " is the display adapter and must hold the Bukkit imports");
            } else {
                assertFalse(content.contains("import org.bukkit"), name + " is a pure class but imports Bukkit");
                assertFalse(content.contains("import com.tofemusic.engine"),
                        name + " is a pure class but imports engine internals");
            }
        }
    }
}
