package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReloadFormatterTest {

    private final Messages messages = Messages.defaults();

    @Test
    void headerIsFirstLine() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a"), Set.of("b"), 0);
        assertTrue(strip(lines.get(0)).contains("Reload complete"));
    }

    @Test
    void unchangedLibraryShowsCountAndNoDiff() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a", "b"), Set.of("b", "a"), 0);
        String joined = strip(String.join("\n", lines));
        assertTrue(joined.contains("Songs: 2"));
        assertTrue(joined.contains("unchanged"));
        assertFalse(joined.contains("added"));
        assertFalse(joined.contains("removed"));
    }

    @Test
    void changedLibraryShowsBeforeAfterAndDiff() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a", "b"), Set.of("a", "c", "d", "e"), 0);
        String joined = strip(String.join("\n", lines));
        assertTrue(joined.contains("Songs: 2 → 4"));
        assertTrue(joined.contains("+3"));
        assertTrue(joined.contains("-1"));
    }

    @Test
    void additionsAndRemovalsAreComputedIndependently() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a", "b"), Set.of("a", "c"), 0);
        String joined = strip(String.join("\n", lines));
        assertTrue(joined.contains("+1"));
        assertTrue(joined.contains("-1"));

        List<String> onlyAdded = ReloadFormatter.format(messages, Set.of("a"), Set.of("a", "b", "c"), 0);
        String addedJoined = strip(String.join("\n", onlyAdded));
        assertTrue(addedJoined.contains("+2"));
        assertTrue(addedJoined.contains("-0"));
    }

    @Test
    void cacheLineAlwaysPresent() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a"), Set.of("a"), 0);
        String joined = strip(String.join("\n", lines));
        assertTrue(joined.contains("Cache"));
        assertTrue(joined.contains("refreshed"));
    }

    @Test
    void activeSessionsReportUnaffectedCount() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a"), Set.of("a"), 3);
        assertTrue(strip(lines.get(lines.size() - 1)).contains("3 session(s) unaffected"));
    }

    @Test
    void noActiveSessionsReportNone() {
        List<String> lines = ReloadFormatter.format(messages, Set.of("a"), Set.of("a"), 0);
        assertTrue(strip(lines.get(lines.size() - 1)).contains("none"));
    }

    private static String strip(String line) {
        return line.replaceAll("\u00A7.", "");
    }
}
