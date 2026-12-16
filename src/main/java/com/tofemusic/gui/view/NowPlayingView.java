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
import com.tofemusic.model.PlaylistRepeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The player screen: what is playing right now, how far along it is, the
 * active queue (click an entry to jump there) and a compact playback summary.
 */
public final class NowPlayingView implements MenuView {

    private static final String ID = "now-playing";
    private static final String PARENT_ID = "main";

    /** Queue entries fit below the four summary cards. */
    private static final int QUEUE_CAPACITY = Slots.PAGE_SIZE - Slots.COLUMNS;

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
        PlaylistData playlist = request.playlist() == null ? PlaylistData.empty() : request.playlist();
        SettingsData settings = request.settings() == null ? SettingsData.empty() : request.settings();
        if (stats.hasError()) {
            return errorPage(messages, request, stats.error());
        }
        return contentPage(messages, request, stats, playlist, settings);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, StatsData stats,
                                 PlaylistData playlist, SettingsData settings) {
        boolean active = stats.isPlaying();
        String song = stats.currentSongId() == null || stats.currentSongId().isBlank()
                ? messages.format("gui.now-playing.idle.song")
                : stats.currentSongId();
        String artist = stats.currentArtist() == null || stats.currentArtist().isBlank()
                ? messages.format("gui.now-playing.idle.artist")
                : stats.currentArtist();

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.now-playing.breadcrumb"))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages));

        builder.slot(Slots.cardSlot(0), new MenuItem(Icon.of(heroIcon(stats, active)),
                messages.format("gui.now-playing.hero", "song", song),
                List.of(
                        messages.format("gui.now-playing.hero.artist", "artist", artist),
                        messages.format("gui.now-playing.hero.state", "state", stateLabel(messages, stats.state())),
                        messages.format("gui.now-playing.hero.favorite", "favorite",
                                messages.format(request.transport().currentSongFavorite()
                                        ? "gui.value.on" : "gui.value.off")))));

        builder.slot(Slots.cardSlot(1), new MenuItem(Icon.of(IconRegistry.PROGRESS),
                messages.format("gui.now-playing.progress"),
                List.of(
                        StatsView.progressBar(stats.progress()),
                        messages.format("gui.now-playing.progress.line",
                                "position", SongsView.formatDuration(stats.positionSeconds()),
                                "length", SongsView.formatDuration(stats.lengthSeconds())))));

        builder.slot(Slots.cardSlot(2), new MenuItem(Icon.of(IconRegistry.STATUS),
                messages.format("gui.now-playing.playback"),
                List.of(
                        messages.format("gui.now-playing.playback.repeat", "mode",
                                request.transport().playlistActive()
                                        ? repeatLabel(messages, request.transport().playlistRepeat())
                                        : messages.format("gui.now-playing.repeat.mode."
                                                + request.transport().sessionRepeat().name()
                                                        .toLowerCase(Locale.ROOT))),
                        messages.format("gui.now-playing.playback.shuffle", "value",
                                messages.format(request.transport().playlistShuffle()
                                        ? "gui.value.on" : "gui.value.off")),
                        messages.format("gui.now-playing.playback.volume", "value",
                                messages.format("gui.value.percent",
                                        "value", String.valueOf(settings.settings().volume()))),
                        messages.format("gui.now-playing.playback.speed", "value",
                                messages.format("gui.value.speed",
                                        "value", String.valueOf(settings.settings().playbackSpeed()))))));

        builder.slot(Slots.cardSlot(3), new MenuItem(Icon.of(IconRegistry.LYRICS),
                messages.format("gui.now-playing.lyrics"),
                List.of(messages.format("gui.now-playing.lyrics.lore"), messages.format("gui.soon"))));

        addQueue(builder, messages, playlist);
        return builder.build();
    }

    private static void addQueue(MenuPage.Builder builder, Messages messages, PlaylistData playlist) {
        List<String> queue = playlist.songIds();
        if (queue.isEmpty()) {
            builder.slot(Slots.cardSlot(Slots.COLUMNS),
                    new MenuItem(Icon.of(IconRegistry.QUEUE), messages.format("gui.now-playing.queue"),
                            List.of(messages.format("gui.now-playing.queue.empty"))));
            return;
        }
        int current = playlist.currentIndex();
        int start = 0;
        if (queue.size() > QUEUE_CAPACITY) {
            start = Math.max(0, Math.min(Math.max(0, current) - QUEUE_CAPACITY / 2,
                    queue.size() - QUEUE_CAPACITY));
        }
        int end = Math.min(queue.size(), start + QUEUE_CAPACITY);
        boolean canJump = playlist.name() != null && !playlist.name().isBlank();
        for (int i = start; i < end; i++) {
            String song = queue.get(i);
            boolean playing = i == current;
            List<String> lore = new ArrayList<>();
            lore.add(playing
                    ? messages.format("gui.now-playing.queue.current")
                    : messages.format("gui.now-playing.queue.upcoming"));
            if (canJump) {
                lore.add(messages.format("gui.now-playing.queue.jump"));
            }
            Icon icon = playing ? Icon.glowing(SongsView.iconKeyFor(song)) : Icon.of(SongsView.iconKeyFor(song));
            MenuAction action = canJump
                    ? new MenuAction.PlayPlaylistAt(playlist.name(), i + 1)
                    : null;
            builder.slot(Slots.cardSlot(Slots.COLUMNS + (i - start)),
                    new MenuItem(icon, (playing ? "&a▶ " : "&7") + (i + 1) + ". " + song, lore),
                    action);
        }
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.now-playing.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.now-playing.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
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

    private static String repeatLabel(Messages messages, PlaylistRepeat repeat) {
        String mode = repeat == null ? "none" : repeat.name().toLowerCase(Locale.ROOT);
        return messages.format("gui.now-playing.repeat.mode." + mode);
    }
}
