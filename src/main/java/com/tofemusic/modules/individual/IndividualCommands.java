package com.tofemusic.modules.individual;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSpec;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.ModuleCommands;
import com.tofemusic.core.command.Permissions;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.core.engine.MusicEngineService;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The Individual module's branches under the core-owned {@code /music} root.
 * The module never owns or unregisters the root: it registers branches through
 * its scoped {@code ModuleCommands}, and they disappear with the module.
 */
final class IndividualCommands {

    static final String ROOT = "music";

    private final IndividualPlaybackService service;
    private final MusicEngineService engine;
    private final PlaylistAPI playlists;
    private final PlatformScheduler scheduler;
    private final Messages messages;

    IndividualCommands(IndividualPlaybackService service, MusicEngineService engine,
                       PlaylistAPI playlists, PlatformScheduler scheduler, Messages messages) {
        this.service = service;
        this.engine = engine;
        this.playlists = playlists;
        this.scheduler = scheduler;
        this.messages = messages;
    }

    void register(ModuleCommands commands) {
        commands.registerBranch(ROOT, branch("session",
                "Play, stop or inspect your music session", "session",
                this::session, this::sessionComplete));
        commands.registerBranch(ROOT, branch("queue",
                "Add, list or remove queued songs", "queue",
                this::queue, this::queueComplete));
        commands.registerBranch(ROOT, branch("next",
                "Skip to the next queued song", "control",
                invocation -> run(invocation, id -> service.next(id)), this::noCompletion));
        commands.registerBranch(ROOT, branch("prev",
                "Go back to the previous song", "control",
                invocation -> run(invocation, id -> service.previous(id)), this::noCompletion));
        commands.registerBranch(ROOT, branch("repeat",
                "Set repeat: off, one or all", "settings",
                this::repeat, request -> List.of("off", "one", "all")));
        commands.registerBranch(ROOT, branch("volume",
                "Show or set your volume (0-100)", "settings",
                this::volume, request -> volumeOptions()));
        commands.registerBranch(ROOT, branch("speed",
                "Show or set your playback speed", "settings",
                this::speed, request -> speedOptions()));
        commands.registerBranch(ROOT, branch("fade",
                "Fade the current song in or out", "settings",
                this::fade, request -> List.of("in", "out")));
    }

    private Subcommand branch(String name, String description, String permission,
                              CommandSpec.Handler handler, com.tofemusic.core.command.CommandCompleter completer) {
        return new Subcommand(name, description, Permissions.node("individual", permission),
                handler, completer);
    }

    // ------------------------------------------------------------------
    // /music session
    // ------------------------------------------------------------------

    private void session(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String action = invocation.argument(0).toLowerCase(Locale.ROOT);
        switch (action) {
            case "play" -> {
                String song = join(invocation.arguments().subList(1, invocation.size()));
                if (song.isBlank()) {
                    usage(player, "individual.usage.session");
                    return;
                }
                service.play(id, song).thenAccept(result -> deliver(player, describe(result)));
            }
            case "playlist" -> {
                String name = join(invocation.arguments().subList(1, invocation.size()));
                if (name.isBlank()) {
                    usage(player, "individual.usage.session");
                    return;
                }
                service.playPlaylist(id, name).thenAccept(result -> deliver(player, describe(result)));
            }
            case "stop" -> service.stop(id).thenAccept(result -> deliver(player, describe(result)));
            case "pause" -> service.pause(id).thenAccept(result -> deliver(player, describe(result)));
            case "resume" -> service.resume(id).thenAccept(result -> deliver(player, describe(result)));
            case "status" -> status(player, id);
            default -> usage(player, "individual.usage.session");
        }
    }

    private void status(Player player, UUID id) {
        service.status(id).ifPresentOrElse(status -> {
            List<String> lines = new ArrayList<>();
            lines.add(messages.format("individual.session.status-header"));
            lines.add(messages.format("individual.session.status-current",
                    "song", status.currentSong() == null
                            ? messages.format("individual.session.status-nothing") : status.currentSong(),
                    "state", status.state().name().toLowerCase(Locale.ROOT)));
            lines.add(messages.format("individual.session.status-controls",
                    "repeat", repeatLabel(status.repeat()),
                    "volume", String.valueOf(status.volume()),
                    "speed", String.valueOf(status.speed())));
            lines.add(messages.format("individual.session.status-queue",
                    "count", String.valueOf(status.queue().size()),
                    "history", String.valueOf(status.historySize())));
            for (int i = 0; i < status.queue().size(); i++) {
                lines.add(messages.format("individual.queue.entry",
                        "position", String.valueOf(i + 1), "song", status.queue().get(i)));
            }
            if (status.lastError() != null) {
                lines.add(messages.format("individual.session.status-error", "value", status.lastError()));
            }
            deliver(player, lines);
        }, () -> deliver(player, messages.format("individual.session.status-empty")));
    }

