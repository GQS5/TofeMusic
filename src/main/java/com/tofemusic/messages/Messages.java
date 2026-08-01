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
            Map.entry("help.desc.help", "Show command help")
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
