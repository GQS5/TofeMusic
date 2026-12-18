package com.tofemusic.gui;

import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.DefaultMusicResult;
import com.tofemusic.modules.group.GroupResult;
import com.tofemusic.modules.individual.IndividualResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Every message the GUI can send or render exists in messages.yml, including
 * one for every rejection reason of the services it drives (spec 13).
 */
class GuiMessageCoverageTest {

    private static final Messages MESSAGES = Messages.defaults();
    private static final Path GUI = Paths.get(System.getProperty("user.dir"), "src/main/java/com/tofemusic/gui");

    private static boolean has(String key) {
        return !MESSAGES.get(key).equals(key);
    }

    @Test
    void everyIndividualRejectionHasAMessage() {
        for (IndividualResult.Reason reason : IndividualResult.Reason.values()) {
            String text = GuiFeedback.individual(MESSAGES, new IndividualResult.Rejected(reason, "x"));
            assertTrue(!text.contains("individual.errors.") && !text.contains("gui.feedback."), reason + ": " + text);
        }
    }

    @Test
    void everyGroupRejectionHasAMessage() {
        for (GroupResult.Reason reason : GroupResult.Reason.values()) {
            assertTrue(has("group.errors." + GuiFeedback.kebab(reason.name())), reason.name());
        }
    }

    @Test
    void everyDefaultMusicRejectionHasAMessage() {
        for (DefaultMusicResult.Reason reason : DefaultMusicResult.Reason.values()) {
            assertTrue(has("group.default.errors." + GuiFeedback.kebab(reason.name())), reason.name());
        }
    }

    @Test
    void everyLiteralGuiKeyInTheSourceExists() throws IOException {
        assumeTrue(Files.isDirectory(GUI));
        Pattern literal = Pattern.compile("\"((?:gui|individual|group|errors)\\.[a-z0-9.\\-]+[a-z0-9])\"");
        TreeSet<String> missing = new TreeSet<>();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(GUI)) {
            walk.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        for (Path file : files) {
            String source;
            try {
                source = Files.readString(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            Matcher m = literal.matcher(source);
            while (m.find()) {
                String key = m.group(1);
                if (!has(key)) {
                    missing.add(key + " (" + file.getFileName() + ")");
                }
            }
        }
        assertTrue(missing.isEmpty(), "message keys missing from messages.yml: " + missing);
    }
}
