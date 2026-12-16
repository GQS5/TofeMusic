package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.stats.PlayerStats;

import java.util.ArrayList;
import java.util.List;

/**
 * The Statistics menu: read-only cards in a centred block. Static values come
 * from the immutable {@link PlayerStats} snapshot; the now-playing card is
 * refreshed live by the shared {@code GuiTicker} while the menu is open.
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
        List<MenuItem> cards = List.of(
                listeningItem(messages, stats.totalListeningMillis()),
                playedItem(messages, stats.songsPlayed()),
                mostPlayedSongItem(messages, stats),
                mostPlayedArtistItem(messages, stats),
                recentItem(messages, stats),
                nowPlayingItem(messages, data));

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.stats.breadcrumb"))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));
        List<Integer> slots = MenuFrame.centeredGrid(cards.size(), 3);
        for (int i = 0; i < cards.size(); i++) {
            builder.slot(Slots.cardSlot(slots.get(i)), cards.get(i));
        }
        return builder.build();
    }

    private static MenuItem listeningItem(Messages messages, long millis) {
        return new MenuItem(Icon.of(IconRegistry.CLOCK), messages.format("gui.stats.listening"),
                List.of(messages.format("gui.stats.listening-value", "value", formatTime(millis, messages))));
    }

    private static MenuItem playedItem(Messages messages, int count) {
        return new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.stats.played"),
                List.of(messages.format("gui.stats.played-value", "count", String.valueOf(count))));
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
                List.of(messages.format("gui.stats.song-value", "song", stats.mostPlayedSong()), plays));
    }

    private static MenuItem mostPlayedArtistItem(Messages messages, PlayerStats stats) {
        if (stats.mostPlayedArtist() == null) {
            return new MenuItem(Icon.of(IconRegistry.ARTIST), messages.format("gui.stats.most-played-artist"),
                    List.of(messages.format("gui.stats.value.unknown-artist")));
        }
        return new MenuItem(Icon.of(IconRegistry.ARTIST), messages.format("gui.stats.most-played-artist"),
                List.of(messages.format("gui.stats.artist-value", "artist", stats.mostPlayedArtist())));
    }

    private static MenuItem recentItem(Messages messages, PlayerStats stats) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.stats.recent-lore"));
        if (stats.recentlyPlayed().isEmpty()) {
            lore.add(messages.format("gui.stats.value.none"));
        } else {
            for (int i = 0; i < Math.min(3, stats.recentlyPlayed().size()); i++) {
                lore.add(messages.format("gui.stats.recent-entry", "song", stats.recentlyPlayed().get(i)));
            }
        }
        return new MenuItem(Icon.of(IconRegistry.RECENT), messages.format("gui.stats.recent"), lore);
    }

    private static MenuItem nowPlayingItem(Messages messages, StatsData data) {
        List<String> lore = new ArrayList<>();
        lore.add(switch (data.state()) {
            case PLAYING -> messages.format("gui.stats.state.playing", "song",
                    data.currentSongId() == null ? "" : data.currentSongId());
            case PAUSED -> messages.format("gui.stats.state.paused", "song",
                    data.currentSongId() == null ? "" : data.currentSongId());
            case FINISHED -> messages.format("gui.stats.state.finished");
            case STOPPED -> messages.format("gui.stats.state.stopped");
        });
        if (data.currentArtist() != null && !data.currentArtist().isBlank()) {
            lore.add(messages.format("gui.stats.state.artist", "artist", data.currentArtist()));
        }
        if (data.isPlaying()) {
            lore.add(progressBar(data.progress()));
            lore.add(messages.format("gui.stats.progress-line",
                    "position", formatClock(data.positionSeconds()),
                    "length", formatClock(data.lengthSeconds())));
            lore.add(messages.format("gui.stats.remaining",
                    "value", formatClock(data.remainingSeconds())));
        }
        return new MenuItem(Icon.of(IconRegistry.PROGRESS), messages.format("gui.stats.now-playing"), lore);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                messages.format("gui.stats.breadcrumb"),
                MenuFrame.loadingCard(messages, "gui.stats.loading-lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.stats.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.stats.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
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

    /**
     * A fixed-width progress bar as MiniMessage: filled segments in warm gold,
     * empty segments in gray. Callers put it on its own lore line so it never
     * mixes with legacy-formatted text.
     */
    public static String progressBar(double progress) {
        double clamped = Math.max(0.0, Math.min(1.0, progress));
        int filled = (int) Math.round(clamped * BAR_SEGMENTS);
        StringBuilder bar = new StringBuilder(BAR_SEGMENTS * 2);
        bar.append("<#FFB300>");
        for (int i = 0; i < BAR_SEGMENTS; i++) {
            if (i == filled) {
                bar.append("<gray>");
            }
            bar.append(i < filled ? BAR_FILLED : BAR_EMPTY);
        }
        return bar.toString();
    }

    /** Formats seconds as "m:ss". */
    public static String formatClock(double seconds) {
        return SongsView.formatDuration(seconds);
    }
}
