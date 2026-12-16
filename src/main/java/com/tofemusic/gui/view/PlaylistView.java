package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.model.Song;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * One playlist: its songs in order, with edit/rename/delete as header
 * secondaries and play/stop as the header verb.
 */
public final class PlaylistView implements MenuView {

    private static final String ID = "playlist";
    private static final String PARENT_ID = "playlists";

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
            return loadingPage(messages, request, data.name());
        }
        if (data.songIds().isEmpty()) {
            return emptyPage(messages, request, data);
        }
        return contentPage(messages, request, data);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, PlaylistData data) {
        Paging.PageSlice<String> slice = Paging.slice(data.songIds(), request.page(), request.pageSize());
        String playlistName = data.name() == null ? "" : data.name();
        String title = breadcrumb(messages, playlistName);

        MenuItem primary = data.playing()
                ? new MenuItem(Icon.of(IconRegistry.STOP), messages.format("gui.playlist.stop"),
                        List.of(messages.format("gui.playlist.stop.lore")))
                : new MenuItem(Icon.of(IconRegistry.PLAY_SONG), messages.format("gui.playlist.play"),
                        List.of(messages.format("gui.playlist.play.lore")));
        MenuAction primaryAction = data.playing()
                ? new MenuAction.StopPlaylist()
                : new MenuAction.PlayPlaylist(playlistName);

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID, title)
                .title(new MenuItem(Icon.of(IconRegistry.BREADCRUMB), title, titleLore(messages, data)))
                .state(PageState.CONTENT)
                .back(MenuFrame.backItem(messages))
                .secondary(0, new MenuItem(Icon.of(IconRegistry.EDIT), messages.format("gui.playlist.edit"),
                                List.of(messages.format("gui.playlist.edit.lore"))),
                        new MenuAction.EditPlaylist(playlistName))
                .secondary(1, new MenuItem(Icon.of(IconRegistry.RENAME), messages.format("gui.playlist.rename"),
                                List.of(messages.format("gui.playlist.rename.lore"))),
                        new MenuAction.RenamePlaylist(playlistName))
                .secondary(2, new MenuItem(Icon.of(IconRegistry.DELETE), messages.format("gui.playlist.delete"),
                                List.of(messages.format("gui.playlist.delete.lore"))),
                        new MenuAction.DeletePlaylist(playlistName))
                .primary(primary, primaryAction);
        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            int position = (slice.page() - 1) * request.pageSize() + i + 1;
            builder.slot(Slots.cardSlot(i),
                    songRow(messages, name, data.metadata().get(name), position,
                            name.equals(data.currentSongId())),
                    new MenuAction.PlayPlaylistAt(playlistName, position));
        }
        return builder.build();
    }

    private static List<String> titleLore(Messages messages, PlaylistData data) {
        List<String> lore = new ArrayList<>();
        if (data.playing() && data.currentSongId() != null) {
            lore.add(messages.format("gui.playlist.status.playing",
                    "song", data.currentSongId(),
                    "index", String.valueOf(data.currentIndex() + 1),
                    "total", String.valueOf(data.songIds().size())));
        } else {
            lore.add(messages.format("gui.playlist.status.stopped",
                    "count", String.valueOf(data.songIds().size())));
        }
        lore.add(messages.format("gui.playlist.title.meta",
                "repeat", PlaylistBrowserView.repeatName(messages, data.repeat()),
                "shuffle", messages.format(data.shuffle() ? "gui.value.on" : "gui.value.off")));
        return lore;
    }

    private static MenuItem songRow(Messages messages, String name, Song song, int position, boolean playing) {
        List<String> lore = new ArrayList<>();
        if (song != null) {
            lore.add(messages.format("gui.playlist.row.meta", "value", SongsView.formatDuration(song.durationSeconds()),
                    "notes", String.valueOf(song.noteCount())));
        }
        lore.add(messages.format("gui.playlist.row.play-hint"));
        String displayName = (playing ? messages.format("gui.playlist.row.playing-marker") + " " : "")
                + messages.format("gui.playlist.row.position", "value", String.valueOf(position))
                + " " + name;
        Icon icon = playing ? Icon.glowing(SongsView.iconKeyFor(name)) : Icon.of(SongsView.iconKeyFor(name));
        return new MenuItem(icon, displayName, lore);
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request, PlaylistData data) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.playlist.empty"),
                List.of(messages.format("gui.playlist.empty.lore")));
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY,
                breadcrumb(messages, data.name()), illustration,
                MenuFrame.backItem(messages), new MenuAction.Back(),
                new MenuItem(Icon.of(IconRegistry.EDIT), messages.format("gui.playlist.edit"),
                        List.of(messages.format("gui.playlist.edit.lore"))),
                new MenuAction.EditPlaylist(data.name() == null ? "" : data.name()));
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String name) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                breadcrumb(messages, name),
                MenuFrame.loadingCard(messages, "gui.playlist.loading.lore"),
                MenuFrame.backItem(messages), new MenuAction.Back(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        PlaylistData data = request.playlist() == null ? PlaylistData.empty() : request.playlist();
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                breadcrumb(messages, data.name()),
                MenuFrame.errorCard(messages, "gui.playlist.error", reason),
                MenuFrame.backItem(messages), new MenuAction.Back(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    private static String breadcrumb(Messages messages, String playlistName) {
        return messages.format("gui.playlist.breadcrumb", "playlist",
                playlistName == null ? "" : playlistName);
    }
}
