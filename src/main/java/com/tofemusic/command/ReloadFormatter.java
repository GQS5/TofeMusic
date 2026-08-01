package com.tofemusic.command;

import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Renders the {@code /music reload} summary: the song count before and after
 * the scan (with how many were added/removed, or "(unchanged)"), confirmation
 * that the parsed-song cache was refreshed, and whether any playback sessions
 * are active. Pure so it can be unit-tested.
 */
public final class ReloadFormatter {

    private ReloadFormatter() {
    }

    public static List<String> format(Messages messages, Set<String> before, Set<String> after,
                                      int activeSessionCount) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("reload.complete"));
        if (before.equals(after)) {
            lines.add(messages.format("reload.songs-unchanged", "count", Integer.toString(after.size())));
        } else {
            lines.add(messages.format("reload.songs",
                    "before", Integer.toString(before.size()),
                    "after", Integer.toString(after.size()),
                    "added", Integer.toString(countOnlyIn(after, before)),
                    "removed", Integer.toString(countOnlyIn(before, after))));
        }
        lines.add(messages.format("reload.cache", "value", messages.get("reload.cache-refreshed")));
        String playback = activeSessionCount > 0
                ? messages.format("reload.playing-unaffected", "count", Integer.toString(activeSessionCount))
                : messages.get("reload.playing-none");
        lines.add(messages.format("reload.playing", "value", playback));
        return lines;
    }

    private static int countOnlyIn(Set<String> a, Set<String> b) {
        int count = 0;
        for (String value : a) {
            if (!b.contains(value)) {
                count++;
            }
        }
        return count;
    }
}
