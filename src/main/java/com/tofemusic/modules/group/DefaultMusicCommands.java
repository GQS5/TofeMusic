package com.tofemusic.modules.group;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.command.bukkit.BukkitCommandSource;
import com.tofemusic.core.command.CommandInvocation;
import com.tofemusic.core.command.CompletionRequest;
import com.tofemusic.core.command.ModuleCommands;
import com.tofemusic.core.command.Subcommand;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The {@code /music default} branch: administrator control of the ambient
 * Default Music system under the core-owned {@code /music} root.
 *
 * <p>Everything is guarded by {@link #PERMISSION} ({@code tofemusic.default};
 * {@code tofemusic.admin} implies it). Regular players cannot manage default
 * music - they only hear it. Tab completion is permission-aware through the
 * command registry and reflects the current playlists and world assignments.</p>
 */
public final class DefaultMusicCommands {

    public static final String ROOT = "music";
    public static final String BRANCH = "default";
    public static final String PERMISSION = "tofemusic.default";

    private static final List<String> ACTIONS = List.of(
            "list", "global", "world", "fade", "repeat", "player", "help");

    /** Resolves world names/ids without touching world state off-thread. */
    public interface WorldLookup {

        Optional<UUID> find(String nameOrId);

        default List<String> names() {
            return List.of();
        }

        default Optional<String> nameOf(UUID worldId) {
            return Optional.empty();
        }

        static WorldLookup none() {
            return new WorldLookup() {
                @Override
                public Optional<UUID> find(String nameOrId) {
                    return Optional.empty();
                }
            };
        }

        /** Production lookup backed by Bukkit; safe (empty) when no server exists. */
        static WorldLookup bukkitWorlds() {
            return new WorldLookup() {
                @Override
                public Optional<UUID> find(String nameOrId) {
                    if (nameOrId == null || nameOrId.isBlank()) {
                        return Optional.empty();
                    }
                    try {
                        World world = Bukkit.getWorld(nameOrId);
                        if (world != null) {
                            return Optional.of(world.getUID());
                        }
                        try {
                            // An unloaded world keeps its stable UUID assignment.
                            return Optional.of(UUID.fromString(nameOrId));
                        } catch (IllegalArgumentException notUuid) {
                            return Optional.empty();
                        }
                    } catch (RuntimeException headless) {
                        return Optional.empty();
                    }
                }

                @Override
                public List<String> names() {
                    try {
                        return Bukkit.getWorlds().stream().map(World::getName).toList();
                    } catch (RuntimeException headless) {
                        return List.of();
                    }
                }

                @Override
                public Optional<String> nameOf(UUID worldId) {
                    if (worldId == null) {
                        return Optional.empty();
                    }
                    try {
                        World world = Bukkit.getWorld(worldId);
                        return world == null ? Optional.empty() : Optional.of(world.getName());
                    } catch (RuntimeException headless) {
                        return Optional.empty();
                    }
                }
            };
        }
    }

    private final DefaultMusicService service;
    private final PlaylistAPI playlists;
    private final PlatformScheduler scheduler;
    private final Messages messages;
    private final WorldLookup worlds;
    private final Supplier<Collection<? extends Player>> onlinePlayers;

    public DefaultMusicCommands(DefaultMusicService service, PlaylistAPI playlists,
                                PlatformScheduler scheduler, Messages messages,
                                WorldLookup worlds,
                                Supplier<Collection<? extends Player>> onlinePlayers) {
        this.service = service;
        this.playlists = playlists;
        this.scheduler = scheduler;
        this.messages = messages;
        this.worlds = worlds == null ? WorldLookup.none() : worlds;
        this.onlinePlayers = onlinePlayers == null ? List::of : onlinePlayers;
    }

    public void register(ModuleCommands commands) {
        commands.registerBranch(ROOT, new Subcommand(BRANCH,
                "Manage ambient default music", PERMISSION, this::handle, this::complete));
    }

    // ------------------------------------------------------------------
    // Dispatch
    // ------------------------------------------------------------------

    private void handle(CommandInvocation invocation) {
        String action = invocation.argument(0).toLowerCase(Locale.ROOT);
        switch (action) {
            case "list", "info", "status" -> list(invocation);
            case "global" -> global(invocation);
            case "world" -> world(invocation);
            case "fade" -> fade(invocation);
            case "repeat" -> repeat(invocation);
            case "player" -> player(invocation);
            case "help" -> reply(invocation, messages.format("group.default.usage"));
            default -> reply(invocation, messages.format("group.default.usage"));
        }
    }

