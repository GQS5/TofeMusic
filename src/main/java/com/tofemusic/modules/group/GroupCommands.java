package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CommandSpec;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.ModuleCommands;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The {@code /music disco} branch: region administration under the core-owned
 * {@code /music} root. Only administrators with {@link #PERMISSION} can use it;
 * regular players just hear the region music.
 */
public final class GroupCommands {

    public static final String ROOT = "music";
    public static final String BRANCH = "disco";
    public static final String PERMISSION = "tofemusic.disco";

    private static final List<String> ACTIONS = List.of(
            "pos1", "pos2", "clear", "create", "delete", "list", "info", "playlist",
            "mode", "repeat", "silent", "start", "stop", "next", "prev", "session", "help");

    private final GroupPlaybackService api;
    private final GroupRegionManager regions;
    private final GroupRegionSelection selection;
    private final PlaylistAPI playlists;
    private final PlatformScheduler scheduler;
    private final Messages messages;

    public GroupCommands(GroupPlaybackService api, GroupRegionManager regions,
                         GroupRegionSelection selection, PlaylistAPI playlists,
                         PlatformScheduler scheduler, Messages messages) {
        this.api = api;
        this.regions = regions;
        this.selection = selection;
        this.playlists = playlists;
        this.scheduler = scheduler;
        this.messages = messages;
    }

    public void register(ModuleCommands commands) {
        commands.registerBranch(ROOT, new Subcommand(BRANCH,
                "Manage Music Disco regions", PERMISSION, this::handle, this::complete));
    }

    // ------------------------------------------------------------------
    // Dispatch
    // ------------------------------------------------------------------

    private void handle(CommandInvocation invocation) {
        Player player = player(invocation);
        if (player == null) {
            return;
        }
        String action = invocation.argument(0).toLowerCase(Locale.ROOT);
        switch (action) {
            case "pos1" -> position(player, invocation, true);
            case "pos2" -> position(player, invocation, false);
            case "clear" -> {
                selection.clear(player.getUniqueId());
                reply(player, messages.format("group.selection.cleared"));
            }
            case "create" -> create(player, invocation);
            case "delete" -> delete(player, invocation);
            case "list" -> list(player);
            case "info" -> info(player, invocation);
            case "playlist" -> assignPlaylist(player, invocation);
            case "mode" -> setMode(player, invocation);
            case "repeat" -> setRepeat(player, invocation);
            case "silent" -> setSilent(player, invocation);
            case "start" -> start(player, invocation);
            case "stop" -> stop(player, invocation);
            case "next" -> move(player, invocation, true);
            case "prev" -> move(player, invocation, false);
            case "session" -> session(player, invocation);
            case "help" -> reply(player, messages.format("group.usage.disco"));
            default -> reply(player, messages.format("group.usage.disco"));
        }
    }

    // ------------------------------------------------------------------
    // Selection and regions
    // ------------------------------------------------------------------

    private void position(Player player, CommandInvocation invocation, boolean first) {
        int x;
        int y;
        int z;
        if (invocation.size() >= 4) {
            x = parseInt(invocation.argument(1));
            y = parseInt(invocation.argument(2));
            z = parseInt(invocation.argument(3));
            if (x == Integer.MIN_VALUE || y == Integer.MIN_VALUE || z == Integer.MIN_VALUE) {
                reply(player, messages.prefixed("group.usage.disco"));
                return;
            }
        } else {
            Block target = player.getTargetBlockExact(8);
            if (target != null) {
                x = target.getX();
                y = target.getY();
                z = target.getZ();
            } else {
                x = player.getLocation().getBlockX();
                y = player.getLocation().getBlockY();
                z = player.getLocation().getBlockZ();
            }
        }
        if (first) {
            selection.setPos1(player.getUniqueId(), player.getWorld().getUID(), x, y, z);
        } else {
            selection.setPos2(player.getUniqueId(), player.getWorld().getUID(), x, y, z);
        }
        reply(player, messages.format(first ? "group.selection.pos1" : "group.selection.pos2",
                "value", x + "," + y + "," + z));
    }

    private void create(Player player, CommandInvocation invocation) {
        String name = invocation.argument(1);
        if (name.isBlank()) {
            reply(player, messages.prefixed("group.usage.disco"));
            return;
        }
        GroupRegionSelection.Outcome outcome = selection.evaluate(player.getUniqueId());
        switch (outcome) {
            case GroupRegionSelection.Ready ready -> {
                GroupPlaybackMode mode = GroupPlaybackMode.SYNC;
                int playlistIndex = 2;
                if (invocation.size() >= 3 && isMode(invocation.argument(2))) {
                    mode = GroupPlaybackMode.parse(invocation.argument(2));
                    playlistIndex = 3;
                }
                String playlist = invocation.size() > playlistIndex
                        ? join(invocation.arguments().subList(playlistIndex, invocation.size()))
                        : null;
                api.createRegion(name, ready.worldId(), ready.bounds(), mode, playlist, RepeatMode.NONE)
                        .thenAccept(result -> deliver(player, describe(result)));
            }
            case GroupRegionSelection.Incomplete incomplete ->
                    reply(player, messages.format("group.selection.incomplete",
                            "value", incomplete.missing()));
            case GroupRegionSelection.Invalid invalid ->
                    reply(player, messages.format("group.selection.invalid", "reason", invalid.reason()));
        }
    }

    private void delete(Player player, CommandInvocation invocation) {
        String name = invocation.argument(1);
        api.deleteRegion(name).thenAccept(result -> deliver(player, describe(result)));
    }

    private void list(Player player) {
        List<GroupRegion> all = regions.regions();
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("group.region.header", "count", String.valueOf(all.size())));
        if (all.isEmpty()) {
            lines.add(messages.format("group.region.none"));
        }
        for (GroupRegion region : all) {
            lines.add(messages.format("group.region.line",
                    "name", region.name(),
                    "mode", region.mode().name(),
                    "playlist", region.playlist() == null ? "-" : region.playlist(),
                    "repeat", region.repeat().name()));
        }
        reply(player, lines);
    }

    private void info(Player player, CommandInvocation invocation) {
        GroupRegion region = regions.find(invocation.argument(1)).orElse(null);
        if (region == null) {
            reply(player, messages.format("group.region.not-found", "name", invocation.argument(1)));
            return;
        }
        GroupStatus status = api.status(region.name()).orElse(GroupStatus.idle(region));
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("group.region.info-header", "name", region.name()));
        lines.add(messages.format("group.region.info-world", "value", region.worldId().toString()));
        lines.add(messages.format("group.region.info-bounds", "value", region.bounds().describe()));
        lines.add(messages.format("group.region.info-config", "mode", region.mode().name(),
                "playlist", region.playlist() == null ? "-" : region.playlist(),
                "repeat", region.repeat().name(),
                "silent", region.silent() ? messages.format("gui.value.on")
                        : messages.format("gui.value.off")));
        lines.add(messages.format("group.region.info-session",
                "active", status.sessionActive() ? messages.format("gui.value.on")
                        : messages.format("gui.value.off"),
                "song", status.currentSong() == null ? "-" : status.currentSong(),
                "position", String.format(Locale.ROOT, "%.1f", status.positionSeconds()),
                "players", String.valueOf(status.participantCount())));
        reply(player, lines);
    }

    private void assignPlaylist(Player player, CommandInvocation invocation) {
        String name = invocation.argument(1);
        String playlist = join(invocation.arguments().subList(2, invocation.size()));
        if (playlist.isBlank()) {
            reply(player, messages.prefixed("group.usage.disco"));
            return;
        }
        api.assignPlaylist(name, playlist).thenAccept(result -> deliver(player, describe(result)));
    }

    private void setMode(Player player, CommandInvocation invocation) {
        String value = invocation.argument(2).toLowerCase(Locale.ROOT);
        if (!isMode(value)) {
            reply(player, messages.prefixed("group.usage.disco"));
            return;
        }
        api.setMode(invocation.argument(1), GroupPlaybackMode.parse(value))
                .thenAccept(result -> deliver(player, describe(result)));
    }

    private void setRepeat(Player player, CommandInvocation invocation) {
        RepeatMode repeat = parseRepeat(invocation.argument(2));
        if (repeat == null) {
            reply(player, messages.prefixed("group.usage.disco"));
            return;
        }
        api.setRepeat(invocation.argument(1), repeat)
                .thenAccept(result -> deliver(player, describe(result)));
    }

    private void setSilent(Player player, CommandInvocation invocation) {
        String value = invocation.argument(2).toLowerCase(Locale.ROOT);
        Boolean silent = switch (value) {
            case "on", "true", "yes" -> Boolean.TRUE;
            case "off", "false", "no" -> Boolean.FALSE;
            default -> null;
        };
        if (silent == null) {
            reply(player, messages.prefixed("group.usage.disco"));
            return;
        }
        api.setSilent(invocation.argument(1), silent)
                .thenAccept(result -> deliver(player, describe(result)));
    }

    private void start(Player player, CommandInvocation invocation) {
        api.start(invocation.argument(1)).thenAccept(result -> deliver(player, describe(result)));
    }

    private void stop(Player player, CommandInvocation invocation) {
        api.stop(invocation.argument(1)).thenAccept(result -> deliver(player, describe(result)));
    }

    private void move(Player player, CommandInvocation invocation, boolean forward) {
        (forward ? api.next(invocation.argument(1)) : api.previous(invocation.argument(1)))
                .thenAccept(result -> deliver(player, describe(result)));
    }

    private void session(Player player, CommandInvocation invocation) {
        if (!invocation.argument(1).isBlank()) {
            info(player, invocation);
            return;
        }
        List<GroupStatus> statuses = api.sessions();
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("group.session.header", "count", String.valueOf(statuses.size())));
        if (statuses.isEmpty()) {
            lines.add(messages.format("group.session.none"));
        }
        for (GroupStatus status : statuses) {
            lines.add(messages.format("group.session.line",
                    "region", status.region(),
                    "song", status.currentSong() == null ? "-" : status.currentSong(),
                    "players", String.valueOf(status.participantCount())));
        }
        reply(player, lines);
    }

    // ------------------------------------------------------------------
    // Completion
    // ------------------------------------------------------------------

    private List<String> complete(CompletionRequest request) {
        List<String> args = request.arguments();
        if (args.size() <= 1) {
            return ACTIONS;
        }
        String action = args.get(0).toLowerCase(Locale.ROOT);
        int index = args.size() - 1;
        return switch (action) {
            case "delete", "info", "start", "stop", "next", "prev", "session" ->
                    index == 1 ? regionNames() : List.of();
            case "playlist" -> index == 1 ? regionNames()
                    : index == 2 ? playlistNames(request) : List.of();
            case "mode" -> index == 1 ? regionNames()
                    : index == 2 ? List.of("sync", "on_entry") : List.of();
            case "repeat" -> index == 1 ? regionNames()
                    : index == 2 ? List.of("off", "one", "all") : List.of();
            case "silent" -> index == 1 ? regionNames()
                    : index == 2 ? List.of("on", "off") : List.of();
            case "create" -> index == 2 ? List.of("sync", "on_entry")
                    : index == 3 ? playlistNames(request) : List.of();
            default -> List.of();
        };
    }

    private List<String> regionNames() {
        return regions.regions().stream().map(GroupRegion::name).toList();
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

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private String describe(GroupResult result) {
        return switch (result) {
            case GroupResult.RegionSaved(var region) ->
                    messages.format("group.region.saved", "name", region.name());
            case GroupResult.RegionDeleted(var name) ->
                    messages.format("group.region.deleted", "name", name);
            case GroupResult.Started(var status) ->
                    messages.format("group.session.started", "name", status.region());
            case GroupResult.Stopped(var name) ->
                    messages.format("group.session.stopped", "name", name);
            case GroupResult.Advanced(var status) ->
                    status.currentSong() == null
                            ? messages.format("group.session.stopped", "name", status.region())
                            : messages.format("group.session.advanced", "song", status.currentSong());
            case GroupResult.Rejected(var reason, var detail) ->
                    messages.format("group.errors." + reasonKey(reason), "value", detail);
        };
    }

    private static String reasonKey(GroupResult.Reason reason) {
        return switch (reason) {
            case REGION_EXISTS -> "region-exists";
            case REGION_NOT_FOUND -> "region-not-found";
            case INVALID_NAME -> "invalid-name";
            case INVALID_BOUNDS -> "invalid-bounds";
            case OVERLAP -> "overlap";
            case LIMIT_REACHED -> "limit-reached";
            case PLAYLIST_NOT_FOUND -> "playlist-not-found";
            case PLAYLIST_EMPTY -> "playlist-empty";
            case STORAGE_FAILURE -> "storage-failure";
            case NOT_READY -> "not-ready";
            case NO_SESSION -> "no-session";
            case INVALID_ARGUMENT -> "invalid-argument";
        };
    }

    private void reply(Player player, String line) {
        reply(player, List.of(line));
    }

    private void reply(Player player, List<String> lines) {
        scheduler.runOnEntity(player, () -> {
            if (player.isOnline()) {
                player.sendMessage(lines.toArray(new String[0]));
            }
        });
    }

    private void deliver(Player player, String line) {
        reply(player, line);
    }

    private static Player player(CommandInvocation invocation) {
        if (invocation.source() instanceof BukkitCommandSource bukkit
                && bukkit.sender() instanceof Player player) {
            return player;
        }
        invocation.source().sendMessage("This command can only be used by players.");
        return null;
    }

    private static boolean isMode(String value) {
        String lower = value == null ? "" : value.toLowerCase(Locale.ROOT);
        return lower.equals("sync") || lower.equals("on_entry") || lower.equals("on-entry");
    }

    private static RepeatMode parseRepeat(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "off", "none" -> RepeatMode.NONE;
            case "one" -> RepeatMode.ONE;
            case "all" -> RepeatMode.ALL;
            default -> null;
        };
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return Integer.MIN_VALUE;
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
