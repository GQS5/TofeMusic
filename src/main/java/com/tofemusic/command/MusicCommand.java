package com.tofemusic.command;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackStartResult;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistResult;
import com.tofemusic.api.SongLoadResult;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandRegistry;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.DispatchResult;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.gui.GuiLauncher;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.Song;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.playback.FadeManager;
import com.tofemusic.settings.SettingKey;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private final PlaylistAPI playlistAPI;
    private final PlatformScheduler platform;
    private final Messages messages;
    private final String version;
    private final int pageSize;
    private final Logger logger;
    private final GuiLauncher guiLauncher;
    private final FadeManager fadeManager;
    private final SettingsService settingsService;
    private final CommandRegistry branches;

    public MusicCommand(MusicAPI api, PlaylistAPI playlistAPI, PlatformScheduler platform,
                        Messages messages, String version, int pageSize, Logger logger,
                        GuiLauncher guiLauncher, FadeManager fadeManager) {
        this(api, playlistAPI, platform, messages, version, pageSize, logger, guiLauncher,
                fadeManager, null);
    }

    public MusicCommand(MusicAPI api, PlaylistAPI playlistAPI, PlatformScheduler platform,
                        Messages messages, String version, int pageSize, Logger logger,
                        GuiLauncher guiLauncher, FadeManager fadeManager,
                        SettingsService settingsService) {
        this(api, playlistAPI, platform, messages, version, pageSize, logger, guiLauncher,
                fadeManager, settingsService, null);
    }

    public MusicCommand(MusicAPI api, PlaylistAPI playlistAPI, PlatformScheduler platform,
                        Messages messages, String version, int pageSize, Logger logger,
                        GuiLauncher guiLauncher, FadeManager fadeManager,
                        SettingsService settingsService, CommandRegistry branches) {
        this.branches = branches;
        this.api = api;
        this.playlistAPI = playlistAPI;
        this.platform = platform;
        this.messages = messages;
        this.version = version;
        this.pageSize = Math.max(1, pageSize);
        this.logger = logger;
        this.guiLauncher = guiLauncher;
        this.fadeManager = fadeManager;
        this.settingsService = settingsService;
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
        ParsedCommand parsed = MusicCommandParser.parse(args);
        if (parsed instanceof ParsedCommand.Error && branches != null && args.length > 0) {
            DispatchResult result = branches.dispatchBranch(new CommandInvocation(
                    "music", List.of(args), new BukkitCommandSource(sender)));
            if (result != DispatchResult.UNKNOWN) {
                reportBranchFailure(sender, args, result);
                return;
            }
        }
        switch (parsed) {
            case ParsedCommand.Play(String song) -> play(sender, song);
            case ParsedCommand.Stop() -> stop(sender);
            case ParsedCommand.Pause() -> pause(sender);
            case ParsedCommand.Resume() -> resume(sender);
            case ParsedCommand.List(int page) -> list(sender, page);
            case ParsedCommand.Info(String song) -> info(sender, song);
            case ParsedCommand.Reload(String scope) -> reload(sender, scope);
            case ParsedCommand.Gui() -> openGui(sender);
            case ParsedCommand.AdminGui() -> openAdminGui(sender);
            case ParsedCommand.Playlist(PlaylistAction action, List<String> playlistArgs) ->
                    playlist(sender, action, playlistArgs);
            case ParsedCommand.Help(String topic) -> {
                guard(sender, MusicSubcommand.HELP);
                help(sender, topic);
            }
            case ParsedCommand.Toggle(String target) -> toggle(sender, target);
            case ParsedCommand.Error(String key, var placeholders) ->
                    deliver(sender, messages.prefixed(key, placeholders));
        }
    }

    /** Feedback for a branch that was routed but did not run. */
    private void reportBranchFailure(CommandSender sender, String[] args, DispatchResult result) {
        switch (result) {
            case NO_PERMISSION -> {
                String permission = branches.branch("music", args[0])
                        .map(Subcommand::permission).orElse("");
                deliver(sender, messages.prefixed("errors.no-permission", "permission", permission));
            }
            case WRONG_SENDER -> deliver(sender, messages.prefixed("errors.player-only"));
            case FAILED -> deliver(sender, messages.prefixed("errors.internal"));
            default -> {
            }
        }
    }

    private void play(CommandSender sender, String song) {
        if (!guard(sender, MusicSubcommand.PLAY) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        api.getSessionAsync(id).thenAccept(current -> {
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
                    case PlaybackStartResult.Superseded(String songId) -> {
                        // A newer play or stop replaced this request; it reports its own outcome.
                    }
                }
            });
        });
    }

    private void stop(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.STOP) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID playerId = player.getUniqueId();
        if (fadeManager != null) {
            fadeManager.startFadeOut(playerId);
            // Capture the request ticket now: if the player starts something
            // else during the fade, the delayed stop must not cancel it.
            long ticket = api.currentRequest(playerId);
            fadeManager.scheduleAfterFade(playerId, () ->
                    api.stopIfCurrent(playerId, ticket).thenRun(() -> {
                        if (api.currentRequest(playerId) == ticket) {
                            playlistAPI.stop(playerId);
                        }
                    }));
            deliver(player, messages.prefixed("stop.stopped"));
        } else {
            api.stopAsync(playerId).thenAccept(stopped -> deliver(player,
                    messages.prefixed(stopped ? "stop.stopped" : "stop.nothing-playing")));
        }
    }

    private void pause(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.PAUSE) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        api.getSessionAsync(id).thenAccept(session -> {
            if (session.isEmpty()) {
                deliver(player, messages.prefixed("pause.nothing-playing"));
                return;
            }
            if (session.get().getState() == PlaybackState.PAUSED) {
                deliver(player, messages.prefixed("pause.already-paused"));
                return;
            }
            api.pauseAsync(id);
            deliver(player, messages.prefixed("pause.paused"));
        });
    }

    private void resume(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.RESUME) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        api.getSessionAsync(id).thenAccept(session -> {
            if (session.isEmpty()) {
                deliver(player, messages.prefixed("resume.nothing-playing"));
                return;
            }
            if (session.get().getState() == PlaybackState.PLAYING) {
                deliver(player, messages.prefixed("resume.already-playing"));
                return;
            }
            api.resumeAsync(id);
            deliver(player, messages.prefixed("resume.resumed"));
        });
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

    private void reload(CommandSender sender, String scope) {
        if (!guard(sender, MusicSubcommand.RELOAD)) {
            return;
        }
        // The library rescan touches the filesystem; never do that on a
        // region/entity thread. The common pool is used only for this
        // administrative operation.
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            Set<String> before = Set.copyOf(api.listSongs());
            api.reloadSongs();
            Set<String> after = Set.copyOf(api.listSongs());
            List<String> lines = new ArrayList<>(
                    ReloadFormatter.format(messages, before, after, api.getActiveSessionCount()));
            if ("all".equalsIgnoreCase(scope)) {
                lines.add(messages.format("reload.restart-required"));
            }
            return lines;
        }).whenComplete((lines, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "TofeMusic: reload failed", error);
                deliver(sender, messages.prefixed("errors.internal"));
                return;
            }
            deliver(sender, lines);
        });
    }

    private void openGui(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.GUI) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        if (!guiLauncher.open(player)) {
            deliver(player, messages.prefixed("gui.disabled"));
        }
    }

    private void openAdminGui(CommandSender sender) {
        if (!guard(sender, MusicSubcommand.ADMIN) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        if (!guiLauncher.openAdmin(player)) {
            deliver(player, messages.prefixed("gui.disabled"));
        }
    }

    private void toggle(CommandSender sender, String target) {
        if (!guard(sender, MusicSubcommand.TOGGLE) || !requirePlayer(sender)) {
            return;
        }
        Player player = (Player) sender;
        UUID playerId = player.getUniqueId();
        switch (target) {
            case "actionbar" -> {
                PlayerSettings toggled = settingsService.next(playerId, SettingKey.ACTION_BAR);
                deliver(player, messages.prefixed("toggle.actionbar.toggled",
                        "player", player.getName(),
                        "status", toggled.actionBarEnabled() ? messages.format("gui.value.on") : messages.format("gui.value.off")));
            }
            default -> deliver(player, messages.prefixed("errors.unknown-subcommand", "sub", target));
        }
    }

    private void playlist(CommandSender sender, PlaylistAction action, List<String> args) {
        if (!guard(sender, MusicSubcommand.PLAYLIST)) {
            return;
        }
        boolean playerOnly = switch (action) {
            case STATUS, PLAY, STOP, PAUSE, RESUME, NEXT, PREVIOUS -> true;
            default -> false;
        };
        if (playerOnly && !requirePlayer(sender)) {
            return;
        }
        Player player = playerOnly ? (Player) sender : null;
        UUID playerId = player == null ? null : player.getUniqueId();
        com.tofemusic.api.PlaylistAPI scoped = player == null
                ? playlistAPI : playlistAPI.forPlayer(playerId);
        switch (action) {
            case STATUS -> reply(sender, scoped.getActive(playerId));
            case CREATE -> reply(sender, scoped.create(join(args)));
            case DELETE -> reply(sender, scoped.delete(join(args)));
            case RENAME -> reply(sender, rename(scoped, args));
            case LIST -> reply(sender, scoped.list());
            case SHOW -> reply(sender, scoped.show(join(args)));
            case ADD -> reply(sender, add(scoped, args));
            case REMOVE -> reply(sender, remove(scoped, args));
            case CLEAR -> reply(sender, scoped.clear(join(args)));
            case PLAY -> reply(sender, scoped.start(playerId, join(args)));
            case STOP -> reply(sender, playlistAPI.stop(playerId));
            case PAUSE -> reply(sender, playlistAPI.pause(playerId));
            case RESUME -> reply(sender, playlistAPI.resume(playerId));
            case NEXT -> reply(sender, playlistAPI.next(playerId));
            case PREVIOUS -> reply(sender, playlistAPI.previous(playerId));
            case SHUFFLE -> reply(sender, shuffle(scoped, args));
            case REPEAT -> reply(sender, repeat(scoped, args));
            case HELP -> deliver(sender, PlaylistFormatter.help(messages));
        }
    }

    private java.util.concurrent.CompletableFuture<PlaylistResult> rename(
            com.tofemusic.api.PlaylistAPI scoped, List<String> args) {
        String from = args.get(0);
        String to = join(args.subList(1, args.size()));
        return scoped.rename(from, to);
    }

    private java.util.concurrent.CompletableFuture<PlaylistResult> add(
            com.tofemusic.api.PlaylistAPI scoped, List<String> args) {
        String name = args.get(0);
        String song = join(args.subList(1, args.size()));
        return scoped.addSong(name, song);
    }

    private java.util.concurrent.CompletableFuture<PlaylistResult> remove(
            com.tofemusic.api.PlaylistAPI scoped, List<String> args) {
        String name = args.get(0);
        return scoped.removeSong(name, Integer.parseInt(args.get(1)));
    }

    private java.util.concurrent.CompletableFuture<PlaylistResult> shuffle(
            com.tofemusic.api.PlaylistAPI scoped, List<String> args) {
        String name = args.get(0);
        if (args.size() >= 2) {
            boolean on = args.get(1).equalsIgnoreCase("on");
            return scoped.setShuffle(name, on);
        }
        return scoped.show(name).thenCompose(result -> switch (result) {
            case PlaylistResult.Shown(var snapshot) ->
                    scoped.setShuffle(name, !snapshot.isShuffle());
            default -> java.util.concurrent.CompletableFuture.completedFuture(result);
        });
    }

    private java.util.concurrent.CompletableFuture<PlaylistResult> repeat(
            com.tofemusic.api.PlaylistAPI scoped, List<String> args) {
        String name = args.get(0);
        if (args.size() >= 2) {
            PlaylistRepeat mode = switch (args.get(1).toLowerCase(Locale.ROOT)) {
                case "all" -> PlaylistRepeat.ALL;
                case "one" -> PlaylistRepeat.ONE;
                case "none" -> PlaylistRepeat.NONE;
                default -> PlaylistRepeat.NONE;
            };
            return scoped.setRepeat(name, mode);
        }
        return scoped.show(name).thenCompose(result -> switch (result) {
            case PlaylistResult.Shown(var snapshot) ->
                    scoped.setRepeat(name, snapshot.getRepeat().next());
            default -> java.util.concurrent.CompletableFuture.completedFuture(result);
        });
    }

    /** Uniform rendering for every playlist result. */
    private void reply(CommandSender sender, java.util.concurrent.CompletableFuture<PlaylistResult> future) {
        future.whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "TofeMusic: playlist command failed", error);
                deliver(sender, messages.prefixed("errors.internal"));
                return;
            }
            switch (result) {
                case PlaylistResult.Created(var playlist) -> deliver(sender, PlaylistFormatter.created(messages, playlist));
                case PlaylistResult.Deleted(var playlist) -> deliver(sender, PlaylistFormatter.deleted(messages, playlist));
                case PlaylistResult.Renamed(var playlist) -> deliver(sender, PlaylistFormatter.renamed(messages, playlist));
                case PlaylistResult.Added(var playlist, var ignored) -> deliver(sender, PlaylistFormatter.added(messages, playlist));
                case PlaylistResult.Removed(var playlist, var position) -> deliver(sender, PlaylistFormatter.removed(messages, playlist, position));
                case PlaylistResult.Cleared(var playlist) -> deliver(sender, PlaylistFormatter.cleared(messages, playlist));
                case PlaylistResult.Updated(var playlist) -> deliver(sender, PlaylistFormatter.updated(messages, playlist));
                case PlaylistResult.Listed(var playlists) -> deliver(sender, PlaylistFormatter.listed(messages, playlists));
                case PlaylistResult.Shown(var snapshot) -> deliver(sender, PlaylistFormatter.shown(messages, snapshot));
                case PlaylistResult.Active(var snapshot) -> deliver(sender, PlaylistFormatter.status(messages, snapshot));
                case PlaylistResult.NoActive() -> deliver(sender, messages.prefixed("playlist.none-active"));
                case PlaylistResult.Started(var snapshot) -> deliver(sender, PlaylistFormatter.started(messages, snapshot));
                case PlaylistResult.Stopped(var ignored) -> deliver(sender, PlaylistFormatter.stopped(messages));
                case PlaylistResult.Paused(var ignored) -> deliver(sender, PlaylistFormatter.paused(messages));
                case PlaylistResult.Resumed(var ignored) -> deliver(sender, PlaylistFormatter.resumed(messages));
                case PlaylistResult.Advanced(var snapshot) -> deliver(sender, PlaylistFormatter.advanced(messages, snapshot));
                case PlaylistResult.NotFound(String name) ->
                        deliver(sender, messages.prefixed("playlist.errors.not-found", "playlist", name));
                case PlaylistResult.InvalidName(String reason) -> deliver(sender, messages.prefixed(reason));
                case PlaylistResult.InvalidPosition(int position) ->
                        deliver(sender, messages.prefixed("playlist.errors.invalid-position", "value", String.valueOf(position)));
                case PlaylistResult.EmptyPlaylist(String name) ->
                        deliver(sender, messages.prefixed("playlist.errors.empty", "playlist", name));
                case PlaylistResult.MissingSong(String song) ->
                        deliver(sender, messages.prefixed("playlist.errors.missing-song", "song", song));
                case PlaylistResult.DuplicateSong(String ignored, String song) ->
                        deliver(sender, messages.prefixed("playlist.errors.duplicate", "song", song));
                case PlaylistResult.LimitReached(int max) ->
                        deliver(sender, messages.prefixed("playlist.errors.limit-reached", "max", String.valueOf(max)));
                case PlaylistResult.Failed(String reason) -> deliver(sender, messages.prefixed(reason));
            }
        });
    }

    private String join(List<String> args) {
        if (args.isEmpty()) {
            return "";
        }
        StringBuilder joined = new StringBuilder(args.get(0));
        for (int i = 1; i < args.size(); i++) {
            joined.append(' ').append(args.get(i));
        }
        String value = joined.toString();
        if (value.length() >= 2 && value.charAt(0) == '"' && value.charAt(value.length() - 1) == '"') {
            value = value.substring(1, value.length() - 1);
        }
        return value;
    }

    private void help(CommandSender sender, String topic) {
        if (topic == null) {
            List<String> lines = new ArrayList<>(MusicHelpFormatter.help(messages, version));
            if (sender.hasPermission("tofemusic.disco") && hasBranch("disco")) {
                lines.add(messages.format("help.disco"));
            }
            if (sender.hasPermission("tofemusic.default") && hasBranch("default")) {
                lines.add(messages.format("help.default"));
            }
            deliver(sender, lines);
        } else {
            deliver(sender, MusicHelpFormatter.helpFor(messages, version, topic));
        }
    }

    /** True when a module currently provides {@code /music <name>}. */
    private boolean hasBranch(String name) {
        return branches != null && branches.branch("music", name).isPresent();
    }

    private boolean guard(CommandSender sender, MusicSubcommand sub) {
        if (sub.permission() != null && !sender.hasPermission(sub.permission())) {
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
        com.tofemusic.api.PlaylistAPI scoped = sender instanceof Player player
                ? playlistAPI.forPlayer(player.getUniqueId())
                : playlistAPI;
        List<String> playlists = new ArrayList<>(scoped.playlistNames());
        playlists.sort(String.CASE_INSENSITIVE_ORDER);
        List<String> suggestions = new ArrayList<>(
                MusicTabCompleter.complete(args, sender::hasPermission, songs, playlists));
        if (branches != null) {
            for (String branch : branches.completeBranch(new CompletionRequest("music",
                    List.of(args), new BukkitCommandSource(sender)))) {
                boolean duplicate = suggestions.stream()
                        .anyMatch(existing -> existing.equalsIgnoreCase(branch));
                if (!duplicate) {
                    suggestions.add(branch);
                }
            }
        }
        return suggestions;
    }
}
