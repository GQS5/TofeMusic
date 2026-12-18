package com.tofemusic.command;

import com.tofemusic.api.CacheStats;
import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Privileged diagnostics command. Every line goes through {@link Messages}, the
 * same as the player-facing commands.
 */
public final class MusicDevCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "play", "stop", "pause", "resume", "info", "reload", "autotest");

    private final MusicAPI api;
    private final PlatformScheduler platform;
    private final Messages messages;

    public MusicDevCommand(MusicAPI api, PlatformScheduler platform, Messages messages) {
        this.api = api;
        this.platform = platform;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            if (args.length == 0) {
                usage(sender);
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "play" -> play(sender, args);
                case "stop" -> stop(sender);
                case "pause" -> pause(sender);
                case "resume" -> resume(sender);
                case "info" -> info(sender, args);
                case "reload" -> reload(sender);
                case "autotest" -> autotest(sender, args);
                default -> usage(sender);
            }
        } catch (RuntimeException e) {
            sender.sendMessage(messages.prefixed("errors.internal"));
            java.util.logging.Logger.getLogger("TofeMusic")
                    .log(java.util.logging.Level.SEVERE, "musicdev command threw unexpectedly", e);
        }
        return true;
    }

    private void autotest(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.prefixed("errors.player-only"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(messages.prefixed("musicdev.usage", "sub", "autotest <song>"));
            return;
        }
        String songName = args[1];
        UUID testId = player.getUniqueId();
        sender.sendMessage(messages.prefixed("musicdev.autotest.start",
                "song", songName, "player", player.getName()));
        api.play(testId, songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(sender, messages.prefixed("musicdev.autotest.failed", "reason", reason(error)));
                return;
            }
            switch (result) {
                case PlaybackStartResult.Started(PlaybackSession session) -> {
                    Song song = session.getSong();
                    deliver(sender, messages.prefixed("musicdev.autotest.playing",
                            "song", song.id(),
                            "notes", String.valueOf(song.noteCount()),
                            "ticks", String.valueOf(song.lengthTicks())));
                }
                case PlaybackStartResult.NotFound(String name) ->
                        deliver(sender, messages.prefixed("musicdev.autotest.unknown", "song", name));
                case PlaybackStartResult.ParseFailed(String id, String message) ->
                        deliver(sender, messages.prefixed("musicdev.autotest.parse-failed",
                                "song", id, "reason", message));
                case PlaybackStartResult.Superseded(String id) ->
                        deliver(sender, messages.prefixed("musicdev.autotest.parse-failed",
                                "song", id, "reason", "replaced by a newer request"));
            }
        });
    }

    private void play(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.prefixed("errors.player-only"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(messages.prefixed("musicdev.usage", "sub", "play <song>"));
            return;
        }
        String songName = args[1];
        api.play(player.getUniqueId(), songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(player, messages.prefixed("musicdev.play.failed", "reason", reason(error)));
                return;
            }
            deliver(player, switch (result) {
                case PlaybackStartResult.Started(PlaybackSession session) -> {
                    Song song = session.getSong();
                    yield messages.prefixed("musicdev.play.started",
                            "song", song.id(),
                            "author", displayAuthor(song),
                            "notes", String.valueOf(song.noteCount()),
                            "ticks", String.valueOf(song.lengthTicks()));
                }
                case PlaybackStartResult.NotFound(String name) -> messages.prefixed("musicdev.song.unknown",
                        "song", name, "songs", String.join(", ", api.listSongs()));
                case PlaybackStartResult.ParseFailed(String id, String message) ->
                        messages.prefixed("musicdev.song.load-failed", "song", id, "reason", message);
                case PlaybackStartResult.Superseded(String id) ->
                        messages.prefixed("musicdev.song.load-failed", "song", id, "reason",
                                "replaced by a newer request");
            });
        });
    }

    private void stop(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.stopAsync(player.getUniqueId())
                .thenAccept(stopped -> deliver(player, stopped
                        ? messages.prefixed("stop.stopped")
                        : messages.prefixed("stop.nothing-playing"))));
    }

    private void pause(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.pauseAsync(player.getUniqueId())
                .thenAccept(paused -> deliver(player, paused
                        ? messages.prefixed("pause.paused")
                        : messages.prefixed("pause.nothing-playing"))));
    }

    private void resume(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.resumeAsync(player.getUniqueId())
                .thenAccept(resumed -> deliver(player, resumed
                        ? messages.prefixed("resume.resumed")
                        : messages.prefixed("resume.nothing-playing"))));
    }

    private void info(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.prefixed("musicdev.usage", "sub", "info <song>"));
            return;
        }
        String songName = args[1];
        api.loadSong(songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(sender, messages.prefixed("musicdev.song.load-failed",
                        "song", songName, "reason", reason(error)));
                return;
            }
            switch (result) {
                case SongLoadResult.Loaded(Song song) -> {
                    List<String> lines = describe(song);
                    if (sender instanceof Player player) {
                        api.getSessionAsync(player.getUniqueId()).thenAccept(session -> {
                            session.ifPresent(s -> lines.add(messages.format("musicdev.info.session",
                                    "state", s.getState().name(),
                                    "progress", String.format(Locale.ROOT, "%.1f", s.getProgress() * 100))));
                            deliver(sender, lines.toArray(new String[0]));
                        });
                    } else {
                        deliver(sender, lines.toArray(new String[0]));
                    }
                }
                case SongLoadResult.NotFound() -> deliver(sender, messages.prefixed("musicdev.song.unknown",
                        "song", songName, "songs", String.join(", ", api.listSongs())));
                case SongLoadResult.ParseFailed(String id, String message) ->
                        deliver(sender, messages.prefixed("musicdev.song.load-failed",
                                "song", id, "reason", message));
            }
        });
    }

    private List<String> describe(Song s) {
        SongMetadata m = s.metadata();
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("musicdev.info.header", "song", s.id()));
        lines.add(messages.format("musicdev.info.title",
                "title", m.title(), "author", m.author(), "original", m.originalAuthor()));
        lines.add(messages.format("musicdev.info.tempo",
                "tempo", String.format(Locale.ROOT, "%.2f", m.tempoTicksPerSecond()),
                "format", String.valueOf(m.formatVersion())));
        lines.add(messages.format("musicdev.info.length",
                "ticks", String.valueOf(s.lengthTicks()),
                "seconds", String.format(Locale.ROOT, "%.1f", s.durationSeconds())));
        lines.add(messages.format("musicdev.info.layers",
                "layers", String.valueOf(s.layers().size()),
                "notes", String.valueOf(s.noteCount()),
                "loop", String.valueOf(m.loop())));
        lines.add(messages.format("musicdev.info.instruments", "instruments", describeInstruments(s)));

        CacheStats stats = api.getCacheStats();
        lines.add(messages.format("musicdev.info.cache",
                "size", String.valueOf(stats.size()),
                "max", String.valueOf(stats.maxEntries()),
                "hits", String.valueOf(stats.hits()),
                "misses", String.valueOf(stats.misses()),
                "evictions", String.valueOf(stats.evictions())));
        return lines;
    }

    private void reload(CommandSender sender) {
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            api.reloadSongs();
            return api.listSongs().size();
        }).whenComplete((count, error) -> {
            if (error != null) {
                deliver(sender, messages.prefixed("musicdev.reload.failed", "reason", reason(error)));
                return;
            }
            deliver(sender, messages.prefixed("musicdev.reload.done", "count", String.valueOf(count)));
        });
    }

    private String displayAuthor(Song song) {
        String author = song.metadata().author();
        return author.isEmpty() ? messages.get("info.unknown-author") : author;
    }

    private String describeInstruments(Song song) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (Layer layer : song.layers()) {
            for (Note note : layer.notes()) {
                counts.merge(note.instrumentId(), 1, Integer::sum);
            }
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((id, count) -> parts.add(com.tofemusic.model.Instruments.nameOf(id) + "(" + count + ")"));
        return parts.isEmpty() ? "none" : String.join(", ", parts);
    }

    private Optional<Player> requirePlayer(CommandSender sender) {
        if (sender instanceof Player player) {
            return Optional.of(player);
        }
        sender.sendMessage(messages.prefixed("errors.player-only"));
        return Optional.empty();
    }

    private void deliver(CommandSender sender, String... lines) {
        if (sender instanceof Player player) {
            platform.runOnEntity(player, () -> {
                if (player.isOnline()) {
                    for (String line : lines) {
                        player.sendMessage(Messages.toComponent(line));
                    }
                }
            });
        } else {
            sender.sendMessage(lines);
        }
    }

    private void usage(CommandSender sender) {
        sender.sendMessage(messages.prefixed("musicdev.usage",
                "sub", "<play <song>|stop|pause|resume|info <song>|reload|autotest <song>>"));
    }

    private static String reason(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("tofemusic.dev")) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("play") || args[0].equalsIgnoreCase("info"))) {
            return filter(new ArrayList<>(api.listSongs()), args[1]);
        }
        return List.of();
    }

    private List<String> filter(List<String> candidates, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return candidates.stream().filter(c -> c.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