    // ------------------------------------------------------------------
    // /music queue
    // ------------------------------------------------------------------

    private void queue(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String action = invocation.argument(0).toLowerCase(Locale.ROOT);
        switch (action) {
            case "add" -> {
                String song = join(invocation.arguments().subList(1, invocation.size()));
                if (song.isBlank()) {
                    usage(player, "individual.usage.queue");
                    return;
                }
                service.enqueue(id, song).thenAccept(result -> deliver(player, describe(result)));
            }
            case "list" -> {
                List<String> queue = service.queue(id);
                List<String> lines = new ArrayList<>();
                lines.add(messages.format("individual.queue.header", "count", String.valueOf(queue.size())));
                if (queue.isEmpty()) {
                    lines.add(messages.format("individual.queue.empty"));
                }
                for (int i = 0; i < queue.size(); i++) {
                    lines.add(messages.format("individual.queue.entry",
                            "position", String.valueOf(i + 1), "song", queue.get(i)));
                }
                deliver(player, lines);
            }
            case "remove" -> {
                int position = parseInt(invocation.argument(1));
                if (position < 1) {
                    usage(player, "individual.usage.queue");
                    return;
                }
                service.removeFromQueue(id, position)
                        .thenAccept(result -> deliver(player, describe(result)));
            }
            case "clear" -> service.clearQueue(id).thenAccept(result -> deliver(player, describe(result)));
            default -> usage(player, "individual.usage.queue");
        }
    }

    // ------------------------------------------------------------------
    // /music repeat | volume | speed | fade | next | prev
    // ------------------------------------------------------------------

    private void repeat(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String value = invocation.argument(0).toLowerCase(Locale.ROOT);
        if (value.isBlank()) {
            deliver(player, messages.format("individual.repeat", "value", repeatLabel(service.repeat(id))));
            return;
        }
        RepeatMode mode = switch (value) {
            case "off", "none" -> RepeatMode.NONE;
            case "one" -> RepeatMode.ONE;
            case "all" -> RepeatMode.ALL;
            default -> null;
        };
        if (mode == null) {
            usage(player, "individual.usage.repeat");
            return;
        }
        deliver(player, messages.format("individual.repeat",
                "value", repeatLabel(service.setRepeat(id, mode))));
    }

    private void volume(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String value = invocation.argument(0);
        if (value.isBlank()) {
            deliver(player, messages.format("individual.volume", "value", String.valueOf(service.volume(id))));
            return;
        }
        int volume = parseInt(value);
        if (volume < 0) {
            usage(player, "individual.usage.volume");
            return;
        }
        service.setVolume(id, volume);
        deliver(player, messages.format("individual.volume", "value", String.valueOf(service.volume(id))));
    }

    private void speed(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        String value = invocation.argument(0);
        if (value.isBlank()) {
            deliver(player, messages.format("individual.speed", "value", String.valueOf(service.speed(id))));
            return;
        }
        double speed;
        try {
            speed = Double.parseDouble(value);
        } catch (NumberFormatException e) {
            usage(player, "individual.usage.speed");
            return;
        }
        if (speed <= 0) {
            usage(player, "individual.usage.speed");
            return;
        }
        service.setSpeed(id, speed);
        deliver(player, messages.format("individual.speed", "value", String.valueOf(service.speed(id))));
    }

    private void fade(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        UUID id = player.getUniqueId();
        switch (invocation.argument(0).toLowerCase(Locale.ROOT)) {
            case "in" -> {
                service.fadeIn(id);
                deliver(player, messages.format("individual.fade-in"));
            }
            case "out" -> {
                service.fadeOut(id);
                deliver(player, messages.format("individual.fade-out"));
            }
            default -> usage(player, "individual.usage.fade");
        }
    }

