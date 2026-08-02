package com.tofemusic.gui;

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
 * Source-level architecture guardrails for the playlist GUI:
 * <ul>
 *   <li>no {@code com.tofemusic.engine.*} import may ever appear in the GUI;</li>
 *   <li>the only {@code runRepeating} inside the GUI is the single global
 *       {@code GuiTicker};</li>
 *   <li>Bukkit imports are confined to the thin glue layer (render, input and
 *       the gui root classes); the menu model, views, search and the ux package
 *       stay pure.</li>
 * </ul>
 */
class GuiPlaylistArchitectureTest {

    private static final Path GUI = Paths.get(System.getProperty("user.dir"), "src/main/java/com/tofemusic/gui");

    @Test
    void guiNeverImportsEngineInternals() throws IOException {
        assumeTrue(Files.isDirectory(GUI), "source tree not available (tests must run from the project root)");
        List<String> offenders = allFiles(GUI).stream()
                .filter(f -> content(f).contains("import com.tofemusic.engine"))
                .map(GuiPlaylistArchitectureTest::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(), "engine imports in the GUI: " + offenders);
    }

    @Test
    void runRepeatingOnlyInTheSharedGuiTicker() throws IOException {
        assumeTrue(Files.isDirectory(GUI), "source tree not available (tests must run from the project root)");
        List<String> offenders = allFiles(GUI).stream()
                .filter(f -> !"GuiTicker.java".equals(f.getFileName().toString()))
                .filter(f -> content(f).contains("runRepeating("))
                .map(GuiPlaylistArchitectureTest::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(),
                "runRepeating outside the single GUI ticker (no per-player tasks): " + offenders);
    }

    @Test
    void viewsAndMenuArePureOfBukkit() throws IOException {
        assumeTrue(Files.isDirectory(GUI), "source tree not available (tests must run from the project root)");
        List<String> offenders = new ArrayList<>();
        for (String packageDir : List.of("view", "menu", "search", "ux")) {
            Path dir = GUI.resolve(packageDir);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            List<Path> files;
            try (Stream<Path> stream = Files.list(dir)) {
                files = stream.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
            }
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.equals("BukkitOverlayDisplay.java") || name.equals("BukkitActionBarDisplay.java")) {
                    continue;
                }
                assertFalse(content(file).contains("import org.bukkit"),
                        relative(file) + " is a pure class but imports Bukkit");
            }
        }
    }

    private static List<Path> allFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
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
