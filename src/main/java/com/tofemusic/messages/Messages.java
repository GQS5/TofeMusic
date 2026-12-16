package com.tofemusic.messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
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

    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.builder()
            .character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder()
            .character('\u00a7').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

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
            Map.entry("list.page-last", "&7Page &f{page}&7/&f{pages}&7."),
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
            Map.entry("reload.restart-required", "&7config.yml and messages.yml require a server restart."),
            Map.entry("help.header", "&6&lTofeMusic &f&lv{version}&r&6:"),
            Map.entry("help.subheader", "&7Available commands:"),
            Map.entry("help.line", "&f{syntax}&7 - {description} &8({permission})"),
            Map.entry("help.footer", "&7Drop &f.nbs&7 files into the &fsongs&7 folder, then use &f/music list&7."),
            Map.entry("help.no-such-command", "&cUnknown command &f{command}&c. Type &f/music help&c."),
            Map.entry("help.detail.description", "&6{description}"),
            Map.entry("help.detail.syntax", "&7Example: &f{value}"),
            Map.entry("help.detail.permission", "&7Permission: &f{value}"),
            Map.entry("help.no-permission", "none"),
            Map.entry("help.disco", "&7Disco regions: &f/musicdisco <pos1|pos2|create|delete|toggle|playlist|list>"),
            Map.entry("help.desc.play", "Play a song"),
            Map.entry("help.desc.stop", "Stop the current song"),
            Map.entry("help.desc.pause", "Pause the current song"),
            Map.entry("help.desc.resume", "Resume the current song"),
            Map.entry("help.desc.list", "List available songs"),
            Map.entry("help.desc.info", "Show details for a song"),
            Map.entry("help.desc.reload", "Reload the song library from disk"),
            Map.entry("help.desc.help", "Show command help"),
            Map.entry("help.desc.playlist", "Manage and play playlists"),
            Map.entry("help.desc.gui", "Open the music menu"),
            Map.entry("help.desc.toggle", "Toggle a per-player setting"),
            Map.entry("toggle.actionbar.toggled", "&aAction bar for &f{player} is now {status}&a."),
            Map.entry("toggle.usage", "&cUsage: &f/music toggle <target>"),
            Map.entry("toggle.unknown-target", "&cUnknown toggle target &f{value}&c. Use &f/music toggle actionbar&c."),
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
            Map.entry("playlist.errors.limit-reached", "&cYou already have the maximum of &f{max}&c playlists."),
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
            Map.entry("playlist.help.desc.help", "Show playlist help"),
            Map.entry("gui.title", "&bTofeMusic"),
            Map.entry("gui.disabled", "&cThe GUI is disabled in the server config."),
            Map.entry("gui.loading", "&fLoading\u2026"),
            Map.entry("gui.soon", "&7Coming soon."),
            Map.entry("gui.error.retry", "&fRetry"),
            Map.entry("gui.bar.close", "&c\u2715"),
            Map.entry("gui.bar.close.lore", "&7Close the menu."),
            Map.entry("gui.bar.repeat", "&fRepeat: {mode}"),
            Map.entry("gui.bar.repeat.lore", "&7Cycles Off \u2192 All \u2192 One."),
            Map.entry("gui.bar.repeat.mode.none", "Off"),
            Map.entry("gui.bar.repeat.mode.one", "One"),
            Map.entry("gui.bar.repeat.mode.all", "All"),
            Map.entry("gui.bar.prev", "&fPrevious"),
            Map.entry("gui.bar.prev.lore", "&7Go to the previous track."),
            Map.entry("gui.bar.play", "&a\u25B6"),
            Map.entry("gui.bar.play.lore", "&7Start playback."),
            Map.entry("gui.bar.pause", "&e\u23F8"),
            Map.entry("gui.bar.pause.lore", "&7Pause playback."),
            Map.entry("gui.bar.next", "&fNext"),
            Map.entry("gui.bar.next.lore", "&7Skip to the next track."),
            Map.entry("gui.bar.favorite", "&7\u2661"),
            Map.entry("gui.bar.favorite.on", "&d\u2665"),
            Map.entry("gui.bar.favorite.lore", "&7Toggle favorite for the current song."),
            Map.entry("gui.bar.shuffle", "&fShuffle"),
            Map.entry("gui.bar.shuffle.lore", "&7Random order."),
            Map.entry("gui.bar.shuffle.playlist", "&fPlaylist shuffle"),
            Map.entry("gui.bar.shuffle.random", "&fRandom song"),
            Map.entry("gui.bar.prev.disabled", "&8Previous"),
            Map.entry("gui.bar.next.disabled", "&8Next"),
            Map.entry("gui.bar.favorite.disabled", "&8Favorite"),
            Map.entry("gui.bar.disabled.lore", "&8Unavailable right now."),
            Map.entry("gui.bar.status.title", "&fStatus"),
            Map.entry("gui.bar.status", "{marker} &f{song}"),
            Map.entry("gui.bar.status.progress", "&7{position} / {length}"),
            Map.entry("gui.bar.status.idle", "&7Nothing playing"),
            Map.entry("gui.bar.status.playing-marker", "&a\u25B6"),
            Map.entry("gui.bar.status.paused-marker", "&e\u23F8"),
            Map.entry("gui.bar.now-playing", "&fNow Playing"),
            Map.entry("gui.bar.now-playing.lore", "&7Open the now playing screen."),
            Map.entry("gui.main.brand", "&b&l\u266A TofeMusic"),
            Map.entry("gui.main.brand.lore", "&7Open the music menu."),
            Map.entry("gui.main.breadcrumb", "&b&lMain Menu"),
            Map.entry("gui.main.hero", "&fWelcome back"),
            Map.entry("gui.main.hero.lore", "&7Pick a track, jump back in, or browse the library."),
            Map.entry("gui.main.hero.lore2", "&7Everything is one click away."),
            Map.entry("gui.main.search", "&fSearch"),
            Map.entry("gui.main.search.lore", "&7Find songs fast."),
            Map.entry("gui.main.now-playing", "&fNow Playing"),
            Map.entry("gui.main.now-playing.lore", "&7Jump straight to the player."),
            Map.entry("gui.main.shuffle", "&fShuffle"),
            Map.entry("gui.main.shuffle.lore", "&7Play something random."),
            Map.entry("gui.main.songs", "&fSongs"),
            Map.entry("gui.main.songs.lore", "&7Browse the song library."),
            Map.entry("gui.main.favorites", "&fFavorites"),
            Map.entry("gui.main.favorites.lore", "&7Your favorite songs."),
            Map.entry("gui.main.playlists", "&fPlaylists"),
            Map.entry("gui.main.playlists.lore", "&7Manage and play playlists."),
            Map.entry("gui.main.statistics", "&fStatistics"),
            Map.entry("gui.main.statistics.lore", "&7Your listening history."),
            Map.entry("gui.main.settings", "&fSettings"),
            Map.entry("gui.main.settings.lore", "&7Your playback preferences."),
            Map.entry("gui.main.coming-soon", "&7Available in a future release."),
            Map.entry("gui.main.hints", "&fHints"),
            Map.entry("gui.main.hints.lore", "&7Back · top-left. Playback · bottom row. Esc · close."),
            Map.entry("gui.nav.back", "&fBack"),
            Map.entry("gui.nav.back.lore", "&7Go back to the previous menu."),
            Map.entry("gui.nav.page", "&7Page &f{page}&7/&f{pages}"),
            Map.entry("gui.nav.next-page", "&fNext"),
            Map.entry("gui.nav.prev-page", "&fPrevious"),
            Map.entry("gui.settings.breadcrumb", "&b&lSettings"),
            Map.entry("gui.settings.loading.lore", "&7Refreshing your preferences."),
            Map.entry("gui.settings.error", "&cCould not load your settings"),
            Map.entry("gui.settings.error.lore", "&7{reason}"),
            Map.entry("gui.settings.section.audio", "&bAudio"),
            Map.entry("gui.settings.section.audio.lore", "&7Master loudness and balance."),
            Map.entry("gui.settings.section.playback", "&bPlayback"),
            Map.entry("gui.settings.section.playback.lore", "&7Speed, repeat, and shuffle."),
            Map.entry("gui.settings.section.appearance", "&bAppearance"),
            Map.entry("gui.settings.section.appearance.lore", "&7How the player looks while active."),
            Map.entry("gui.settings.section.accessibility", "&bAccessibility"),
            Map.entry("gui.settings.section.accessibility.lore", "&7Clear feedback and recovery aids."),
            Map.entry("gui.settings.section.notifications", "&bNotifications"),
            Map.entry("gui.settings.section.notifications.lore", "&7Action bar and status delivery."),
            Map.entry("gui.settings.section.advanced", "&bAdvanced"),
            Map.entry("gui.settings.section.advanced.lore", "&7Automation and workflow tuning."),
            Map.entry("gui.settings.section.developer", "&bDeveloper"),
            Map.entry("gui.settings.section.developer.lore", "&7Technical tuning for power users."),
            Map.entry("gui.settings.volume", "&fVolume"),
            Map.entry("gui.settings.volume.lore", "&7How loud the next song plays."),
            Map.entry("gui.settings.speed", "&fPlayback speed"),
            Map.entry("gui.settings.speed.lore", "&7How fast the song plays."),
            Map.entry("gui.settings.repeat", "&fRepeat"),
            Map.entry("gui.settings.repeat.lore", "&7Cycles Off → One → All."),
            Map.entry("gui.settings.repeat.mode.none", "Off"),
            Map.entry("gui.settings.repeat.mode.one", "One"),
            Map.entry("gui.settings.repeat.mode.all", "All"),
            Map.entry("gui.settings.shuffle", "&fShuffle"),
            Map.entry("gui.settings.shuffle.lore", "&7Plays songs in a random order."),
            Map.entry("gui.settings.overlay-enabled", "&fOverlay"),
            Map.entry("gui.settings.overlay-enabled.lore", "&7Show the now-playing overlay."),
            Map.entry("gui.settings.overlay-style", "&fOverlay style"),
            Map.entry("gui.settings.overlay-style.lore", "&7How the now-playing overlay is shown."),
            Map.entry("gui.settings.auto-resume", "&fAuto resume"),
            Map.entry("gui.settings.auto-resume.lore", "&7Resume your last song when you rejoin."),
            Map.entry("gui.settings.auto-play-next", "&fAuto play next"),
            Map.entry("gui.settings.auto-play-next.lore", "&7Play the next song automatically."),
            Map.entry("gui.settings.disco", "&fDisco music"),
            Map.entry("gui.settings.disco.lore", "&7Play region/disco music while inside a disco region."),
            Map.entry("gui.settings.page-size", "&fPage size"),
            Map.entry("gui.settings.page-size.lore", "&7Songs per page in the library."),
            Map.entry("gui.settings.hint", "&7Control center"),
            Map.entry("gui.settings.hint.lore", "&7Left-click: next value · Right-click: previous value"),
            Map.entry("gui.settings.row.hint", "&8Left-click: next · Right-click: previous"),
            Map.entry("gui.settings.category.breadcrumb", "&b&lSettings &7> &f{category}"),
            Map.entry("gui.settings.category.value", "&7{setting}: &f{value}"),
            Map.entry("gui.settings.category.open", "&7Click to open."),
            Map.entry("gui.settings.category.audio", "&bAudio"),
            Map.entry("gui.settings.category.audio.lore", "&7Loudness and balance."),
            Map.entry("gui.settings.category.playback", "&bPlayback"),
            Map.entry("gui.settings.category.playback.lore", "&7Speed, repeat and shuffle."),
            Map.entry("gui.settings.category.appearance", "&bAppearance"),
            Map.entry("gui.settings.category.appearance.lore", "&7Overlay, action bar and page size."),
            Map.entry("gui.settings.category.advanced", "&bAdvanced"),
            Map.entry("gui.settings.category.advanced.lore", "&7Automation, world music and recovery."),
            Map.entry("gui.songs.breadcrumb", "&b&lSongs"),
            Map.entry("gui.songs.empty", "&fNo songs found"),
            Map.entry("gui.songs.empty.lore", "&7Drop .nbs files into the &fsongs&7 folder."),
            Map.entry("gui.songs.error", "&cCould not load the song library"),
            Map.entry("gui.songs.error.lore", "&7{reason}"),
            Map.entry("gui.songs.repeat", "&fRepeat: {mode}"),
            Map.entry("gui.songs.repeat.lore", "&7Cycles: Off → One → All. Applies to the next song."),
            Map.entry("gui.songs.repeat.mode.none", "Off"),
            Map.entry("gui.songs.repeat.mode.one", "One"),
            Map.entry("gui.songs.repeat.mode.all", "All"),
            Map.entry("gui.songs.favorites.breadcrumb", "&b&lSongs &7> &dFavorites"),
            Map.entry("gui.songs.favorites.empty", "&fNo favorites yet"),
            Map.entry("gui.songs.favorites.empty.lore", "&7Right-click a song in the Songs menu to favorite it."),
            Map.entry("gui.songs.shuffle", "&fShuffle"),
            Map.entry("gui.songs.shuffle.lore", "&7Play a random song."),
            Map.entry("gui.songs.search", "&fSearch"),
            Map.entry("gui.songs.search.lore", "&7Search the song library."),
            Map.entry("gui.songs.search.breadcrumb", "&b&lSongs &7> &fSearch: {query}"),
            Map.entry("gui.songs.search.empty", "&fNo songs match '&7{query}&f'"),
            Map.entry("gui.songs.search.empty.lore", "&7Try a different search term."),
            Map.entry("gui.songs.clear-search", "&fClear search"),
            Map.entry("gui.songs.clear-search.lore", "&7Show the full song list."),
            Map.entry("gui.songs.favorites.shortcut.lore", "&7Open your favorites."),
            Map.entry("gui.songs.row.no-metadata", "&8No metadata loaded yet."),
            Map.entry("gui.search.title", "&bSearch songs"),
            Map.entry("gui.search.hint", "&7Type a song name, then open the results"),
            Map.entry("gui.search.breadcrumb", "&b&lSearch"),
            Map.entry("gui.search.hero", "&fSearch the library"),
            Map.entry("gui.search.hero.lore", "&7Find songs, playlists, and favorites fast."),
            Map.entry("gui.search.hero.lore2", "&7Curated categories keep it lightweight."),
            Map.entry("gui.search.loading", "&7Searching the library"),
            Map.entry("gui.search.loading.lore", "&7Loading the best matches right now."),
            Map.entry("gui.search.recent", "&fRecent searches"),
            Map.entry("gui.search.recent.lore", "&7No recent queries yet."),
            Map.entry("gui.search.artists", "&fArtists"),
            Map.entry("gui.search.artists.lore", "&7Browse by author."),
            Map.entry("gui.search.genres", "&fGenres"),
            Map.entry("gui.search.genres.lore", "&7Browse by style."),
            Map.entry("gui.search.favorites", "&fFavorites"),
            Map.entry("gui.search.favorites.lore", "&7Jump straight to saved tracks."),
            Map.entry("gui.search.recommended", "&fRecommended"),
            Map.entry("gui.search.recommended.lore", "&7Start with a featured track."),
            Map.entry("gui.search.prompt", "&fEnter search"),
            Map.entry("gui.search.prompt.lore", "&7Open the input prompt and browse matches."),
            Map.entry("gui.search.open", "&fSearch"),
            Map.entry("gui.search.context", "&7Search hub"),
            Map.entry("gui.search.results.breadcrumb", "&b&lSearch &7> &f{query}"),
            Map.entry("gui.search.results", "&fResults"),
            Map.entry("gui.search.results.lore", "&7Click a song to play it."),
            Map.entry("gui.search.results.count", "&7{count} matches"),
            Map.entry("gui.search.results.empty", "&fNo matches for '&7{query}&f'"),
            Map.entry("gui.search.results.empty.lore", "&7Try a different term or clear the search."),
            Map.entry("gui.search.results.clear", "&fClear search"),
            Map.entry("gui.search.results.clear.lore", "&7Return to the search hub."),
            Map.entry("gui.search.results.refine", "&fRefine search"),
            Map.entry("gui.search.results.refine.lore", "&7Open the input prompt again."),
            Map.entry("gui.search.results.library", "&fOpen library"),
            Map.entry("gui.search.results.library.lore", "&7Jump back to the full songs view."),
            Map.entry("gui.search.error", "&cCould not search the library"),
            Map.entry("gui.search.error.lore", "&7{reason}"),
            Map.entry("gui.songs.row.playing-marker", "&a\u25B6"),
            Map.entry("gui.songs.row.favorite-marker", "&d\u2665"),
            Map.entry("gui.songs.row.artist", "&7Artist: &f{value}"),
            Map.entry("gui.songs.row.meta", "&7{value} \u00b7 {notes} notes"),
            Map.entry("gui.songs.row.details", "&7Tempo {tempo} · Layers {layers} · Fmt {format}"),
            Map.entry("gui.songs.row.play-hint", "&7Left-click to play \u00b7 Right-click to favorite"),
            Map.entry("gui.songs.loading.lore", "&7Fetching the visible page from the library."),
            Map.entry("gui.songs.card.now-playing.idle", "&fNow Playing"),
            Map.entry("gui.songs.card.now-playing.active", "&fNow Playing: &7{song}"),
            Map.entry("gui.songs.card.now-playing.lore", "&7Open the dedicated player screen."),
            Map.entry("gui.songs.card.search.active", "&7Search mode active"),
            Map.entry("gui.songs.card.search.idle", "&7Tap search to find a track"),
            Map.entry("gui.songs.card.favorites", "&fFavorites &7({count})"),
            Map.entry("gui.songs.card.favorites.lore", "&7Open your favorite songs."),
            Map.entry("gui.songs.card.shuffle", "&fShuffle library"),
            Map.entry("gui.songs.card.shuffle.lore", "&7Play a random song from the library."),
            Map.entry("gui.now-playing.breadcrumb", "&b&lNow Playing"),
            Map.entry("gui.now-playing.idle.song", "Nothing playing"),
            Map.entry("gui.now-playing.idle.artist", "Open a song to begin playback."),
            Map.entry("gui.now-playing.hero", "&f{song}"),
            Map.entry("gui.now-playing.hero.artist", "&7Artist: &f{artist}"),
            Map.entry("gui.now-playing.hero.state", "&7State: &f{state}"),
            Map.entry("gui.now-playing.hero.playlist", "&7Playlist: &f{playlist}"),
            Map.entry("gui.now-playing.hero.favorite", "&7Favorite: &f{favorite}"),
            Map.entry("gui.now-playing.progress", "&fProgress"),
            Map.entry("gui.now-playing.progress.line", "&7{position} / {length}"),
            Map.entry("gui.now-playing.queue", "&fQueue preview"),
            Map.entry("gui.now-playing.queue.none", "No active playlist"),
            Map.entry("gui.now-playing.queue.empty", "&7The queue is empty."),
            Map.entry("gui.now-playing.queue.current", "&aPlaying now"),
            Map.entry("gui.now-playing.queue.upcoming", "&7Up next"),
            Map.entry("gui.now-playing.queue.jump", "&7Left-click to jump here."),
            Map.entry("gui.now-playing.playback", "&fPlayback"),
            Map.entry("gui.now-playing.playback.repeat", "&7Repeat: &f{mode}"),
            Map.entry("gui.now-playing.playback.shuffle", "&7Shuffle: &f{value}"),
            Map.entry("gui.now-playing.playback.volume", "&7Volume: &f{value}"),
            Map.entry("gui.now-playing.playback.speed", "&7Speed: &f{value}"),
            Map.entry("gui.now-playing.lyrics", "&fLyrics"),
            Map.entry("gui.now-playing.lyrics.lore", "&7Lyrics will appear here in a future update."),
            Map.entry("gui.now-playing.error", "&cCould not load the now playing view"),
            Map.entry("gui.now-playing.error.lore", "&7{reason}"),
            Map.entry("gui.now-playing.state.playing", "Playing"),
            Map.entry("gui.now-playing.state.paused", "Paused"),
            Map.entry("gui.now-playing.state.finished", "Finished"),
            Map.entry("gui.now-playing.state.stopped", "Stopped"),
            Map.entry("gui.now-playing.repeat.mode.none", "Off"),
            Map.entry("gui.now-playing.repeat.mode.one", "One"),
            Map.entry("gui.now-playing.repeat.mode.all", "All"),
            Map.entry("gui.now-playing.title", "♪ {song}"),
            Map.entry("gui.value.actionbar", "ActionBar"),
            Map.entry("gui.value.bossbar", "BossBar"),
            Map.entry("gui.value.off", "Off"),
            Map.entry("gui.value.on", "On"),
            Map.entry("gui.value.seconds", "{value}s"),
            Map.entry("gui.value.percent", "{value}%"),
            Map.entry("gui.value.speed", "{value}x"),
            Map.entry("gui.value.enabled", "Enabled"),
            Map.entry("gui.value.disabled", "Disabled"),
            Map.entry("gui.value.highlight", "&e{value}"),
            Map.entry("gui.playlists.breadcrumb", "&b&lPlaylists"),
            Map.entry("gui.playlists.empty", "&fNo playlists yet"),
            Map.entry("gui.playlists.empty.lore", "&7Click Create to make your first playlist."),
            Map.entry("gui.playlists.empty.lore2", "&7Saved queues and mixes live here."),
            Map.entry("gui.playlists.error", "&cCould not load playlists"),
            Map.entry("gui.playlists.error.lore", "&7{reason}"),
            Map.entry("gui.playlists.loading.lore", "&7Fetching your saved queues."),
            Map.entry("gui.playlists.create", "&fCreate"),
            Map.entry("gui.playlists.create.lore", "&7Make a new playlist."),
            Map.entry("gui.playlists.summary", "&fLibrary overview"),
            Map.entry("gui.playlists.summary.lore", "&7{playlists} playlists · {songs} songs total"),
            Map.entry("gui.playlists.summary.lore2", "&7Pick one to open, or create a new mix."),
            Map.entry("gui.playlists.summary.active", "&7Active: &f{playlist}"),
            Map.entry("gui.playlists.summary.active.none", "&7Active: none"),
            Map.entry("gui.playlists.row.meta", "&7{count} songs · Repeat: {repeat} · Shuffle: {shuffle}"),
            Map.entry("gui.playlists.row.play-hint", "&7Left-click to open · Right-click to play"),
            Map.entry("gui.playlists.repeat.mode.none", "Off"),
            Map.entry("gui.playlists.repeat.mode.one", "One"),
            Map.entry("gui.playlists.repeat.mode.all", "All"),
            Map.entry("gui.playlists.create.breadcrumb", "&b&lCreate Playlist"),
            Map.entry("gui.playlists.create.title", "&bCreate playlist"),
            Map.entry("gui.playlists.create.hint", "&7Type a playlist name, then click the result"),
            Map.entry("gui.playlists.create.intro", "&fName your playlist"),
            Map.entry("gui.playlists.create.intro.lore", "&7Pick a name, then add songs from the library."),
            Map.entry("gui.playlists.create.enter-name", "&fEnter name"),
            Map.entry("gui.playlists.create.enter-name.lore", "&7Opens the name prompt."),
            Map.entry("gui.playlist.breadcrumb", "&b&lPlaylist &7> &f{playlist}"),
            Map.entry("gui.playlist.empty", "&fEmpty playlist"),
            Map.entry("gui.playlist.empty.lore", "&7Click Edit to add songs from the library."),
            Map.entry("gui.playlist.loading.lore", "&7Loading the playlist contents."),
            Map.entry("gui.playlist.error", "&cCould not load the playlist"),
            Map.entry("gui.playlist.error.lore", "&7{reason}"),
            Map.entry("gui.playlist.status.playing", "&aPlaying &f{song}&7 ({index}/{total})"),
            Map.entry("gui.playlist.status.paused", "&ePaused &f{song}&7 ({index}/{total})"),
            Map.entry("gui.playlist.status.stopped", "&7{count} songs · not playing"),
            Map.entry("gui.playlist.status.title", "&fStatus"),
            Map.entry("gui.playlist.play", "&fPlay"),
            Map.entry("gui.playlist.play.lore", "&7Start playing this playlist."),
            Map.entry("gui.playlist.stop", "&cStop"),
            Map.entry("gui.playlist.stop.lore", "&7Stop playlist playback."),
            Map.entry("gui.playlist.edit", "&fEdit"),
            Map.entry("gui.playlist.edit.lore", "&7Add or remove songs."),
            Map.entry("gui.playlist.rename", "&fRename"),
            Map.entry("gui.playlist.rename.lore", "&7Change the playlist name."),
            Map.entry("gui.playlist.rename.title", "&bRename playlist"),
            Map.entry("gui.playlist.rename.hint", "&7Type a new name, then click the result"),
            Map.entry("gui.playlist.delete", "&cDelete"),
            Map.entry("gui.playlist.delete.lore", "&7Permanently delete this playlist."),
            Map.entry("gui.playlist.row.playing-marker", "&a\u25B6"),
            Map.entry("gui.playlist.row.position", "&7{value}."),
            Map.entry("gui.playlist.row.meta", "&7{value} · {notes} notes"),
            Map.entry("gui.playlist.row.play-hint", "&7Left-click to play from here."),
            Map.entry("gui.playlist.title.meta", "&7Repeat: &f{repeat}&7 · Shuffle: &f{shuffle}"),
            Map.entry("gui.editor.breadcrumb", "&b&lEdit &7> &f{playlist}"),
            Map.entry("gui.editor.breadcrumb.create", "&b&lCreate &7> &f{playlist}"),
            Map.entry("gui.editor.empty", "&fNo songs in the library"),
            Map.entry("gui.editor.empty.lore", "&7Drop .nbs files into the &fsongs&7 folder."),
            Map.entry("gui.editor.selected", "&f{count} selected"),
            Map.entry("gui.editor.selected.lore", "&7Order of selection is the playlist order."),
            Map.entry("gui.editor.selected.lore.count", "&7{count} song(s) selected in order."),
            Map.entry("gui.editor.loading.lore", "&7Loading the song library."),
            Map.entry("gui.editor.clear-all.lore", "&7Deselect every song without saving."),
            Map.entry("gui.editor.current", "&f{name}&7 · {count} songs"),
            Map.entry("gui.editor.clear-playlist", "&cClear playlist"),
            Map.entry("gui.editor.clear-playlist.lore", "&7Remove every song from this playlist."),
            Map.entry("gui.editor.select-all", "&fSelect all"),
            Map.entry("gui.editor.select-all.lore", "&7Add every song from the library."),
            Map.entry("gui.editor.clear-all", "&fClear all"),
            Map.entry("gui.editor.confirm", "&aConfirm"),
            Map.entry("gui.editor.confirm.lore", "&7Save this playlist."),
            Map.entry("gui.editor.row.selected-marker", "&a\u2713"),
            Map.entry("gui.editor.row.selected", "&aSelected · #{position}"),
            Map.entry("gui.editor.row.select-hint", "&7Left-click to toggle"),
            Map.entry("gui.confirm.breadcrumb", "&b&lConfirm"),
            Map.entry("gui.confirm.cancel", "&fCancel"),
            Map.entry("gui.confirm.cancel.lore", "&7Go back without changing anything."),
            Map.entry("gui.confirm.confirm", "&aConfirm"),
            Map.entry("gui.confirm.confirm.lore", "&7This cannot be undone."),
            Map.entry("gui.confirm.delete.title", "&cDelete playlist '&f{playlist}&c'?"),
            Map.entry("gui.confirm.delete.lore", "&7This permanently deletes the playlist and all its songs."),
            Map.entry("gui.confirm.clear.title", "&cClear playlist '&f{playlist}&c'?"),
            Map.entry("gui.confirm.clear.lore", "&7Removes every song. The playlist itself stays."),
            Map.entry("gui.confirm.save.create.title", "&eCreate '&f{playlist}&e' with {count} songs?"),
            Map.entry("gui.confirm.save.overwrite.title", "&eOverwrite '&f{playlist}&e' with {count} songs?"),
            Map.entry("gui.confirm.save.lore", "&7The playlist is saved with these songs."),
            Map.entry("gui.stats.breadcrumb", "&b&lStatistics"),
            Map.entry("gui.stats.loading.lore", "&7Refreshing your listening stats."),
            Map.entry("gui.stats.error", "&cCould not load your statistics"),
            Map.entry("gui.stats.error.lore", "&7{reason}"),
            Map.entry("gui.stats.listening", "&fListening time"),
            Map.entry("gui.stats.played", "&fSongs played"),
            Map.entry("gui.stats.most-played-song", "&fMost played song"),
            Map.entry("gui.stats.most-played-artist", "&fMost played artist"),
            Map.entry("gui.stats.recent", "&fRecent plays"),
            Map.entry("gui.stats.recent.lore", "&7Newest first."),
            Map.entry("gui.stats.current-state", "&fCurrent state"),
            Map.entry("gui.stats.state.artist", "&7Artist: &f{artist}"),
            Map.entry("gui.stats.playlist-count", "&fPlaylists"),
            Map.entry("gui.stats.progress", "&fNow playing"),
            Map.entry("gui.stats.countdown", "&fTime remaining"),
            Map.entry("gui.stats.value.plays", "&7{count} plays"),
            Map.entry("gui.stats.value.single-play", "&7{count} play"),
            Map.entry("gui.stats.value.never", "&7Never played"),
            Map.entry("gui.stats.value.unknown-artist", "&7Unknown artist"),
            Map.entry("gui.stats.value.none", "&7\u2014"),
            Map.entry("gui.stats.state.playing", "&aPlaying &f{song}"),
            Map.entry("gui.stats.state.paused", "&ePaused &f{song}"),
            Map.entry("gui.stats.state.stopped", "&7Not playing"),
            Map.entry("gui.stats.state.finished", "&7Finished"),
            Map.entry("gui.stats.time.long", "{h}h {m}m"),
            Map.entry("gui.stats.time.short", "{m}m {s}s"),

            Map.entry("musicdev.usage", "&cUsage: &f/musicdev {sub}"),
            Map.entry("musicdev.play.started", "&aNow playing &f{song}&a by &f{author}&a (&f{notes}&a notes, &f{ticks}&a ticks)."),
            Map.entry("musicdev.play.failed", "&cCould not start playback: &f{reason}"),
            Map.entry("musicdev.autotest.start", "&7Autotest: playing &f{song}&7 for &f{player}&7."),
            Map.entry("musicdev.autotest.playing", "&7Autotest: &f{song}&7 (&f{notes}&7 notes, &f{ticks}&7 ticks)."),
            Map.entry("musicdev.autotest.unknown", "&cAutotest: unknown song &f{song}&c."),
            Map.entry("musicdev.autotest.parse-failed", "&cAutotest: could not parse &f{song}&c: &f{reason}"),
            Map.entry("musicdev.autotest.failed", "&cAutotest failed: &f{reason}"),
            Map.entry("musicdev.song.unknown", "&cUnknown song &f{song}&c. Available: &f{songs}"),
            Map.entry("musicdev.song.load-failed", "&cCould not load &f{song}&c: &f{reason}"),
            Map.entry("musicdev.info.header", "&6Song &f{song}&6:"),
            Map.entry("musicdev.info.title", "&7  Title: &f{title}&7 | Author: &f{author}&7 | Original: &f{original}"),
            Map.entry("musicdev.info.tempo", "&7  Tempo: &f{tempo}&7 tps | Format &fv{format}"),
            Map.entry("musicdev.info.length", "&7  Length: &f{ticks}&7 ticks (&f~{seconds}s&7)"),
            Map.entry("musicdev.info.layers", "&7  Layers: &f{layers}&7 | Notes: &f{notes}&7 | Loop: &f{loop}"),
            Map.entry("musicdev.info.instruments", "&7  Instruments: &f{instruments}"),
            Map.entry("musicdev.info.cache", "&7Cache: &f{size}&7/&f{max}&7 | Hits: &f{hits}&7 | Misses: &f{misses}&7 | Evictions: &f{evictions}"),
            Map.entry("musicdev.info.session", "&7Active session: &f{state}&7 progress &f{progress}%"),
            Map.entry("musicdev.reload.done", "&aSong library reloaded. &f{count}&a song(s) available."),
            Map.entry("musicdev.reload.failed", "&cReload failed: &f{reason}"),

            Map.entry("disco.player-only", "&cOnly players can use this command."),
            Map.entry("disco.pos1", "&aDisco corner 1 set to &f{pos}&a."),
            Map.entry("disco.pos2", "&aDisco corner 2 set to &f{pos}&a."),
            Map.entry("disco.need-positions", "&cSet both corners first with &f/musicdisco pos1&c and &f/musicdisco pos2&c."),
            Map.entry("disco.world-mismatch", "&cBoth corners must be in the same world."),
            Map.entry("disco.invalid-name", "&cInvalid region name. Use letters, numbers, '-' or '_' (max 32)."),
            Map.entry("disco.unknown-playlist", "&cUnknown server playlist &f{playlist}&c."),
            Map.entry("disco.created", "&aDisco region &f{region}&a created with playlist &f{playlist}&a."),
            Map.entry("disco.deleted", "&aDisco region &f{region}&a deleted."),
            Map.entry("disco.toggled", "&aDisco region &f{region}&a is now &f{state}&a."),
            Map.entry("disco.playlist-set", "&aDisco region &f{region}&a now plays &f{playlist}&a."),
            Map.entry("disco.unknown-region", "&cUnknown disco region &f{region}&c."),
            Map.entry("disco.usage", "&cUsage: &f/musicdisco <pos1|pos2|create|delete|toggle|playlist|list>"),
            Map.entry("disco.list.header", "&6Disco regions &7({count})&6:"),
            Map.entry("disco.list.entry", "&7- &f{region}&7: &f{playlist}&7 [{world}] {state}"),
            Map.entry("disco.list.empty", "&7No disco regions defined.")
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
        return colorize(raw(key, placeholders));
    }

    public String format(String key, String... pairs) {
        return format(key, toMap(pairs));
    }

    /**
     * Substitutes {@code {placeholder}} pairs without translating color codes.
     * Used by the now-playing overlay, which colorizes the result itself.
     */
    public String plainFormat(String key, Map<String, String> placeholders) {
        return raw(key, placeholders);
    }

    public String plainFormat(String key, String... pairs) {
        return plainFormat(key, toMap(pairs));
    }

    /** Formats with the global prefix prepended (for single-line feedback). */
    public String prefixed(String key, Map<String, String> placeholders) {
        return colorize(get("prefix") + raw(key, placeholders));
    }

    public String prefixed(String key, String... pairs) {
        return prefixed(key, toMap(pairs));
    }

    private String raw(String key, Map<String, String> placeholders) {
        String message = get(key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String placeholder = "{" + entry.getKey() + "}";
            String value = entry.getValue() == null ? "" : entry.getValue();
            message = message.replace(placeholder, value);
        }
        return message;
    }

    /**
     * Translates legacy color codes with Adventure and returns the section-sign
     * form Bukkit's string APIs still expect.
     */
    public static String colorize(String text) {
        return SECTION.serialize(toComponent(text));
    }

    /**
     * Parses a legacy string into an Adventure component. Accepts both
     * {@code &}-coded templates and already-translated section-sign text.
     */
    public static Component toComponent(String text) {
        if (text == null) {
            return Component.empty();
        }
        return (text.indexOf('\u00a7') >= 0 ? SECTION : AMPERSAND).deserialize(text);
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
