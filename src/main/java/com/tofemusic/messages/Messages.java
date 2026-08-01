package com.tofemusic.messages;

import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads user-facing text from {@code messages.yml} and formats it with
 * {@code {placeholder}} substitution. Every message has a code-side fallback so
 * a missing or partial {@code messages.yml} key can never produce a blank line
 * or a thrown exception.
 */
public final class Messages {

    private static final Map<String, String> FALLBACKS = Map.ofEntries(
            Map.entry("prefix", "&8[&bTofeMusic&8]&r "),
            Map.entry("errors.no-permission", "&cYou do not have permission to use this command. &7({permission})"),
            Map.entry("errors.player-only", "&cThis command can only be used by players."),
            Map.entry("errors.unknown-subcommand", "&cUnknown subcommand &f{sub}&c. Type &f/music help&c."),
            Map.entry("errors.invalid-page", "&cInvalid page number &f{value}&c."),
            Map.entry("errors.internal", "&cAn internal error occurred. Check the server console."),
            Map.entry("play.started", "&aNow playing &f{song}&a."),
            Map.entry("play.already-playing", "&cYou are already listening to music. Use &f/music stop&c first."),
            Map.entry("play.not-found", "&cUnknown song &f{song}&c. Use &f/music list&c to see available songs."),
            Map.entry("play.parse-failed", "&cCould not load &f{song}&c: &f{reason}"),
            Map.entry("play.usage", "&cUsage: &f/music play <song>"),
            Map.entry("stop.stopped", "&aPlayback stopped."),
            Map.entry("stop.nothing-playing", "&cNothing is playing."),
            Map.entry("stop.usage", "&cUsage: &f/music stop"),
            Map.entry("pause.paused", "&aPlayback paused. Use &f/music resume&a to continue."),
            Map.entry("pause.already-paused", "&cPlayback is already paused."),
            Map.entry("pause.nothing-playing", "&cNothing is playing."),
            Map.entry("pause.usage", "&cUsage: &f/music pause"),
            Map.entry("resume.resumed", "&aPlayback resumed."),
            Map.entry("resume.already-playing", "&cPlayback is not paused. Use &f/music pause&c first."),
            Map.entry("resume.nothing-playing", "&cNothing is playing."),
            Map.entry("resume.usage", "&cUsage: &f/music resume"),
            Map.entry("list.header", "&6Available songs &7({count})&6:"),
            Map.entry("list.entry", "&7- &f{song}"),
            Map.entry("list.empty", "&cNo songs available. Drop .nbs files into the &fsongs&f folder."),
            Map.entry("list.page", "&7Page &f{page}&7/&f{pages}&7. Use &f/music list {next}&7 for more."),
            Map.entry("list.usage", "&cUsage: &f/music list [page]"),
            Map.entry("info.header", "&6Song &f{song}&6:"),
            Map.entry("info.title", "&7Title: &f{value}"),
            Map.entry("info.author", "&7Author: &f{value}"),
            Map.entry("info.unknown-author", "Unknown"),
            Map.entry("info.length", "&7Length: &f{value}"),
            Map.entry("info.length.minutes", "{m}m {s}s"),
            Map.entry("info.length.seconds", "{s}s"),
            Map.entry("info.tempo", "&7Tempo: &f{value}"),
            Map.entry("info.notes", "&7Notes: &f{value}"),
            Map.entry("info.loop", "&7Loop: &f{value}"),
            Map.entry("info.loop.off", "Off"),
            Map.entry("info.loop.infinite", "Infinite"),
            Map.entry("info.loop.count", "On (max {max} times)"),
            Map.entry("info.format", "&7Format: &f{value}"),
            Map.entry("info.cache", "&7Cache: &f{value}"),
            Map.entry("info.cache.cached", "cached"),
            Map.entry("info.cache.not-cached", "not cached"),
            Map.entry("info.not-found", "&cUnknown song &f{song}&c. Use &f/music list&c to see available songs."),
            Map.entry("info.parse-failed", "&cCould not load &f{song}&c: &f{reason}"),
            Map.entry("info.usage", "&cUsage: &f/music info <song>"),
            Map.entry("reload.complete", "&aReload complete."),
            Map.entry("reload.songs", "&7Songs: &f{before} &8→ &f{after} &7(&a+{added}&7 added, &c-{removed}&7 removed)"),
            Map.entry("reload.songs-unchanged", "&7Songs: &f{count} &7(unchanged)"),
            Map.entry("reload.cache", "&7Cache: &f{value}"),
            Map.entry("reload.cache-refreshed", "refreshed (re-parsed on demand)"),
            Map.entry("reload.playing", "&7Active playback: &f{value}"),
            Map.entry("reload.playing-unaffected", "{count} session(s) unaffected"),
            Map.entry("reload.playing-none", "none"),
            Map.entry("reload.usage", "&cUsage: &f/music reload [songs|all]"),
            Map.entry("reload.unknown-scope", "&cUnknown reload scope &f{value}&c. Usage: &f/music reload [songs|all]"),
            Map.entry("help.header", "&6&lTofeMusic &f&lv{version}&r&6:"),
            Map.entry("help.subheader", "&7Available commands:"),
            Map.entry("help.line", "&f{syntax}&7 - {description} &8({permission})"),
            Map.entry("help.footer", "&7Drop &f.nbs&7 files into the &fsongs&7 folder, then use &f/music list&7."),
            Map.entry("help.no-such-command", "&cUnknown command &f{command}&c. Type &f/music help&c."),
            Map.entry("help.detail.description", "&6{description}"),
            Map.entry("help.detail.syntax", "&7Example: &f{value}"),
            Map.entry("help.detail.permission", "&7Permission: &f{value}"),
            Map.entry("help.desc.play", "Play a song"),
            Map.entry("help.desc.stop", "Stop the current song"),
            Map.entry("help.desc.pause", "Pause the current song"),
            Map.entry("help.desc.resume", "Resume the current song"),
            Map.entry("help.desc.list", "List available songs"),
            Map.entry("help.desc.info", "Show details for a song"),
            Map.entry("help.desc.reload", "Reload the song library from disk"),
            Map.entry("help.desc.help", "Show command help"),
            Map.entry("help.desc.playlist", "Manage and play playlists"),
            Map.entry("playlist.created", "&aPlaylist &f{playlist}&a created."),
            Map.entry("playlist.deleted", "&aPlaylist &f{playlist}&a deleted."),
            Map.entry("playlist.renamed", "&aPlaylist renamed to &f{playlist}&a."),
            Map.entry("playlist.added", "&aAdded a song to &f{playlist}&a. Now &f{count}&a songs."),
            Map.entry("playlist.removed", "&aRemoved entry &f{position}&a from &f{playlist}&a."),
            Map.entry("playlist.cleared", "&aPlaylist &f{playlist}&a cleared."),
            Map.entry("playlist.updated", "&aPlaylist &f{playlist}&a updated."),
            Map.entry("playlist.started", "&aNow playing playlist &f{playlist}&a."),
            Map.entry("playlist.stopped", "&aPlaylist stopped."),
            Map.entry("playlist.paused", "&aPlaylist paused. Use &f/music playlist resume&a to continue."),
            Map.entry("playlist.resumed", "&aPlaylist resumed."),
            Map.entry("playlist.advanced", "&aNow playing &f{song}&a."),
            Map.entry("playlist.status.playing", "&aPlaying playlist &f{playlist}&a: &f{song}&7 ({index}/{total})"),
            Map.entry("playlist.status.paused", "&ePaused playlist &f{playlist}&e: &f{song}&7 ({index}/{total})"),
            Map.entry("playlist.status.stopped", "&7Playlist &f{playlist}&7 is stopped."),
            Map.entry("playlist.list.header", "&6Playlists &7({count})&6:"),
            Map.entry("playlist.list.entry", "&7- &f{name}&7 &8({count} songs, repeat: &f{repeat}&8, shuffle: &f{shuffle}&8)"),
            Map.entry("playlist.list.empty", "&cNo playlists yet. Use &f/music playlist create <name>&c."),
            Map.entry("playlist.show.header", "&6Playlist &f{playlist}&6:"),
            Map.entry("playlist.show.entry", "&7{position}. &f{song}"),
            Map.entry("playlist.show.footer", "&7Repeat: &f{repeat}&7, shuffle: &f{shuffle}&7."),
            Map.entry("playlist.show.empty", "&cThis playlist is empty. Use &f/music playlist add <playlist> <song>&c."),
            Map.entry("playlist.repeat.none", "off"),
            Map.entry("playlist.repeat.all", "all"),
            Map.entry("playlist.repeat.one", "one"),
            Map.entry("playlist.value.on", "on"),
            Map.entry("playlist.value.off", "off"),
            Map.entry("playlist.none-active", "&cNo playlist is playing."),
            Map.entry("playlist.errors.not-found", "&cUnknown playlist &f{playlist}&c."),
            Map.entry("playlist.errors.empty", "&cPlaylist &f{playlist}&c is empty."),
            Map.entry("playlist.errors.no-playable", "&cPlaylist &f{playlist}&c has no playable songs."),
            Map.entry("playlist.errors.invalid-position", "&cInvalid position &f{value}&c."),
            Map.entry("playlist.errors.missing-song", "&cUnknown song &f{song}&c."),
            Map.entry("playlist.errors.duplicate", "&cSong '&f{song}&c' is already in this playlist."),
            Map.entry("playlist.errors.exists", "&cA playlist with that name already exists."),
            Map.entry("playlist.errors.name-blank", "&cPlaylist name cannot be empty."),
            Map.entry("playlist.errors.name-too-long", "&cPlaylist name is too long (max 64 characters)."),
            Map.entry("playlist.errors.name-invalid", "&cThat playlist name is not allowed."),
            Map.entry("playlist.errors.usage", "&cUsage: &f/music playlist {action} ...&c. Type &f/music playlist help&c."),
            Map.entry("playlist.errors.shuffle-value", "&cInvalid shuffle value &f{value}&c. Use &fon&c or &foff&c."),
            Map.entry("playlist.errors.repeat-value", "&cInvalid repeat value &f{value}&c. Use &fnone&c, &fall&c or &fone&c."),
            Map.entry("playlist.errors.start-failed", "&cCould not start playlist playback."),
            Map.entry("playlist.help.header", "&6&lPlaylist commands&r&6:"),
            Map.entry("playlist.help.line", "&f/music playlist {action}&7 - {description}"),
            Map.entry("playlist.help.desc.status", "Show your active playlist"),
            Map.entry("playlist.help.desc.create", "Create a playlist"),
            Map.entry("playlist.help.desc.delete", "Delete a playlist"),
            Map.entry("playlist.help.desc.rename", "Rename a playlist"),
            Map.entry("playlist.help.desc.list", "List all playlists"),
            Map.entry("playlist.help.desc.show", "Show a playlist's songs"),
            Map.entry("playlist.help.desc.add", "Add a song to a playlist"),
            Map.entry("playlist.help.desc.remove", "Remove a song by position"),
            Map.entry("playlist.help.desc.clear", "Remove all songs from a playlist"),
            Map.entry("playlist.help.desc.play", "Start playing a playlist"),
            Map.entry("playlist.help.desc.stop", "Stop playlist playback"),
            Map.entry("playlist.help.desc.pause", "Pause playlist playback"),
            Map.entry("playlist.help.desc.resume", "Resume playlist playback"),
            Map.entry("playlist.help.desc.next", "Skip to the next song"),
            Map.entry("playlist.help.desc.previous", "Go back to the previous song"),
            Map.entry("playlist.help.desc.shuffle", "Toggle shuffle for a playlist"),
            Map.entry("playlist.help.desc.repeat", "Set repeat mode (none/all/one)"),
            Map.entry("playlist.help.desc.help", "Show playlist help")
    );

