package com.tofemusic.command;

import com.tofemusic.api.CacheStats;
import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.SongLoadResult;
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

public final class MusicDevCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("play", "stop", "pause", "resume", "info", "reload", "autotest");

    private final MusicAPI api;
    private final PlatformScheduler platform;

    public MusicDevCommand(MusicAPI api, PlatformScheduler platform) {
        this.api = api;
        this.platform = platform;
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
            sender.sendMessage("An internal error occurred: " + e.getMessage());
            java.util.logging.Logger.getLogger("TofeMusic")
                    .log(java.util.logging.Level.SEVERE, "musicdev command threw unexpectedly", e);
        }
        return true;
    }

    private void autotest(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can run the autotest.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("Usage: /musicdev autotest <song>");
            return;
        }
        String songName = args[1];
        UUID testId = player.getUniqueId();
        sender.sendMessage("Autotest: playing '" + songName + "' for " + player.getName());
        api.play(testId, songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(sender, "Autotest failed: " + error.getMessage());
                return;
            }
            switch (result) {
                case PlaybackStartResult.Started(PlaybackSession session) -> {
                    Song song = session.getSong();
                    deliver(sender, "Autotest: playing '" + song.id() + "' ("
                            + song.noteCount() + " notes, " + song.lengthTicks() + " ticks)");
                }
                case PlaybackStartResult.NotFound(String name) ->
                        deliver(sender, "Autotest: unknown song '" + name + "'");
                case PlaybackStartResult.ParseFailed(String id, String message) ->
                        deliver(sender, "Autotest: parse failed '" + id + "': " + message);
            }
        });
    }

    private void play(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can play music.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage("Usage: /musicdev play <song>");
            return;
        }
        String songName = args[1];
        api.play(player.getUniqueId(), songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(player, "Failed to start playback: " + error.getMessage());
                return;
            }
            deliver(player, switch (result) {
                case PlaybackStartResult.Started(PlaybackSession session) -> {
                    Song song = session.getSong();
                    yield "Now playing '" + song.id() + "' by " + displayAuthor(song)
                            + " (" + song.noteCount() + " notes, " + song.lengthTicks() + " ticks).";
                }
                case PlaybackStartResult.NotFound(String name) ->
                        "Unknown song '" + name + "'. Available: " + String.join(", ", api.listSongs());
                case PlaybackStartResult.ParseFailed(String id, String message) ->
                        "Failed to load '" + id + "': " + message;
            });
        });
    }

    private void stop(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.stopAsync(player.getUniqueId())
                .thenAccept(stopped -> deliver(player, stopped ? "Playback stopped." : "Nothing is playing.")));
    }

    private void pause(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.pauseAsync(player.getUniqueId())
                .thenAccept(paused -> deliver(player, paused ? "Playback paused." : "Nothing to pause.")));
    }

    private void resume(CommandSender sender) {
        requirePlayer(sender).ifPresent(player -> api.resumeAsync(player.getUniqueId())
                .thenAccept(resumed -> deliver(player, resumed ? "Playback resumed." : "Nothing to resume.")));
    }

    private void info(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("Usage: /musicdev info <song>");
            return;
        }
        String songName = args[1];
        api.loadSong(songName).whenComplete((result, error) -> {
            if (error != null) {
                deliver(sender, "Failed to load '" + songName + "': " + error.getMessage());
                return;
            }
            switch (result) {
                case SongLoadResult.Loaded(Song song) -> {
                    List<String> lines = describe(song);
                    if (sender instanceof Player player) {
                        api.getSessionAsync(player.getUniqueId()).thenAccept(session -> {
                            session.ifPresent(s -> lines.add("Active session: state=" + s.getState()
                                    + " progress=" + String.format("%.1f", s.getProgress() * 100) + "%"));
                            deliver(sender, lines.toArray(new String[0]));
                        });
                    } else {
                        deliver(sender, lines.toArray(new String[0]));
                    }
                }
                case SongLoadResult.NotFound() -> deliver(sender,
                        "Unknown song '" + songName + "'. Available: " + String.join(", ", api.listSongs()));
                case SongLoadResult.ParseFailed(String id, String message) ->
                        deliver(sender, "Failed to load '" + id + "': " + message);
            }
        });
    }

    private List<String> describe(Song s) {
        SongMetadata m = s.metadata();
        List<String> lines = new ArrayList<>();
        lines.add("Song '" + s.id() + "':");
        lines.add("  Title: " + m.title() + " | Author: " + m.author() + " | Original: " + m.originalAuthor());
        lines.add("  Tempo: " + String.format("%.2f", m.tempoTicksPerSecond()) + " tps | Format v" + m.formatVersion());
        lines.add("  Length: " + s.lengthTicks() + " ticks (~" + String.format("%.1f", s.durationSeconds()) + "s)");
        lines.add("  Layers: " + s.layers().size() + " | Notes: " + s.noteCount() + " | Loop: " + m.loop());
        lines.add("  Instruments: " + describeInstruments(s));

        CacheStats stats = api.getCacheStats();
        lines.add("Cache: " + stats.size() + "/" + stats.maxEntries()
                + " | Hits: " + stats.hits() + " | Misses: " + stats.misses()
                + " | Evictions: " + stats.evictions());
        return lines;
    }

    private void reload(CommandSender sender) {
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            api.reloadSongs();
            return api.listSongs().size();
        }).whenComplete((count, error) -> {
            if (error != null) {
                deliver(sender, "Reload failed: " + error.getMessage());
                return;
            }
            deliver(sender, "Song library reloaded. " + count + " song(s) available.");
        });
    }

    private String displayAuthor(Song song) {
        String author = song.metadata().author();
        return author.isEmpty() ? "unknown" : author;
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
        sender.sendMessage("Only players can use this command.");
        return Optional.empty();
    }

    private void deliver(CommandSender sender, String... messages) {
        if (sender instanceof Player player) {
            platform.runOnEntity(player, () -> {
                if (player.isOnline()) {
                    player.sendMessage(messages);
                }
            });
        } else {
            sender.sendMessage(messages);
        }
    }

    private void usage(CommandSender sender) {
        sender.sendMessage("Usage: /musicdev <play <song>|stop|pause|resume|info <song>|reload>");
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