    private void run(CommandInvocation invocation, java.util.function.Function<UUID,
            java.util.concurrent.CompletableFuture<IndividualResult>> action) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        action.apply(player.getUniqueId()).thenAccept(result -> deliver(player, describe(result)));
    }

    // ------------------------------------------------------------------
    // Completion
    // ------------------------------------------------------------------

    private List<String> sessionComplete(CompletionRequest request) {
        List<String> arguments = request.arguments();
        if (arguments.size() <= 1) {
            return List.of("play", "playlist", "stop", "pause", "resume", "status");
        }
        return switch (arguments.get(0).toLowerCase(Locale.ROOT)) {
            case "play" -> songs();
            case "playlist" -> playlistNames(request);
            default -> List.of();
        };
    }

    private List<String> queueComplete(CompletionRequest request) {
        List<String> arguments = request.arguments();
        if (arguments.size() <= 1) {
            return List.of("add", "list", "remove", "clear");
        }
        return switch (arguments.get(0).toLowerCase(Locale.ROOT)) {
            case "add" -> songs();
            case "remove" -> {
                int size = request.source() instanceof BukkitCommandSource bukkit
                        && bukkit.sender() instanceof Player player
                        ? service.queue(player.getUniqueId()).size() : 0;
                List<String> positions = new ArrayList<>(size);
                for (int i = 1; i <= size; i++) {
                    positions.add(String.valueOf(i));
                }
                yield positions;
            }
            default -> List.of();
        };
    }

    private List<String> songs() {
        List<String> songs = new ArrayList<>(engine.songIds());
        songs.sort(String.CASE_INSENSITIVE_ORDER);
        return songs;
    }

    private List<String> playlistNames(CompletionRequest request) {
        if (request.source() instanceof BukkitCommandSource bukkit
                && bukkit.sender() instanceof Player player) {
            List<String> names = new ArrayList<>(playlists.forPlayer(player.getUniqueId()).playlistNames());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            return names;
        }
        return List.of();
    }

    private List<String> noCompletion(CompletionRequest request) {
        return List.of();
    }

    private static List<String> volumeOptions() {
        List<String> values = new ArrayList<>(11);
        for (int i = 0; i <= 100; i += 10) {
            values.add(String.valueOf(i));
        }
        return values;
    }

    private static List<String> speedOptions() {
        return List.of("0.5", "0.75", "1.0", "1.25", "1.5", "2.0");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String describe(IndividualResult result) {
        return switch (result) {
            case IndividualResult.Playing(var song) ->
                    messages.format("individual.session.started", "song", song);
            case IndividualResult.Queued(var song, var position) ->
                    messages.format("individual.queue.added", "song", song,
                            "position", String.valueOf(position));
            case IndividualResult.Removed(var song, var position) ->
                    messages.format("individual.queue.removed", "song", song,
                            "position", String.valueOf(position));
            case IndividualResult.Cleared(var count) ->
                    messages.format("individual.queue.cleared", "count", String.valueOf(count));
            case IndividualResult.Stopped() -> messages.format("individual.session.stopped");
            case IndividualResult.Paused() -> messages.format("individual.session.paused");
            case IndividualResult.Resumed() -> messages.format("individual.session.resumed");
            case IndividualResult.Rejected(var reason, var detail) ->
                    messages.format("individual.errors." + reasonKey(reason), "value", detail);
        };
    }

    private static String reasonKey(IndividualResult.Reason reason) {
        return switch (reason) {
            case UNKNOWN_SONG -> "unknown-song";
            case NOTHING_PLAYING -> "nothing-playing";
            case NO_SESSION -> "no-session";
            case EMPTY_QUEUE -> "empty-queue";
            case PLAYLIST_NOT_FOUND -> "playlist-not-found";
            case PLAYLIST_EMPTY -> "playlist-empty";
            case INVALID_ARGUMENT -> "invalid-argument";
            case STORAGE_FAILURE -> "storage-failure";
            case PLAYBACK_FAILED -> "playback-failed";
            case REPLACED -> "replaced";
        };
    }

    private static String repeatLabel(RepeatMode mode) {
        return switch (mode) {
            case NONE -> "off";
            case ONE -> "one";
            case ALL -> "all";
        };
    }

    private void usage(Player player, String key) {
        deliver(player, messages.prefixed(key));
    }

    private void deliver(Player player, String line) {
        deliver(player, List.of(line));
    }

    private void deliver(Player player, List<String> lines) {
        scheduler.runOnEntity(player, () -> {
            if (player.isOnline()) {
                player.sendMessage(lines.toArray(new String[0]));
            }
        });
    }

    private Player player(CommandInvocation invocation) {
        if (invocation.source() instanceof BukkitCommandSource bukkit
                && bukkit.sender() instanceof Player player) {
            return player;
        }
        invocation.source().sendMessage(messages.prefixed("errors.player-only"));
        return null;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String join(List<String> args) {
        String joined = String.join(" ", args);
        if (joined.length() >= 2 && joined.charAt(0) == '"' && joined.charAt(joined.length() - 1) == '"') {
            joined = joined.substring(1, joined.length() - 1);
        }
        return joined;
    }
}
