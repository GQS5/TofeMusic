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
import com.tofemusic.model.PlaylistRepeat;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The playlist browser: one card per stored playlist, with the create verb in
 * the header. Left-click opens a playlist, right-click starts it.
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
        String title = messages.format("gui.playlists.breadcrumb");

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID, title)
                .title(new MenuItem(Icon.of(IconRegistry.BREADCRUMB), title, summaryLore(messages, data)))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages))
                .primary(new MenuItem(Icon.of(IconRegistry.CREATE), messages.format("gui.playlists.create"),
                        List.of(messages.format("gui.playlists.create.lore"))), new MenuAction.CreatePlaylist());
        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            PlaylistInfo info = slice.items().get(i);
            builder.slot(Slots.cardSlot(i),
                    playlistRow(messages, info, info.name().equalsIgnoreCase(data.activePlaylist())),
                    new MenuAction.OpenPlaylist(info.name()));
        }
        return builder.build();
    }

    private static MenuItem playlistRow(Messages messages, PlaylistInfo info, boolean active) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.playlists.row.meta", "count", String.valueOf(info.entryCount()),
                "repeat", repeatName(messages, info.repeat()),
                "shuffle", messages.format(info.shuffle() ? "gui.value.on" : "gui.value.off")));
        lore.add(messages.format("gui.playlists.row.play-hint"));
        String name = active
                ? messages.format("gui.songs.row.playing-marker") + " " + info.name()
                : info.name();
        Icon icon = active ? Icon.glowing(IconRegistry.PLAYLIST) : Icon.of(IconRegistry.PLAYLIST);
        return new MenuItem(icon, name, lore);
    }

    private static List<String> summaryLore(Messages messages, PlaylistData data) {
        int totalSongs = data.playlists().stream().mapToInt(PlaylistInfo::entryCount).sum();
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.playlists.summary.lore",
                "playlists", String.valueOf(data.playlists().size()),
                "songs", String.valueOf(totalSongs)));
        lore.add(data.activePlaylist() == null || data.activePlaylist().isBlank()
                ? messages.format("gui.playlists.summary.active.none")
                : messages.format("gui.playlists.summary.active", "playlist", data.activePlaylist()));
        return lore;
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.playlists.empty"),
                List.of(messages.format("gui.playlists.empty.lore")));
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY,
                messages.format("gui.playlists.breadcrumb"), illustration,
                MenuFrame.backItem(messages), new MenuAction.Back(),
                new MenuItem(Icon.of(IconRegistry.CREATE), messages.format("gui.playlists.create"),
                        List.of(messages.format("gui.playlists.create.lore"))),
                new MenuAction.CreatePlaylist());
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                messages.format("gui.playlists.breadcrumb"),
                MenuFrame.loadingCard(messages, "gui.playlists.loading.lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                messages.format("gui.playlists.breadcrumb"),
                MenuFrame.errorCard(messages, "gui.playlists.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    static String repeatName(Messages messages, PlaylistRepeat repeat) {
        String mode = repeat == null ? "none" : repeat.name().toLowerCase(Locale.ROOT);
        return messages.format("gui.playlists.repeat.mode." + mode);
    }
}
