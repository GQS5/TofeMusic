package com.tofemusic.gui.view;

import com.tofemusic.api.PlaylistInfo;
import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The playlist browser: one row per stored playlist (name, song count, repeat
 * and shuffle status, and a now-playing marker), a Create button as the
 * primary action, and an empty state. With the coordinator's hard cap of five
 * playlists no page is ever needed, but the view still pages via the shared
 * framework so the rules stay uniform.
 */
public final class PlaylistBrowserView implements MenuView {

    private static final String ID = "playlists";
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
        PlaylistData data = request.playlist() == null ? PlaylistData.empty() : request.playlist();
        if (data.hasError()) {
            return errorPage(messages, request, data.error());
        }
        if (data.isLoading()) {
            return loadingPage(messages, request);
        }
        if (data.playlists().isEmpty()) {
            return emptyPage(messages, request);
        }
        return contentPage(messages, request, data);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, PlaylistData data) {
        Paging.PageSlice<PlaylistInfo> slice = Paging.slice(data.playlists(), request.page(), request.pageSize());
        List<MenuItem> rows = new ArrayList<>();
        for (PlaylistInfo info : slice.items()) {
            rows.add(playlistRow(messages, info, info.name().equalsIgnoreCase(data.activePlaylist())));
        }

        MenuItem back = backItem(messages);
        MenuItem summary = summaryItem(messages, data);
        MenuItem create = new MenuItem(Icon.of(IconRegistry.CREATE), messages.format("gui.playlists.create"),
                List.of(messages.format("gui.playlists.create.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.playlists.breadcrumb"));
        MenuItem prev = MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of(IconRegistry.PAGE),
                messages.format("gui.nav.page", "page", String.valueOf(slice.page()),
                        "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page"));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.playlists.breadcrumb"))
                .accent(request.accentArgb())
                .page(slice.page())
                .pages(slice.pages())
                .content(List.of(summary))
                .bar(TransportBar.build(messages, request.transport()))
                .header(header)
                .back(back)
                .paging(prev, indicator, next)
                .primary(create, new MenuAction.CreatePlaylist());
        for (int i = 0; i < slice.items().size(); i++) {
            int slot = Slots.cardSlot(i + 1);
            builder.slot(slot, rows.get(i), new MenuAction.OpenPlaylist(slice.items().get(i).name()));
        }
        return builder.build();
    }

    private static MenuItem playlistRow(Messages messages, PlaylistInfo info, boolean active) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.playlists.row.meta", "count", String.valueOf(info.entryCount()),
                "repeat", highlight(messages, repeatName(messages, info.repeat())),
                "shuffle", highlight(messages, messages.format(info.shuffle() ? "gui.value.on" : "gui.value.off"))));
        lore.add(messages.format("gui.playlists.row.play-hint"));
        String name = active
                ? messages.format("gui.songs.row.playing-marker") + " " + info.name()
                : info.name();
        Icon icon = active ? Icon.glowing(IconRegistry.PLAYLIST) : Icon.of(IconRegistry.PLAYLIST);
        return new MenuItem(icon, name, lore);
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.playlists.empty"),
                List.of(messages.format("gui.playlists.empty.lore"), messages.format("gui.playlists.empty.lore2")));
        MenuItem create = new MenuItem(Icon.of(IconRegistry.CREATE), messages.format("gui.playlists.create"),
                List.of(messages.format("gui.playlists.create.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.playlists.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(messages.format("gui.playlists.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(illustration))
                .header(header)
                .back(backItem(messages))
                .primary(create, new MenuAction.CreatePlaylist())
                .build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        MenuItem loading = MenuItem.of(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"),
                List.of(messages.format("gui.playlists.loading.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.playlists.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(messages.format("gui.playlists.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .back(backItem(messages))
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.playlists.error"),
                List.of(messages.format("gui.playlists.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.playlists.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.playlists.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(backItem(messages))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    private static MenuItem summaryItem(Messages messages, PlaylistData data) {
        int totalSongs = data.playlists().stream().mapToInt(PlaylistInfo::entryCount).sum();
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.playlists.summary.lore", "playlists", String.valueOf(data.playlists().size()),
                "songs", String.valueOf(totalSongs)));
        lore.add(data.activePlaylist() == null || data.activePlaylist().isBlank()
                ? messages.format("gui.playlists.summary.active.none")
                : messages.format("gui.playlists.summary.active", "playlist", data.activePlaylist()));
        lore.add(messages.format("gui.playlists.summary.lore2"));
        return new MenuItem(Icon.of(IconRegistry.PLAYLISTS), messages.format("gui.playlists.summary"), lore);
    }

    static String repeatName(Messages messages, PlaylistRepeat repeat) {
        String mode = repeat == null ? "none" : repeat.name().toLowerCase(Locale.ROOT);
        return messages.format("gui.playlists.repeat.mode." + mode);
    }

    /** Renders an active value consistently highlighted in gold. */
    static String highlight(Messages messages, String value) {
        return messages.format("gui.value.highlight", "value", value);
    }

    static MenuItem backItem(Messages messages) {
        return new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
    }
}
