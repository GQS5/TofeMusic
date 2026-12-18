package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

import java.util.ArrayList;
import java.util.List;

/**
 * The player screen: what is playing right now, how far along it is, the
 * repeat mode and the Individual queue behind it.
 *
 * <pre>
 * row 0  [back] [pause/resume] [stop] [ ] [title] [page] [clear queue] [&lt;] [&gt;]
 * row 1  [ ] [ ] [ ] [song] [progress] [queue/source] [ ] [ ] [ ]
 * row 2-4  queued songs, click one to remove it
 * row 5  the permanent player bar
 * </pre>
 *
 * Controls only appear when the player owns the playback (Individual mode).
 * Region and default music are shown read-only: the server owns them.
 * Playlist editing stays in the command layer, never here.
 */
public final class NowPlayingView implements MenuView {

    private static final String ID = "now-playing";
    private static final String PARENT_ID = "main";

    static final int HERO_CARD = 3;
    static final int PROGRESS_CARD = 4;
    static final int QUEUE_CARD = 5;
    /** Summary cards occupy the first content row; the queue fills the rest. */
    static final int QUEUE_START = Slots.COLUMNS;
    static final int QUEUE_CAPACITY = Slots.PAGE_SIZE - QUEUE_START;
    /** Where an empty-queue / idle explanation sits: centre of the queue area. */
    private static final int EMPTY_CARD = QUEUE_START + Slots.COLUMNS + 4;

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
        NowPlayingData data = request.nowPlaying() == null ? NowPlayingData.empty() : request.nowPlaying();
        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID,
                        messages.format("gui.now-playing.breadcrumb"))
                .state(data.loading() ? PageState.LOADING : PageState.CONTENT)
                .back(MenuFrame.backItem(messages));

        addControls(builder, messages, data);
        builder.slot(Slots.cardSlot(HERO_CARD), heroCard(messages, data));
        builder.slot(Slots.cardSlot(PROGRESS_CARD), progressCard(messages, data));
        builder.slot(Slots.cardSlot(QUEUE_CARD), queueCard(messages, data));
        addQueue(builder, messages, request, data);
        return builder.build();
    }

    // ------------------------------------------------------------------
    // Header controls (only for playback the player owns)
    // ------------------------------------------------------------------

    private static void addControls(MenuPage.Builder builder, Messages messages, NowPlayingData data) {
        if (!data.controllable() || !data.isActive()) {
            return;
        }
        if (data.isPaused()) {
            builder.secondary(0, new MenuItem(Icon.of(IconRegistry.RESUME),
                    messages.format("gui.now-playing.control.resume"),
                    List.of(messages.format("gui.now-playing.control.resume-lore"))),
                    new MenuAction.PauseResume());
        } else {
            builder.secondary(0, new MenuItem(Icon.of(IconRegistry.PAUSE),
                    messages.format("gui.now-playing.control.pause"),
                    List.of(messages.format("gui.now-playing.control.pause-lore"))),
                    new MenuAction.PauseResume());
        }
        builder.secondary(1, new MenuItem(Icon.of(IconRegistry.STOP),
                messages.format("gui.now-playing.control.stop"),
                List.of(messages.format("gui.now-playing.control.stop-lore"))),
                new MenuAction.Stop());
        if (!data.queue().isEmpty()) {
            builder.primary(new MenuItem(Icon.of(IconRegistry.CLEAR),
                    messages.format("gui.now-playing.control.clear"),
                    List.of(messages.format("gui.now-playing.control.clear-lore",
                            "count", String.valueOf(data.queue().size())))),
                    new MenuAction.ClearQueue());
        }
    }

    // ------------------------------------------------------------------
    // Summary cards
    // ------------------------------------------------------------------

    private static MenuItem heroCard(Messages messages, NowPlayingData data) {
        if (data.loading()) {
            return MenuFrame.loadingCard(messages, "gui.now-playing.loading-lore");
        }
        boolean active = data.isActive();
        String song = blankTo(active ? data.songId() : null, messages.format("gui.now-playing.idle.song"));
        List<String> lore = new ArrayList<>();
        if (active) {
            lore.add(messages.format("gui.now-playing.hero-artist", "artist",
                    blankTo(data.artist(), messages.format("gui.now-playing.unknown-artist"))));
            lore.add(messages.format("gui.now-playing.hero-state", "state", stateLabel(messages, data.state())));
            lore.add(messages.format("gui.now-playing.hero-repeat", "repeat", repeatLabel(messages, data.repeat())));
        } else {
            lore.add(messages.format(data.source() == NowPlayingData.Source.NONE && !data.controllable()
                    ? "gui.now-playing.idle.managed" : "gui.now-playing.idle.artist"));
        }
        switch (data.source()) {
            case REGION -> lore.add(messages.format("gui.now-playing.source-region",
                    "name", blankTo(data.sourceName(), "-")));
            case DEFAULT -> lore.add(messages.format("gui.now-playing.source-default",
                    "name", blankTo(data.sourceName(), "-")));
            default -> {
            }
        }
        String icon = active && data.songId() != null ? SongsView.iconKeyFor(data.songId()) : IconRegistry.NOW_PLAYING;
        return new MenuItem(active ? Icon.glowing(icon) : Icon.of(icon),
                messages.format("gui.now-playing.hero", "song", song), lore);
    }

    /**
     * The only card that changes every second while a song plays; the live
     * refresh diff therefore rewrites this slot (and the bar) and nothing else.
     */
    static MenuItem progressCard(Messages messages, NowPlayingData data) {
        List<String> lore = new ArrayList<>(2);
        if (data.isActive() && data.length() > 0) {
            lore.add(StatsView.progressBar(data.progress()));
            lore.add(messages.format("gui.now-playing.progress-line",
                    "position", SongsView.formatDuration(data.position()),
                    "length", SongsView.formatDuration(data.length())));
        } else if (data.isActive() && data.position() <= 0) {
            // Per-player region timelines and the default soundtrack expose no position.
            lore.add(messages.format("gui.now-playing.progress-live"));
        } else if (data.isActive()) {
            lore.add(messages.format("gui.now-playing.progress-elapsed",
                    "position", SongsView.formatDuration(data.position())));
        } else {
            lore.add(messages.format("gui.now-playing.progress-idle"));
        }
        return new MenuItem(Icon.of(IconRegistry.PROGRESS), messages.format("gui.now-playing.progress"), lore);
    }

    private static MenuItem queueCard(Messages messages, NowPlayingData data) {
        List<String> lore = new ArrayList<>(2);
        if (!data.controllable()) {
            lore.add(messages.format("gui.now-playing.queue-managed"));
        } else if (data.queue().isEmpty()) {
            lore.add(messages.format("gui.now-playing.queue-empty"));
        } else {
            lore.add(messages.format("gui.now-playing.queue-count", "count", String.valueOf(data.queue().size())));
            lore.add(messages.format("gui.now-playing.queue-remove-hint"));
        }
        return new MenuItem(Icon.of(IconRegistry.QUEUE), messages.format("gui.now-playing.queue"), lore);
    }

    // ------------------------------------------------------------------
    // Queue rows
    // ------------------------------------------------------------------

    private static void addQueue(MenuPage.Builder builder, Messages messages, ViewRequest request,
                                 NowPlayingData data) {
        if (data.loading()) {
            return;
        }
        if (!data.controllable()) {
            if (!data.isActive()) {
                builder.slot(Slots.cardSlot(EMPTY_CARD), new MenuItem(Icon.of(IconRegistry.INFO),
                        messages.format("gui.now-playing.managed-title"),
                        List.of(messages.format("gui.now-playing.managed-lore"))));
            }
            return;
        }
        if (data.queue().isEmpty()) {
            builder.slot(Slots.cardSlot(EMPTY_CARD), new MenuItem(Icon.of(IconRegistry.INFO),
                    messages.format(data.isActive() ? "gui.now-playing.queue-empty-title"
                            : "gui.now-playing.idle-title"),
                    List.of(messages.format(data.isActive() ? "gui.now-playing.queue-empty-lore"
                            : "gui.now-playing.idle-lore"))));
            return;
        }
        Paging.PageSlice<String> slice = Paging.slice(data.queue(), request.page(), QUEUE_CAPACITY);
        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        int offset = (slice.page() - 1) * QUEUE_CAPACITY;
        for (int i = 0; i < slice.items().size(); i++) {
            String song = slice.items().get(i);
            int position = offset + i + 1;
            builder.slot(Slots.cardSlot(QUEUE_START + i),
                    new MenuItem(Icon.of(SongsView.iconKeyFor(song)),
                            messages.format("gui.now-playing.queue-entry",
                                    "position", String.valueOf(position), "song", song),
                            List.of(messages.format(position == 1
                                            ? "gui.now-playing.queue-next" : "gui.now-playing.queue-upcoming"),
                                    messages.format("gui.now-playing.queue-entry-hint"))),
                    new MenuAction.RemoveFromQueue(position, song));
        }
    }

    // ------------------------------------------------------------------
    // Labels
    // ------------------------------------------------------------------

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    static String stateLabel(Messages messages, PlaybackState state) {
        return switch (state) {
            case PLAYING -> messages.format("gui.now-playing.state.playing");
            case PAUSED -> messages.format("gui.now-playing.state.paused");
            case FINISHED -> messages.format("gui.now-playing.state.finished");
            case STOPPED -> messages.format("gui.now-playing.state.stopped");
        };
    }

    public static String repeatLabel(Messages messages, RepeatMode mode) {
        return switch (mode == null ? RepeatMode.NONE : mode) {
            case NONE -> messages.format("gui.repeat.off");
            case ONE -> messages.format("gui.repeat.one");
            case ALL -> messages.format("gui.repeat.all");
        };
    }
}