    private final Map<String, String> templates;

    private Messages(Map<String, String> templates) {
        this.templates = Collections.unmodifiableMap(new HashMap<>(templates));
    }

    /** Messages that only contain the code-side fallbacks (no messages.yml overlay). */
    public static Messages defaults() {
        return new Messages(FALLBACKS);
    }

    /**
     * Builds the message table from a {@code messages.yml} {@link FileConfiguration},
     * overlaying the embedded fallbacks so missing keys still resolve.
     */
    public static Messages load(FileConfiguration config) {
        Map<String, String> merged = new HashMap<>(FALLBACKS);
        flatten("", config, merged);
        return new Messages(merged);
    }

    private static void flatten(String prefix, ConfigurationSection section, Map<String, String> out) {
        for (String key : section.getKeys(false)) {
            String full = prefix.isEmpty() ? key : prefix + "." + key;
            if (section.isConfigurationSection(key)) {
                flatten(full, section.getConfigurationSection(key), out);
            } else if (section.isString(key)) {
                out.put(full, section.getString(key));
            }
        }
    }

    public String get(String key) {
        return templates.getOrDefault(key, key);
    }

    public String format(String key, Map<String, String> placeholders) {
        String message = get(key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String placeholder = "{" + entry.getKey() + "}";
            String value = entry.getValue() == null ? "" : entry.getValue();
            message = message.replace(placeholder, value);
        }
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    public String format(String key, String... pairs) {
        return format(key, toMap(pairs));
    }

    /** Formats with the global prefix prepended (for single-line feedback). */
    public String prefixed(String key, Map<String, String> placeholders) {
        String prefix = get("prefix");
        return ChatColor.translateAlternateColorCodes('&', prefix + format(key, placeholders));
    }

    public String prefixed(String key, String... pairs) {
        return prefixed(key, toMap(pairs));
    }

    private static Map<String, String> toMap(String... pairs) {
        Map<String, String> placeholders = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            placeholders.put(pairs[i], pairs[i + 1]);
        }
        return placeholders;
    }

    public Map<String, String> templates() {
        return templates;
    }
}
