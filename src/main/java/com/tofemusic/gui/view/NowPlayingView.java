package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;

import java.util.ArrayList;
import java.util.List;

/**
 * The player screen: what is playing right now, how far along it is, and the
 * read-only queue of the active playlist session. Playlist editing lives in
 * the command layer, never here.
 */
public final class NowPlayingView implements MenuView {

    private static final String ID = "now-playing";
    private static final String PARENT_ID = "main";

    /** Summary cards occupy the first content row; the queue fills the rest. */
    private static final int QUEUE_START = Slots.COLUMNS;
    private static final int QUEUE_CAPACITY = Slots.PAGE_SIZE - QUEUE_START;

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
        StatsData stats = request.stats() == null ? StatsData.empty() : request.stats();
        QueueData queue = request.queue() == null ? QueueData.empty() : request.queue();
        if (stats.hasError()) {
            return errorPage(messages, request, stats.error());
        }
        return contentPage(messages, request, stats, queue);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, StatsData stats, QueueData queue) {
        boolean active = stats.isPlaying() || stats.state() == PlaybackState.PAUSED;
        String song = blankTo(stats.currentSongId(), messages.format("gui.now-playing.idle.song"));
        String artist = blankTo(stats.currentArtist(), messages.format("gui.now-playing.idle.artist"));

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.now-playing.breadcrumb"))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));

        builder.slot(Slots.cardSlot(3), new MenuItem(Icon.of(heroIcon(stats, active)),
                messages.format("gui.now-playing.hero", "song", song),
                List.of(
                        messages.format("gui.now-playing.hero-artist", "artist", artist),
                        messages.format("gui.now-playing.hero-state", "state", stateLabel(messages, stats.state())))));

        builder.slot(Slots.cardSlot(4), new MenuItem(Icon.of(IconRegistry.PROGRESS),
                messages.format("gui.now-playing.progress"),
                List.of(
                        StatsView.progressBar(stats.progress()),
                        messages.format("gui.now-playing.progress-line",
                                "position", SongsView.formatDuration(stats.positionSeconds()),
                                "length", SongsView.formatDuration(stats.lengthSeconds())))));

        builder.slot(Slots.cardSlot(5), new MenuItem(Icon.of(IconRegistry.QUEUE),
                messages.format("gui.now-playing.queue"),
                List.of(
                        queue.hasQueue()
                                ? messages.format("gui.now-playing.queue-playlist",
                                        "playlist", queue.playlistName() == null ? "" : queue.playlistName())
                                : messages.format("gui.now-playing.queue-empty"),
                        messages.format("gui.now-playing.queue-count",
                                "count", String.valueOf(queue.songs().size())))));

        addQueue(builder, messages, queue);
        return builder.build();
    }

    private static void addQueue(MenuPage.Builder builder, Messages messages, QueueData queue) {
        if (!queue.hasQueue()) {
            return;
        }
        int current = queue.currentIndex();
        int start = 0;
        if (queue.songs().size() > QUEUE_CAPACITY) {
            start = Math.max(0, Math.min(Math.max(0, current) - QUEUE_CAPACITY / 2,
                    queue.songs().size() - QUEUE_CAPACITY));
        }
        int end = Math.min(queue.songs().size(), start + QUEUE_CAPACITY);
        for (int i = start; i < end; i++) {
            String song = queue.songs().get(i);
            boolean playing = queue.isCurrent(i);
            List<String> lore = new ArrayList<>();
            lore.add(messages.format(playing
                    ? "gui.now-playing.queue-current"
                    : "gui.now-playing.queue-upcoming"));
            Icon icon = playing ? Icon.glowing(SongsView.iconKeyFor(song)) : Icon.of(SongsView.iconKeyFor(song));
            builder.slot(Slots.cardSlot(QUEUE_START + (i - start)),
                    new MenuItem(icon, messages.format(playing
                            ? "gui.now-playing.queue-entry-current"
                            : "gui.now-playing.queue-entry",
                            "position", String.valueOf(i + 1), "song", song), lore));
        }
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.now-playing.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.now-playing.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String heroIcon(StatsData stats, boolean active) {
        if (!active || stats.currentSongId() == null || stats.currentSongId().isBlank()) {
            return IconRegistry.NOW_PLAYING;
        }
        return SongsView.iconKeyFor(stats.currentSongId());
    }

    private static String stateLabel(Messages messages, PlaybackState state) {
        return switch (state) {
            case PLAYING -> messages.format("gui.now-playing.state.playing");
            case PAUSED -> messages.format("gui.now-playing.state.paused");
            case FINISHED -> messages.format("gui.now-playing.state.finished");
            case STOPPED -> messages.format("gui.now-playing.state.stopped");
        };
    }
}
