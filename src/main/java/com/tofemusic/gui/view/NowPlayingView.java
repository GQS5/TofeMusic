package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.PlaylistRepeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class NowPlayingView implements MenuView {

    private static final String ID = "now-playing";
    private static final String PARENT_ID = "main";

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
        String playlistName = playlist.name() == null || playlist.name().isBlank()
                ? messages.format("gui.now-playing.queue.none")
                : playlist.name();

        MenuItem hero = new MenuItem(Icon.of(heroIcon(stats, active)),
                messages.format("gui.now-playing.hero", "song", song),
                List.of(
                        messages.format("gui.now-playing.hero.artist", "artist", artist),
                        messages.format("gui.now-playing.hero.state", "state", stateLabel(messages, stats.state())),
                        messages.format("gui.now-playing.hero.playlist", "playlist", playlistName),
                        messages.format("gui.now-playing.hero.favorite", "favorite",
                                messages.format(request.transport().currentSongFavorite()
                                        ? "gui.value.on" : "gui.value.off"))));

        MenuItem progress = new MenuItem(Icon.of(IconRegistry.PROGRESS),
                messages.format("gui.now-playing.progress"),
                List.of(
                        StatsView.progressBar(stats.progress()),
                        messages.format("gui.now-playing.progress.line",
                                "position", SongsView.formatDuration(stats.positionSeconds()),
                                "length", SongsView.formatDuration(stats.lengthSeconds()))));

        MenuItem queue = new MenuItem(Icon.of(IconRegistry.QUEUE),
                messages.format("gui.now-playing.queue"),
                queueLore(messages, playlist));

        MenuItem playback = new MenuItem(Icon.of(IconRegistry.STATUS),
                messages.format("gui.now-playing.playback"),
                List.of(
                        messages.format("gui.now-playing.playback.repeat", "mode",
                                repeatLabel(messages, request.transport().playlistRepeat())),
                        messages.format("gui.now-playing.playback.shuffle", "value",
                                messages.format(request.transport().playlistShuffle() ? "gui.value.on" : "gui.value.off")),
                        messages.format("gui.now-playing.playback.volume", "value",
                                messages.format("gui.value.percent", "value", String.valueOf(settings.settings().volume()))),
                        messages.format("gui.now-playing.playback.speed", "value",
                                messages.format("gui.value.speed", "value", String.valueOf(settings.settings().playbackSpeed())))));

        MenuItem lyrics = new MenuItem(Icon.of(IconRegistry.LYRICS),
                messages.format("gui.now-playing.lyrics"),
                List.of(messages.format("gui.now-playing.lyrics.lore"), messages.format("gui.soon")));

        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.now-playing.breadcrumb"));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
        MenuItem playPause = new MenuItem(Icon.of(request.transport().isPlaying() ? IconRegistry.PAUSE : IconRegistry.PLAY),
                messages.format(request.transport().isPlaying() ? "gui.bar.pause" : "gui.bar.play"),
                List.of(messages.format(request.transport().isPlaying() ? "gui.bar.pause.lore" : "gui.bar.play.lore")));
        MenuItem favorite = new MenuItem(Icon.of(IconRegistry.FAVORITE),
                messages.format(request.transport().currentSongFavorite() ? "gui.bar.favorite.on" : "gui.bar.favorite"),
                List.of(messages.format("gui.bar.favorite.lore")));
        MenuItem shuffle = new MenuItem(Icon.of(IconRegistry.SHUFFLE), messages.format("gui.bar.shuffle"),
                List.of(messages.format("gui.bar.shuffle.lore")));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.now-playing.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(hero, progress, queue, playback, lyrics))
                .header(header)
                .back(back)
                .headerContext(0, playPause, new MenuAction.PlayPause())
                .headerContext(1, favorite, new MenuAction.FavoriteCurrent())
                .headerContext(2, shuffle, new MenuAction.Shuffle());

        return builder.build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.now-playing.error"),
                List.of(messages.format("gui.now-playing.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.now-playing.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.now-playing.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                        List.of(messages.format("gui.nav.back.lore"))))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    private static List<String> queueLore(Messages messages, PlaylistData playlist) {
        List<String> lore = new ArrayList<>();
        if (playlist.songIds().isEmpty()) {
            lore.add(messages.format("gui.now-playing.queue.empty"));
            return lore;
        }
        int current = playlist.currentIndex();
        if (current >= 0 && current < playlist.songIds().size()) {
            lore.add("&a▶ " + playlist.songIds().get(current));
        }
        int start = Math.max(0, current < 0 ? 0 : current + 1);
        int end = Math.min(playlist.songIds().size(), start + 3);
        for (int i = start; i < end; i++) {
            String song = playlist.songIds().get(i);
            lore.add("&7• " + song);
        }
        return lore;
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