    private void list(CommandInvocation invocation) {
        DefaultMusicAssignment assignment = service.assignments();
        DefaultMusicConfig config = service.config();
        List<String> lines = new ArrayList<>();
        lines.add(messages.format("group.default.header"));
        lines.add(messages.format("group.default.global",
                "playlist", assignment.globalPlaylist() == null ? "-" : assignment.globalPlaylist()));
        if (assignment.worldPlaylists().isEmpty()) {
            lines.add(messages.format("group.default.no-worlds"));
        } else {
            assignment.worldPlaylists().entrySet().stream()
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .forEach(entry -> lines.add(messages.format("group.default.world",
                            "world", worldLabel(entry.getKey()),
                            "playlist", entry.getValue())));
        }
        lines.add(messages.format("group.default.config",
                "fade", String.format(Locale.ROOT, "%.1f", config.fadeSeconds()),
                "repeat", config.repeat().name()));
        reply(invocation, lines);
    }

    private void global(CommandInvocation invocation) {
        String value = join(invocation, 1);
        if (value.isBlank()) {
            String global = service.assignments().globalPlaylist();
            reply(invocation, messages.format("group.default.global",
                    "playlist", global == null ? "-" : global));
            return;
        }
        if (isRemove(value)) {
            service.clearGlobalPlaylist().thenAccept(result -> reply(invocation, describe(result)));
            return;
        }
        service.setGlobalPlaylist(value).thenAccept(result -> reply(invocation, describe(result)));
    }

    private void world(CommandInvocation invocation) {
        String worldArg = invocation.argument(1);
        if (worldArg.isBlank()) {
            reply(invocation, messages.format("group.default.usage"));
            return;
        }
        Optional<UUID> worldId = worlds.find(worldArg);
        if (worldId.isEmpty()) {
            reply(invocation, messages.format("group.default.world-unknown", "value", worldArg));
            return;
        }
        String value = join(invocation, 2);
        if (value.isBlank()) {
            String playlist = service.assignments().forWorld(worldId.get()).orElse("-");
            reply(invocation, messages.format("group.default.world",
                    "world", worldLabel(worldId.get()), "playlist", playlist));
            return;
        }
        if (isRemove(value)) {
            service.clearWorldPlaylist(worldId.get())
                    .thenAccept(result -> reply(invocation, describeWorld(result, worldId.get())));
            return;
        }
        service.setWorldPlaylist(worldId.get(), value)
                .thenAccept(result -> reply(invocation, describeWorld(result, worldId.get())));
    }

    private void fade(CommandInvocation invocation) {
        String value = invocation.argument(1);
        if (value.isBlank()) {
            reply(invocation, messages.format("group.default.config",
                    "fade", String.format(Locale.ROOT, "%.1f", service.config().fadeSeconds()),
                    "repeat", service.config().repeat().name()));
            return;
        }
        double seconds;
        try {
            seconds = Double.parseDouble(value);
        } catch (NumberFormatException e) {
            reply(invocation, messages.format("group.default.errors.invalid-argument", "value", value));
            return;
        }
        if (seconds < 0 || seconds > (DefaultMusicConfig.MAX_FADE_MILLIS / 1000.0)) {
            reply(invocation, messages.format("group.default.errors.invalid-argument", "value", value));
            return;
        }
        service.setFadeMillis(Math.round(seconds * 1000.0))
                .thenAccept(result -> reply(invocation, describe(result)));
    }

    private void repeat(CommandInvocation invocation) {
        String value = invocation.argument(1);
        if (value.isBlank()) {
            reply(invocation, messages.format("group.default.config",
                    "fade", String.format(Locale.ROOT, "%.1f", service.config().fadeSeconds()),
                    "repeat", service.config().repeat().name()));
            return;
        }
        RepeatMode repeat = DefaultMusicConfig.parseRepeat(value);
        if (repeat == null) {
            reply(invocation, messages.format("group.default.errors.invalid-argument", "value", value));
            return;
        }
        service.setRepeat(repeat).thenAccept(result -> reply(invocation, describe(result)));
    }

