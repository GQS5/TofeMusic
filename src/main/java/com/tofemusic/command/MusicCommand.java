package com.tofemusic.command;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The production {@code /music} command. Thin: delegates playback to
 * {@link MusicAPI}, renders text through {@link Messages} and the pure
 * formatters, and never lets an exception reach the player.
 */
public final class MusicCommand implements CommandExecutor, TabCompleter {

    private final MusicAPI api;
    private final PlatformScheduler platform;
    private final Messages messages;
    private final String version;
    private final int pageSize;
    private final Logger logger;

    public MusicCommand(MusicAPI api, PlatformScheduler platform, Messages messages, String version, int pageSize, Logger logger) {
        this.api = api;
        this.platform = platform;
        this.messages = messages;
        this.version = version;
        this.pageSize = Math.max(1, pageSize);
        this.logger = logger;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            handle(sender, args);
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "TofeMusic: /music command threw unexpectedly", e);
            deliver(sender, messages.prefixed("errors.internal"));
        }
        return true;
    }

    private void handle(CommandSender sender, String[] args) {
        switch (MusicCommandParser.parse(args)) {
            case ParsedCommand.Play(String song) -> play(sender, song);
            case ParsedCommand.Stop() -> stop(sender);
            case ParsedCommand.Pause() -> pause(sender);
            case ParsedCommand.Resume() -> resume(sender);
            case ParsedCommand.List(int page) -> list(sender, page);
            case ParsedCommand.Info(String song) -> info(sender, song);
            case ParsedCommand.Reload(String ignored) -> reload(sender);
            case ParsedCommand.Help(String topic) -> help(sender, topic);
            case ParsedCommand.Error(String key, var placeholders) -> deliver(sender, messages.prefixed(key, placeholders));
        }
    }

    private void play(CommandSender sender, String song) {
        if (!guard(sender, MusicSubcommand.PLAY) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        Optional<PlaybackSession> current = api.getSession(id);
        if (current.isPresent() && current.get().isActive()) {
            deliver(player, messages.prefixed("play.already-playing"));
            return;
        }

        api.play(id, song).whenComplete((result, error) -> {
            if (error != null) {
                deliver(player, messages.prefixed("play.parse-failed", "song", song, "reason", safeReason(error)));
                return;
            }
            switch (result) {
                case PlaybackStartResult.Started(PlaybackSession session) ->
                        deliver(player, messages.prefixed("play.started", "song", session.getSong().id()));
                case PlaybackStartResult.NotFound(String name) ->
                        deliver(player, messages.prefixed("play.not-found", "song", name));
                case PlaybackStartResult.ParseFailed(String songId, String message) ->
                        deliver(player, messages.prefixed("play.parse-failed", "song", songId, "reason", message));
            }
        });
    }

    private void stop(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.STOP) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        if (api.stop(player.getUniqueId())) {
            deliver(player, messages.prefixed("stop.stopped"));
        } else {
            deliver(player, messages.prefixed("stop.nothing-playing"));
        }
    }

    private void pause(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.PAUSE) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        Optional<PlaybackSession> session = api.getSession(id);
        if (session.isEmpty()) {
            deliver(player, messages.prefixed("pause.nothing-playing"));
            return;
        }
        if (session.get().getState() == PlaybackState.PAUSED) {
            deliver(player, messages.prefixed("pause.already-paused"));
            return;
        }
        api.pause(id);
        deliver(player, messages.prefixed("pause.paused"));
    }

    private void resume(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.RESUME) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        Optional<PlaybackSession> session = api.getSession(id);
        if (session.isEmpty()) {
            deliver(player, messages.prefixed("resume.nothing-playing"));
            return;
        }
        if (session.get().getState() == PlaybackState.PLAYING) {
            deliver(player, messages.prefixed("resume.already-playing"));
            return;
        }
        api.resume(id);
        deliver(player, messages.prefixed("resume.resumed"));
    }

    private void list(CommandSender sender, int page) {
        if (!guard(sender, MusicSubcommand.LIST)) {
            return;
        }
        List<String> songs = new ArrayList<>(api.listSongs());
        songs.sort(String.CASE_INSENSITIVE_ORDER);
        deliver(sender, SongListFormatter.format(messages, songs, page, pageSize));
    }

    private void info(CommandSender sender, String song) {
        if (!guard(sender, MusicSubcommand.INFO)) {
            return;
        }
        api.loadSong(song).whenComplete((result, error) -> {
            if (error != null) {
                deliver(sender, messages.prefixed("info.parse-failed", "song", song, "reason", safeReason(error)));
                return;
            }
            switch (result) {
                case SongLoadResult.Loaded(Song loaded) -> {
                    boolean cached = api.getCachedSong(song).isPresent();
                    deliver(sender, SongInfoFormatter.format(messages, loaded, cached));
                }
                case SongLoadResult.NotFound() -> deliver(sender, messages.prefixed("info.not-found", "song", song));
                case SongLoadResult.ParseFailed(String id, String message) ->
                        deliver(sender, messages.prefixed("info.parse-failed", "song", id, "reason", message));
            }
        });
    }

    private void reload(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.RELOAD)) {
            return;
        }
        Set<String> before = Set.copyOf(api.listSongs());
        api.reloadSongs();
        Set<String> after = Set.copyOf(api.listSongs());
        deliver(sender, ReloadFormatter.format(messages, before, after, api.getActiveSessionCount()));
    }

    private void help(CommandSender sender, String topic) {
        if (topic == null) {
            deliver(sender, MusicHelpFormatter.help(messages, version));
        } else {
            deliver(sender, MusicHelpFormatter.helpFor(messages, version, topic));
        }
    }

    private boolean guard(CommandSender sender, MusicSubcommand sub) {
        if (!sender.hasPermission(sub.permission())) {
            deliver(sender, messages.prefixed("errors.no-permission", "permission", sub.permission()));
            return false;
        }
        return true;
    }

    private boolean requirePlayer(CommandSender sender) {
        if (!(sender instanceof Player)) {
            deliver(sender, messages.prefixed("errors.player-only"));
            return false;
        }
        return true;
    }

    private void deliver(CommandSender sender, String line) {
        if (sender instanceof Player player) {
            platform.runOnEntity(player, () -> {
                if (player.isOnline()) {
                    player.sendMessage(line);
                }
            });
        } else {
            sender.sendMessage(line);
        }
    }

    private void deliver(CommandSender sender, List<String> lines) {
        if (sender instanceof Player player) {
            platform.runOnEntity(player, () -> {
                if (player.isOnline()) {
                    player.sendMessage(lines.toArray(new String[0]));
                }
            });
        } else {
            sender.sendMessage(lines.toArray(new String[0]));
        }
    }

    private static String safeReason(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> songs = new ArrayList<>(api.listSongs());
        songs.sort(String.CASE_INSENSITIVE_ORDER);
        return MusicTabCompleter.complete(args, sender::hasPermission, songs);
    }
}
