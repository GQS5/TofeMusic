package com.tofemusic.gui;

import org.junit.jupiter.api.Test;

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
 * Source-level architecture guardrails for the settings feature:
 * <ul>
 *   <li>the {@code com.tofemusic.settings} package never imports the GUI or the
 *       engine (it is an independent data concern);</li>
 *   <li>the settings package stays Bukkit-free (pure data + daemon I/O);</li>
 *   <li>{@code runRepeating} is still confined to the single global
 *       {@code GuiTicker} (no new schedulers, no per-player tasks);</li>
 *   <li>the GUI consumes settings only through the public surface
 *       ({@code SettingsAPI}/{@code PlayerSettings}/{@code SettingKey}) and
 *       never touches the store or the YAML codec.</li>
 * </ul>
 */
class GuiSettingsArchitectureTest {

    private static final Path ROOT = Paths.get(System.getProperty("user.dir"), "src/main/java/com/tofemusic");
    private static final Path SETTINGS = ROOT.resolve("settings");
    private static final Path GUI = ROOT.resolve("gui");

    @Test
    void settingsNeverImportsGuiOrEngine() throws IOException {
        assumeTrue(Files.isDirectory(SETTINGS), "source tree not available (tests must run from the project root)");
        List<String> offenders = allFiles(SETTINGS).stream()
                .filter(f -> content(f).contains("import com.tofemusic.gui")
                        || content(f).contains("import com.tofemusic.engine"))
                .map(this::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(), "settings must not depend on gui or engine: " + offenders);
    }

    @Test
    void settingsIsPureOfBukkit() throws IOException {
        assumeTrue(Files.isDirectory(SETTINGS), "source tree not available (tests must run from the project root)");
        List<String> offenders = allFiles(SETTINGS).stream()
                .filter(f -> content(f).contains("import org.bukkit"))
                .map(this::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(), "settings must be Bukkit-free (persistence is a daemon thread): " + offenders);
    }

    @Test
    void noNewRepeatingTasksAnywhere() throws IOException {
        assumeTrue(Files.isDirectory(GUI), "source tree not available (tests must run from the project root)");
        List<String> offenders = new ArrayList<>();
        for (Path packageDir : List.of(GUI, SETTINGS)) {
            for (Path file : allFiles(packageDir)) {
                if ("GuiTicker.java".equals(file.getFileName().toString())) {
                    continue;
                }
                if (content(file).contains("runRepeating(")) {
                    offenders.add(relative(file));
                }
            }
        }
        assertTrue(offenders.isEmpty(),
                "runRepeating outside the single GUI ticker (no new schedulers or per-player tasks): " + offenders);
    }

    @Test
    void guiConsumesSettingsOnlyThroughThePublicSurface() throws IOException {
        assumeTrue(Files.isDirectory(GUI), "source tree not available (tests must run from the project root)");
        List<String> offenders = allFiles(GUI).stream()
                .filter(f -> content(f).contains("import com.tofemusic.settings"))
                .filter(f -> content(f).contains("SettingsStore")
                        || content(f).contains("SettingsYaml")
                        || content(f).contains("SettingsFormatException")
                        || content(f).contains("SettingsService"))
                .map(this::relative)
                .collect(Collectors.toList());
        assertTrue(offenders.isEmpty(),
                "the GUI may only see the settings public surface (SettingsAPI/PlayerSettings/SettingKey): "
                        + offenders);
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

    private String relative(Path file) {
        return ROOT.getParent().relativize(file).toString().replace(java.io.File.separatorChar, '/');
    }
}
