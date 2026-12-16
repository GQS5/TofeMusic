package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders {@code /music info <song>} output from an immutable {@link Song}.
 * Pure so it can be unit-tested. All units and labels come from {@link Messages}.
 */
public final class SongInfoFormatter {

    private SongInfoFormatter() {
    }

    public static List<String> format(Messages messages, Song song, boolean cached) {
        SongMetadata meta = song.metadata();

        List<String> lines = new ArrayList<>();
        lines.add(messages.format("info.header", "song", song.id()));
        lines.add(messages.format("info.title", "value", titleOrId(meta, song)));
        lines.add(messages.format("info.author", "value", author(meta, messages)));
        lines.add(messages.format("info.length-line", "value", formatDuration(messages, song.durationSeconds())));
        lines.add(messages.format("info.tempo", "value", String.format("%.2f", meta.tempoTicksPerSecond())));
        lines.add(messages.format("info.notes", "value", Integer.toString(song.noteCount())));
        lines.add(messages.format("info.loop-line", "value", loop(messages, meta)));
        lines.add(messages.format("info.format", "value", Integer.toString(meta.formatVersion())));
        lines.add(messages.format("info.cache-line", "value", cached
                ? messages.get("info.cache.cached")
                : messages.get("info.cache.not-cached")));
        return lines;
    }

    private static String titleOrId(SongMetadata meta, Song song) {
        return meta.title().isEmpty() ? song.id() : meta.title();
    }

    private static String author(SongMetadata meta, Messages messages) {
        return meta.author().isEmpty() ? messages.get("info.unknown-author") : meta.author();
    }

    private static String loop(Messages messages, SongMetadata meta) {
        if (!meta.loop()) {
            return messages.get("info.loop.off");
        }
        if (meta.maxLoopCount() <= 0) {
            return messages.get("info.loop.infinite");
        }
        return messages.format("info.loop.count", "max", Integer.toString(meta.maxLoopCount()));
    }

    static String formatDuration(Messages messages, double seconds) {
        long total = Math.round(seconds);
        long minutes = total / 60;
        long secs = total % 60;
        if (minutes > 0) {
            return messages.format("info.length.minutes", "m", Long.toString(minutes), "s", Long.toString(secs));
        }
        return messages.format("info.length.seconds", "s", Long.toString(secs));
    }
}
