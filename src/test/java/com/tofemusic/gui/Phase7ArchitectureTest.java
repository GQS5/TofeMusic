package com.tofemusic.gui;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Phase 7 architecture guardrails (spec 13). The GUI is a presentation layer:
 * it reaches playback only through module services, identifies its
 * inventories by holder (not title), never blocks on futures, and keeps Group
 * controls out of the player screens.
 */
class Phase7ArchitectureTest {

    private static final Path GUI = Paths.get(System.getProperty("user.dir"), "src/main/java/com/tofemusic/gui");

    private static List<Path> files(Path root) {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Source without comments, so documentation may name what code must not use. */
    private static String code(Path file) {
        return read(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    private static List<String> offenders(Path root, Pattern pattern) {
        return files(root).stream()
                .filter(f -> pattern.matcher(code(f)).find())
                .map(f -> GUI.relativize(f).toString())
                .collect(Collectors.toList());
    }

    @Test
    void theGuiNeverTouchesTheEngineOrTheDispatcher() {
        assumeTrue(Files.isDirectory(GUI));
        List<String> bad = offenders(GUI, Pattern.compile("PlaybackEngine|PlaybackDispatcher|com\\.tofemusic\\.engine"));
        assertTrue(bad.isEmpty(), "engine/dispatcher use in the GUI: " + bad);
    }

    @Test
    void theGuiNeverPlaysThroughTheLegacyApis() {
        assumeTrue(Files.isDirectory(GUI));
        // MusicAPI / PlaylistAPI control calls: playback goes through IndividualPlaybackService.
        Pattern legacy = Pattern.compile("musicAPI\\.(play|stop|pause|resume|setRepeat|playSong)\\(|"
                + "playlistAPI\\.(play|next|previous|stop|skip)\\w*\\(");
        List<String> bad = offenders(GUI, legacy);
        assertTrue(bad.isEmpty(), "legacy playback calls in the GUI: " + bad);
    }

    @Test
    void listenersAndControllersNeverBlockOnFutures() {
        assumeTrue(Files.isDirectory(GUI));
        Pattern futureVar = Pattern.compile("(?:Completable)?Future<.*?>\\s+(\\w+)\\s*[=;]");
        List<String> bad = new java.util.ArrayList<>();
        for (Path file : files(GUI)) {
            String source = code(file);
            if (Pattern.compile("\\.join\\(\\)|\\.get\\(\\s*\\d+\\s*,").matcher(source).find()) {
                bad.add(GUI.relativize(file) + " (join/timed get)");
            }
            java.util.regex.Matcher m = futureVar.matcher(source);
            while (m.find()) {
                if (Pattern.compile("\\b" + m.group(1) + "\\.get\\(").matcher(source).find()) {
                    bad.add(GUI.relativize(file) + " (" + m.group(1) + ".get())");
                }
            }
        }
        assertTrue(bad.isEmpty(), "blocking future waits in the GUI: " + bad);
    }

    @Test
    void inventoriesAreIdentifiedByHolderNotByTitle() {
        assumeTrue(Files.isDirectory(GUI));
        List<String> bad = offenders(GUI, Pattern.compile("getTitle\\(|\\.title\\(\\)\\.equals"));
        assertTrue(bad.isEmpty(), "title-based GUI identity: " + bad);
        String listener = code(GUI.resolve("input/GuiEventListener.java"));
        assertTrue(listener.contains("GuiHolder"), "the listener decides ownership by holder");
        assertTrue(listener.contains("InventoryDragEvent"), "drags are cancelled too");
    }

    @Test
    void playerScreensOfferNoGroupControls() {
        assumeTrue(Files.isDirectory(GUI));
        List<String> bad = offenders(GUI.resolve("view"),
                Pattern.compile("AdminRegionOp|AdminOp\\.|GroupPlaybackService|DefaultMusicService"));
        assertTrue(bad.isEmpty(), "Group controls in player views: " + bad);
        String player = code(GUI.resolve("PlayerGuiController.java"));
        assertTrue(!Pattern.compile("\\.(start|stop|next|previous|assignPlaylist|setMode|setSilent|deleteRegion)"
                + "\\(\\s*(name|region)").matcher(player).find(), "the player controller never drives a region");
    }

    @Test
    void groupMutationsLiveOnlyInTheAdminController() {
        assumeTrue(Files.isDirectory(GUI));
        Pattern mutations = Pattern.compile("\\.(createRegion|deleteRegion|assignPlaylist|setGlobalPlaylist|"
                + "setWorldPlaylist|clearGlobalPlaylist|clearWorldPlaylist|setFadeMillis)\\(");
        List<String> bad = offenders(GUI, mutations).stream()
                .filter(f -> !f.endsWith("AdminGuiController.java"))
                .collect(Collectors.toList());
        assertTrue(bad.isEmpty(), "Group/Default mutations outside the admin controller: " + bad);
    }

    @Test
    void theOldDirectControllerIsGone() {
        assumeTrue(Files.isDirectory(GUI));
        assertTrue(!Files.exists(GUI.resolve("GuiController.java")), "GuiController was replaced by PlayerGuiController");
    }

    @Test
    void playlistManagementAndSearchStayRemoved() {
        assumeTrue(Files.isDirectory(GUI));
        List<String> bad = offenders(GUI.resolve("view"), Pattern.compile("class \\w*(Playlist|Search)\\w*View"));
        assertTrue(bad.isEmpty(), "0.9.0 removed playlist/search screens on purpose: " + bad);
    }
}
