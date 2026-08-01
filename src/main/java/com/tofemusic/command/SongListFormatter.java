package com.tofemusic.command;

import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders {@code /music list} with pagination. Pure so it can be unit-tested.
 * Returns an empty page message when the library is empty, the requested page
 * clamped to a valid range, and a page footer when more than one page exists.
 */
public final class SongListFormatter {

    private SongListFormatter() {
    }

    public static List<String> format(Messages messages, List<String> songs, int page, int pageSize) {
        if (songs.isEmpty()) {
            return List.of(messages.format("list.empty"));
        }
        int perPage = Math.max(1, pageSize);
        int pages = (songs.size() + perPage - 1) / perPage;
        int current = Math.min(Math.max(1, page), pages);

        int from = (current - 1) * perPage;
        int to = Math.min(songs.size(), from + perPage);

        List<String> lines = new ArrayList<>();
        lines.add(messages.format("list.header", "count", Integer.toString(songs.size())));
        for (int i = from; i < to; i++) {
            lines.add(messages.format("list.entry", "song", songs.get(i)));
        }
        if (pages > 1) {
            if (current < pages) {
                lines.add(messages.format("list.page",
                        "page", Integer.toString(current),
                        "pages", Integer.toString(pages),
                        "next", Integer.toString(current + 1)));
            } else {
                lines.add(messages.format("list.page-last",
                        "page", Integer.toString(current),
                        "pages", Integer.toString(pages)));
            }
        }
        return lines;
    }
}
