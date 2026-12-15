package com.tofemusic.disco;

import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaylistRepeat;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Admin command for disco regions: select a cuboid, assign a server playlist,
 * toggle or delete it.
 */
public final class DiscoCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "pos1", "pos2", "create", "delete", "toggle", "playlist", "list");

    private final DiscoManager manager;
    private final DiscoStore store;
    private final PlaylistAPI playlists;
    private final Messages messages;
    private final Logger logger;
    private final Map<UUID, Location> corner1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> corner2 = new ConcurrentHashMap<>();

    public DiscoCommand(DiscoManager manager, DiscoStore store, PlaylistAPI playlists,
                        Messages messages, Logger logger) {
        this.manager = manager;
        this.store = store;
        this.playlists = playlists;
        this.messages = messages;
        this.logger = logger;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            if (args.length == 0) {
                usage(sender);
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "pos1" -> setCorner(sender, corner1, "disco.pos1");
                case "pos2" -> setCorner(sender, corner2, "disco.pos2");
                case "create" -> create(sender, args);
                case "delete" -> delete(sender, args);
                case "toggle" -> toggle(sender, args);
                case "playlist" -> setPlaylist(sender, args);
                case "list" -> list(sender);
                default -> usage(sender);
            }
        } catch (RuntimeException e) {
            sender.sendMessage(messages.prefixed("errors.internal"));
            logger.log(Level.SEVERE, "TofeMusic: /musicdisco threw unexpectedly", e);
        }
        return true;
    }

    private void setCorner(CommandSender sender, Map<UUID, Location> corners, String messageKey) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.prefixed("disco.player-only"));
            return;
        }
        Location location = player.getLocation();
        corners.put(player.getUniqueId(), location);
        sender.sendMessage(messages.prefixed(messageKey,
                "pos", location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()));
    }

    private void create(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.prefixed("disco.player-only"));
            return;
        }
        if (args.length < 3) {
            usage(sender);
            return;
        }
        String name = args[1];
        if (!validName(name)) {
            sender.sendMessage(messages.prefixed("disco.invalid-name"));
            return;
        }
        Location first = corner1.get(player.getUniqueId());
        Location second = corner2.get(player.getUniqueId());
        if (first == null || second == null) {
            sender.sendMessage(messages.prefixed("disco.need-positions"));
            return;
        }
        if (first.getWorld() == null || second.getWorld() == null
                || !first.getWorld().getName().equals(second.getWorld().getName())) {
            sender.sendMessage(messages.prefixed("disco.world-mismatch"));
            return;
        }
        String playlistName = resolvePlaylistName(join(args, 2));
        if (playlistName == null) {
            sender.sendMessage(messages.prefixed("disco.unknown-playlist", "playlist", join(args, 2)));
            return;
        }
        DiscoRegion region = new DiscoRegion(name, first.getWorld().getName(),
                first.getBlockX(), first.getBlockY(), first.getBlockZ(),
                second.getBlockX(), second.getBlockY(), second.getBlockZ(),
                playlistName, true);
        manager.putRegion(region);
        playlists.setRepeat(playlistName, PlaylistRepeat.ALL);
        persist();
        manager.refreshAll();
        sender.sendMessage(messages.prefixed("disco.created", "region", region.name(),
                "playlist", playlistName));
    }

    private void delete(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return;
        }
        if (manager.region(args[1]).isEmpty()) {
            sender.sendMessage(messages.prefixed("disco.unknown-region", "region", args[1]));
            return;
        }
        manager.removeRegion(args[1]);
        persist();
        manager.refreshAll();
        sender.sendMessage(messages.prefixed("disco.deleted", "region", args[1]));
    }

    private void toggle(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return;
        }
        DiscoRegion region = manager.region(args[1]).orElse(null);
        if (region == null) {
            sender.sendMessage(messages.prefixed("disco.unknown-region", "region", args[1]));
            return;
        }
        DiscoRegion updated = region.withEnabled(!region.enabled());
        manager.putRegion(updated);
        persist();
        manager.refreshAll();
        sender.sendMessage(messages.prefixed("disco.toggled", "region", updated.name(),
                "state", messages.format(updated.enabled() ? "gui.value.on" : "gui.value.off")));
    }

    private void setPlaylist(CommandSender sender, String[] args) {
        if (args.length < 3) {
            usage(sender);
            return;
        }
        DiscoRegion region = manager.region(args[1]).orElse(null);
        if (region == null) {
            sender.sendMessage(messages.prefixed("disco.unknown-region", "region", args[1]));
            return;
        }
        String playlistName = resolvePlaylistName(join(args, 2));
        if (playlistName == null) {
            sender.sendMessage(messages.prefixed("disco.unknown-playlist", "playlist", join(args, 2)));
            return;
        }
        manager.putRegion(region.withPlaylist(playlistName));
        playlists.setRepeat(playlistName, PlaylistRepeat.ALL);
        persist();
        manager.refreshAll();
        sender.sendMessage(messages.prefixed("disco.playlist-set", "region", region.name(),
                "playlist", playlistName));
    }

    private void list(CommandSender sender) {
        List<DiscoRegion> regions = manager.regions();
        sender.sendMessage(messages.prefixed("disco.list.header", "count", String.valueOf(regions.size())));
        if (regions.isEmpty()) {
            sender.sendMessage(messages.prefixed("disco.list.empty"));
            return;
        }
        for (DiscoRegion region : regions) {
            sender.sendMessage(messages.format("disco.list.entry",
                    "region", region.name(),
                    "playlist", region.playlistName(),
                    "world", region.world(),
                    "state", messages.format(region.enabled() ? "gui.value.on" : "gui.value.off")));
        }
    }

    private String resolvePlaylistName(String typed) {
        for (String name : playlists.playlistNames()) {
            if (name.equalsIgnoreCase(typed)) {
                return name;
            }
        }
        return null;
    }

    private void persist() {
        store.saveAll(manager.regions());
    }

    private void usage(CommandSender sender) {
        sender.sendMessage(messages.prefixed("disco.usage"));
    }

    private static boolean validName(String name) {
        return name != null && name.matches("[A-Za-z0-9_-]{1,32}");
    }

    private static String join(String[] args, int from) {
        StringBuilder out = new StringBuilder();
        for (int i = from; i < args.length; i++) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(args[i]);
        }
        return out.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("tofemusic.disco")) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "delete", "toggle", "playlist" -> filter(regionNames(), args[1]);
                default -> List.of();
            };
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("create") || args[0].equalsIgnoreCase("playlist"))) {
            return filter(playlists.playlistNames(), args[2]);
        }
        return List.of();
    }

    private List<String> regionNames() {
        List<String> names = new ArrayList<>();
        for (DiscoRegion region : manager.regions()) {
            names.add(region.name());
        }
        return names;
    }

    private static List<String> filter(List<String> candidates, String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(candidate);
            }
        }
        return result;
    }
}