    private void player(CommandInvocation invocation) {
        String name = join(invocation, 1);
        UUID target;
        if (name.isBlank()) {
            if (!(invocation.source() instanceof BukkitCommandSource bukkit)
                    || !(bukkit.sender() instanceof Player player)) {
                reply(invocation, messages.format("group.default.usage"));
                return;
            }
            target = player.getUniqueId();
        } else {
            Optional<? extends Player> match = onlinePlayers.get().stream()
                    .filter(candidate -> candidate.getName().equalsIgnoreCase(name))
                    .findFirst();
            if (match.isEmpty()) {
                reply(invocation, messages.format("group.default.player-unknown", "value", name));
                return;
            }
            target = match.get().getUniqueId();
        }
        Optional<PlayerMusicSourceState> state = service.currentSource(target);
        if (state.isEmpty()) {
            reply(invocation, messages.format("group.default.player-none", "player", target.toString()));
            return;
        }
        PlayerMusicSourceState source = state.get();
        reply(invocation, List.of(
                messages.format("group.default.player-header", "player", target.toString()),
                messages.format("group.default.player-source",
                        "kind", source.kind().name(),
                        "region", source.region() == null ? "-" : source.region(),
                        "playlist", source.playlist() == null ? "-" : source.playlist()),
                messages.format("group.default.player-song",
                        "song", source.song() == null ? "-" : source.song(),
                        "fading", source.fading() ? "yes" : "no")));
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
            case "global" -> index == 1 ? merge(playlistNames(), List.of("remove")) : List.of();
            case "world" -> index == 1 ? worldNames()
                    : index == 2 ? merge(playlistNames(), List.of("remove")) : List.of();
            case "fade" -> index == 1 ? List.of("0", "0.5", "1", "2", "3", "5") : List.of();
            case "repeat" -> index == 1 ? List.of("off", "one", "all") : List.of();
            case "player" -> index == 1 ? onlineNames() : List.of();
            default -> List.of();
        };
    }

    private List<String> playlistNames() {
        try {
            List<String> names = new ArrayList<>(playlists.playlistNames());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            return names;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private List<String> worldNames() {
        List<String> names = new ArrayList<>(worlds.names());
        for (UUID worldId : service.assignments().worldPlaylists().keySet()) {
            if (!names.contains(worldId.toString())) {
                names.add(worldId.toString());
            }
        }
        return names;
    }

    private List<String> onlineNames() {
        return onlinePlayers.get().stream().map(Player::getName).sorted().toList();
    }

    private static List<String> merge(List<String> first, List<String> second) {
        List<String> merged = new ArrayList<>(first);
        merged.addAll(second);
        return merged;
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private String describe(DefaultMusicResult result) {
        return switch (result) {
            case DefaultMusicResult.Applied applied -> messages.format("group.default.applied",
                    "global", applied.assignment().globalPlaylist() == null
                            ? "-" : applied.assignment().globalPlaylist(),
                    "worlds", String.valueOf(applied.assignment().worldPlaylists().size()),
                    "fade", String.format(Locale.ROOT, "%.1f", applied.config().fadeSeconds()),
                    "repeat", applied.config().repeat().name());
            case DefaultMusicResult.TransitionRequested requested ->
                    messages.format("group.default.transition",
                            "player", requested.playerId().toString(),
                            "kind", requested.state().kind().name(),
                            "region", requested.state().region() == null ? "-" : requested.state().region(),
                            "playlist", requested.state().playlist() == null ? "-" : requested.state().playlist(),
                            "song", requested.state().song() == null ? "-" : requested.state().song());
            case DefaultMusicResult.Rejected rejected ->
                    messages.format("group.default.errors." + reasonKey(rejected.reason()),
                            "value", rejected.detail());
        };
    }

    private String describeWorld(DefaultMusicResult result, UUID worldId) {
        if (result instanceof DefaultMusicResult.Applied applied) {
            String playlist = applied.assignment().forWorld(worldId).orElse(null);
            return playlist == null
                    ? messages.format("group.default.world-cleared", "world", worldLabel(worldId))
                    : messages.format("group.default.world-set",
                    "world", worldLabel(worldId), "playlist", playlist);
        }
        return describe(result);
    }

    private static String reasonKey(DefaultMusicResult.Reason reason) {
        return switch (reason) {
            case INVALID_ARGUMENT -> "invalid-argument";
            case PLAYLIST_NOT_FOUND -> "playlist-not-found";
            case PLAYLIST_EMPTY -> "playlist-empty";
            case WORLD_NOT_FOUND -> "world-not-found";
            case STORAGE_FAILURE -> "storage-failure";
            case NOT_READY -> "not-ready";
        };
    }

    private String worldLabel(UUID worldId) {
        return worlds.nameOf(worldId).map(name -> name + " (" + worldId + ")")
                .orElse(worldId.toString());
    }

    private static boolean isRemove(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.equals("remove") || lower.equals("clear") || lower.equals("none");
    }

    private static String join(CommandInvocation invocation, int from) {
        if (invocation.size() <= from) {
            return "";
        }
        String joined = String.join(" ", invocation.arguments().subList(from, invocation.size()));
        if (joined.length() >= 2 && joined.charAt(0) == '"'
                && joined.charAt(joined.length() - 1) == '"') {
            joined = joined.substring(1, joined.length() - 1);
        }
        return joined.trim();
    }

    private void reply(CommandInvocation invocation, String line) {
        reply(invocation, List.of(line));
    }

    private void reply(CommandInvocation invocation, List<String> lines) {
        if (invocation.source() instanceof BukkitCommandSource bukkit
                && bukkit.sender() instanceof Player player) {
            scheduler.runOnEntity(player, () -> {
                if (player.isOnline()) {
                    player.sendMessage(lines.toArray(new String[0]));
                }
            });
        } else {
            for (String line : lines) {
                invocation.source().sendMessage(line);
            }
        }
    }
}
