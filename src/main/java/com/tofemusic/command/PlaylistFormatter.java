package com.tofemusic.command;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.Playlist;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaylistSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure rendering of playlist results and snapshots into colored message lines.
 * No I/O, no engine access, so every function is trivially unit-testable.
 */
public final class PlaylistFormatter {

    private PlaylistFormatter() {
    }

    public static String created(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.created", "playlist", playlist.getName());
    }

    public static String deleted(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.deleted", "playlist", playlist.getName());
    }

    public static String renamed(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.renamed", "playlist", playlist.getName());
    }

    public static String added(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.added", "playlist", playlist.getName(),
                "count", String.valueOf(playlist.size()));
    }

    public static String removed(Messages messages, Playlist playlist, int position) {
        return messages.prefixed("playlist.removed", "playlist", playlist.getName(),
                "position", String.valueOf(position));
    }

    public static String cleared(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.cleared", "playlist", playlist.getName());
    }

    public static String updated(Messages messages, Playlist playlist) {
        return messages.prefixed("playlist.updated", "playlist", playlist.getName());
    }

    public static String started(Messages messages, PlaylistSnapshot snapshot) {
        return messages.prefixed("playlist.started", "playlist", snapshot.getPlaylistName());
    }

    public static String stopped(Messages messages) {
        return messages.prefixed("playlist.stopped");
    }

    public static String paused(Messages messages) {
        return messages.prefixed("playlist.paused");
    }

    public static String resumed(Messages messages) {
        return messages.prefixed("playlist.resumed");
    }

    public static String advanced(Messages messages, PlaylistSnapshot snapshot) {
        return messages.prefixed("playlist.advanced", "song", String.valueOf(snapshot.getCurrentSongId()));
    }

    public static List<String> listed(Messages messages, List<PlaylistInfo> playlists) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("playlist.list.header", "count", String.valueOf(playlists.size())));
        if (playlists.isEmpty()) {
            lines.add(messages.format("playlist.list.empty"));
            return lines;
        }
        for (PlaylistInfo info : playlists) {
            lines.add(messages.format("playlist.list.entry",
                    "name", info.name(),
                    "count", String.valueOf(info.entryCount()),
                    "repeat", repeatLabel(messages, info.repeat()),
                    "shuffle", valueLabel(messages, info.shuffle())));
        }
        return lines;
    }

    public static List<String> shown(Messages messages, PlaylistSnapshot snapshot) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("playlist.show.header", "playlist", snapshot.getPlaylistName()));
        List<String> order = snapshot.getEffectiveOrder();
        if (order.isEmpty()) {
            lines.add(messages.format("playlist.show.empty"));
            return lines;
        }
        for (int i = 0; i < order.size(); i++) {
            lines.add(messages.format("playlist.show.entry",
                    "position", String.valueOf(i + 1),
                    "song", order.get(i)));
        }
        lines.add(messages.format("playlist.show.footer",
                "repeat", repeatLabel(messages, snapshot.getRepeat()),
                "shuffle", valueLabel(messages, snapshot.isShuffle())));
        return lines;
    }

    public static List<String> status(Messages messages, PlaylistSnapshot snapshot) {
        List<String> lines = new ArrayList<>();
        String key = switch (snapshot.getState()) {
            case PLAYING -> "playlist.status.playing";
            case PAUSED -> "playlist.status.paused";
            default -> "playlist.status.stopped";
        };
        int position = snapshot.getCurrentIndex() + 1;
        int total = snapshot.getEffectiveOrder().size();
        lines.add(messages.prefixed(key,
                "playlist", snapshot.getPlaylistName(),
                "song", String.valueOf(snapshot.getCurrentSongId()),
                "index", String.valueOf(Math.max(0, position)),
                "total", String.valueOf(total),
                "repeat", repeatLabel(messages, snapshot.getRepeat()),
                "shuffle", valueLabel(messages, snapshot.isShuffle())));
        return lines;
    }

    public static List<String> help(Messages messages) {
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("playlist.help.header"));
        for (PlaylistAction action : PlaylistAction.values()) {
            if (action == PlaylistAction.HELP) {
                continue;
            }
            lines.add(messages.format("playlist.help.line",
                    "action", action.action(),
                    "description", messages.get("playlist.help.desc." + action.action())));
        }
        return lines;
    }

    private static String repeatLabel(Messages messages, PlaylistRepeat repeat) {
        return messages.get("playlist.repeat." + (repeat == null ? "none" : repeat.name().toLowerCase()));
    }

    private static String valueLabel(Messages messages, boolean value) {
        return messages.get(value ? "playlist.value.on" : "playlist.value.off");
    }
}
