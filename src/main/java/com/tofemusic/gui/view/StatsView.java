package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.messages.Messages;
import com.tofemusic.stats.PlayerStats;

import java.util.ArrayList;
import java.util.List;

/**
 * The Statistics menu: one statistic per item, read-only. Rows 1-6 are static
 * values from the immutable {@link PlayerStats} snapshot plus the playlist
 * count; rows 7-8 (now-playing progress bar and countdown timer) are live and
 * refreshed by the single global {@code GuiTicker} while the menu is open. No
 * playback controls live here — the menu is deliberately display-only.
 */
public final class StatsView implements MenuView {

    private static final String ID = "stats";
    private static final String PARENT_ID = "main";

    private static final int BAR_SEGMENTS = 10;
    private static final char BAR_FILLED = '\u2588';
    private static final char BAR_EMPTY = '\u2591';

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String parentId() {
        return PARENT_ID;
    }

    @Override
    public MenuPage render(Messages messages, ViewRequest request) {
        StatsData data = request.stats() == null ? StatsData.empty() : request.stats();
        if (data.hasError()) {
            return errorPage(messages, request, data.error());
        }
        if (data.isLoading()) {
            return loadingPage(messages, request);
        }
        return contentPage(messages, request, data);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, StatsData data) {
        PlayerStats stats = data.stats();
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.stats.breadcrumb"));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.stats.breadcrumb"))
                .accent(request.accentArgb())
                .content(List.of(
                        listeningItem(messages, stats.totalListeningMillis()),
                        playedItem(messages, stats.songsPlayed()),
                        mostPlayedSongItem(messages, stats),
                        mostPlayedArtistItem(messages, stats),
                        recentItem(messages, stats),
                        currentStateItem(messages, data),
                        playlistCountItem(messages, data.playlistCount()),
                        progressItem(messages, data),
                        countdownItem(messages, data)))
                .bar(TransportBar.build(messages, request.transport()))
                .header(header)
                .back(back);
        return builder.build();
    }

    private static MenuItem listeningItem(Messages messages, long millis) {
        return new MenuItem(Icon.of(IconRegistry.CLOCK), messages.format("gui.stats.listening"),
                List.of(formatTime(millis, messages)));
    }

    private static MenuItem playedItem(Messages messages, int count) {
        return new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.stats.played"),
                List.of(String.valueOf(count)));
    }

    private static MenuItem mostPlayedSongItem(Messages messages, PlayerStats stats) {
        if (stats.mostPlayedSong() == null) {
            return new MenuItem(Icon.of(IconRegistry.SONGS), messages.format("gui.stats.most-played-song"),
                    List.of(messages.format("gui.stats.value.never")));
        }
        String plays = stats.mostPlayedSongCount() == 1
                ? messages.format("gui.stats.value.single-play", "count", "1")
                : messages.format("gui.stats.value.plays", "count", String.valueOf(stats.mostPlayedSongCount()));
        return new MenuItem(Icon.of(IconRegistry.SONGS), messages.format("gui.stats.most-played-song"),
                List.of("&f" + stats.mostPlayedSong(), plays));
    }

    private static MenuItem mostPlayedArtistItem(Messages messages, PlayerStats stats) {
        if (stats.mostPlayedArtist() == null) {
            return new MenuItem(Icon.of(IconRegistry.ARTIST), messages.format("gui.stats.most-played-artist"),
                    List.of(messages.format("gui.stats.value.unknown-artist")));
        }
        return new MenuItem(Icon.of(IconRegistry.ARTIST), messages.format("gui.stats.most-played-artist"),
                List.of("&f" + stats.mostPlayedArtist()));
    }

    private static MenuItem recentItem(Messages messages, PlayerStats stats) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.stats.recent.lore"));
        if (stats.recentlyPlayed().isEmpty()) {
            lore.add(messages.format("gui.stats.value.none"));
        } else {
            for (int i = 0; i < Math.min(3, stats.recentlyPlayed().size()); i++) {
                lore.add("&7• " + stats.recentlyPlayed().get(i));
            }
        }
        return new MenuItem(Icon.of(IconRegistry.RECENT), messages.format("gui.stats.recent"), lore);
    }

    private static MenuItem currentStateItem(Messages messages, StatsData data) {
        List<String> lore = new ArrayList<>();
        String line = switch (data.state()) {
            case PLAYING -> messages.format("gui.stats.state.playing", "song",
                    data.currentSongId() == null ? "" : data.currentSongId());
            case PAUSED -> messages.format("gui.stats.state.paused", "song",
                    data.currentSongId() == null ? "" : data.currentSongId());
            case FINISHED -> messages.format("gui.stats.state.finished");
            case STOPPED -> messages.format("gui.stats.state.stopped");
        };
        lore.add(line);
        if (data.currentArtist() != null && !data.currentArtist().isBlank()) {
            lore.add(messages.format("gui.stats.state.artist", "artist", data.currentArtist()));
        }
        return new MenuItem(Icon.of(IconRegistry.STATUS), messages.format("gui.stats.current-state"), lore);
    }

    private static MenuItem playlistCountItem(Messages messages, int count) {
        return new MenuItem(Icon.of(IconRegistry.PLAYLISTS), messages.format("gui.stats.playlist-count"),
                List.of(String.valueOf(count)));
    }

    private static MenuItem progressItem(Messages messages, StatsData data) {
        String bar = progressBar(data.progress());
        if (!data.isPlaying()) {
            return new MenuItem(Icon.of(IconRegistry.PROGRESS), messages.format("gui.stats.progress"),
                    List.of(bar, messages.format("gui.stats.value.none")));
        }
        String position = formatClock(data.positionSeconds());
        String duration = formatClock(data.lengthSeconds());
        return new MenuItem(Icon.of(IconRegistry.PROGRESS), messages.format("gui.stats.progress"),
                List.of(bar, "&7" + position + " / " + duration));
    }

    private static MenuItem countdownItem(Messages messages, StatsData data) {
        String remaining = data.isPlaying()
                ? formatClock(data.remainingSeconds())
                : messages.format("gui.stats.value.none");
        return new MenuItem(Icon.of(IconRegistry.TIMER), messages.format("gui.stats.countdown"),
                List.of("&7" + remaining));
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        MenuItem loading = new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"),
                List.of(messages.format("gui.stats.loading.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.stats.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(messages.format("gui.stats.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .back(backItem(messages))
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.stats.error"),
                List.of(messages.format("gui.stats.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.stats.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.stats.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(backItem(messages))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    /** Formats a listening-time total as "Xh Ym" (>= 1h) or "Ym Zs". */
    public static String formatTime(long millis, Messages messages) {
        long totalSeconds = Math.max(0, millis) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return messages.format("gui.stats.time.long", "h", String.valueOf(hours), "m", String.valueOf(minutes));
        }
        return messages.format("gui.stats.time.short", "m", String.valueOf(minutes), "s", String.valueOf(seconds));
    }

    /** Renders a fixed-width progress bar of {@link #BAR_SEGMENTS} segments. */
    public static String progressBar(double progress) {
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        int filled = (int) Math.round(clamped * BAR_SEGMENTS);
        StringBuilder bar = new StringBuilder(BAR_SEGMENTS);
        for (int i = 0; i < BAR_SEGMENTS; i++) {
            bar.append(i < filled ? BAR_FILLED : BAR_EMPTY);
        }
        return "&a" + bar + "&7";
    }

    /** Formats seconds as "m:ss". */
    public static String formatClock(double seconds) {
        return SongsView.formatDuration(seconds);
    }

    private static MenuItem backItem(Messages messages) {
        return new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
    }
}
