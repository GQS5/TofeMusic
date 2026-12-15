package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.menu.TransportBar;
import com.tofemusic.model.Song;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * The single-playlist view: the playlist's songs in order (position, icon,
 * name, duration/notes, glowing current track), a status line in the context
 * row, and a header with Edit / Rename / Delete plus a Play/Stop primary.
 * Playback control lives in the permanent player bar (repeat/shuffle are
 * contextual and drive this playlist while it is the active session).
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
        List<MenuItem> rows = new ArrayList<>();
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            int position = (slice.page() - 1) * request.pageSize() + i + 1;
            boolean playing = name.equals(data.currentSongId());
            rows.add(songRow(messages, name, data.metadata().get(name), position, playing));
        }

        String playlistName = data.name() == null ? "" : data.name();
        MenuItem back = backItem(messages);
        MenuItem status = statusItem(messages, data);
        MenuItem prev = MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of(IconRegistry.PAGE),
                messages.format("gui.nav.page", "page", String.valueOf(slice.page()),
                        "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page"));
        MenuItem primary = data.playing()
                ? new MenuItem(Icon.of(IconRegistry.STOP), messages.format("gui.playlist.stop"),
                        List.of(messages.format("gui.playlist.stop.lore")))
                : new MenuItem(Icon.of(IconRegistry.PLAY_SONG), messages.format("gui.playlist.play"),
                        List.of(messages.format("gui.playlist.play.lore")));
        MenuAction primaryAction = data.playing()
                ? new MenuAction.StopPlaylist()
                : new MenuAction.PlayPlaylist(playlistName);
        MenuItem edit = new MenuItem(Icon.of(IconRegistry.EDIT), messages.format("gui.playlist.edit"),
                List.of(messages.format("gui.playlist.edit.lore")));
        MenuItem rename = new MenuItem(Icon.of(IconRegistry.RENAME), messages.format("gui.playlist.rename"),
                List.of(messages.format("gui.playlist.rename.lore")));
        MenuItem delete = new MenuItem(Icon.of(IconRegistry.DELETE), messages.format("gui.playlist.delete"),
                List.of(messages.format("gui.playlist.delete.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, data.name()));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(breadcrumb(messages, data.name()))
                .accent(request.accentArgb())
                .page(slice.page())
                .pages(slice.pages())
                .bar(TransportBar.build(messages, request.transport()))
                .context(0, status, null)
                .header(header)
                .headerContext(0, edit, new MenuAction.EditPlaylist(playlistName))
                .headerContext(1, rename, new MenuAction.RenamePlaylist(playlistName))
                .headerContext(2, delete, new MenuAction.DeletePlaylist(playlistName))
                .back(back)
                .paging(prev, indicator, next)
                .primary(primary, primaryAction);
        for (int i = 0; i < slice.items().size(); i++) {
            int position = (slice.page() - 1) * request.pageSize() + i + 1;
            builder.slot(Slots.cardSlot(i), rows.get(i),
                    new MenuAction.PlayPlaylistAt(playlistName, position));
        }
        return builder.build();
    }

    private static MenuItem songRow(Messages messages, String name, Song song, int position, boolean playing) {
        List<String> lore = new ArrayList<>();
        if (song != null) {
            lore.add(messages.format("gui.playlist.row.meta", "value", SongsView.formatDuration(song.durationSeconds()),
                    "notes", String.valueOf(song.noteCount())));
        }
        String displayName = (playing ? messages.format("gui.playlist.row.playing-marker") + " " : "")
                + messages.format("gui.playlist.row.position", "value", String.valueOf(position))
                + " " + name;
        Icon icon = playing ? Icon.glowing(SongsView.iconKeyFor(name)) : Icon.of(SongsView.iconKeyFor(name));
        return new MenuItem(icon, displayName, lore);
    }

    private static MenuItem statusItem(Messages messages, PlaylistData data) {
        String line;
        if (data.playing() && data.currentSongId() != null) {
            String stateKey = "gui.playlist.status.playing";
            line = messages.format(stateKey, "song", data.currentSongId(),
                    "index", String.valueOf(data.currentIndex() + 1),
                    "total", String.valueOf(data.songIds().size()));
        } else {
            line = messages.format("gui.playlist.status.stopped", "count", String.valueOf(data.songIds().size()));
        }
        return new MenuItem(Icon.of(IconRegistry.STATUS), messages.format("gui.playlist.status.title"), List.of(line));
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request, PlaylistData data) {
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.playlist.empty"),
                List.of(messages.format("gui.playlist.empty.lore")));
        MenuItem edit = new MenuItem(Icon.of(IconRegistry.EDIT), messages.format("gui.playlist.edit"),
                List.of(messages.format("gui.playlist.edit.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, data.name()));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(breadcrumb(messages, data.name()))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(illustration))
                .header(header)
                .back(backItem(messages))
                .primary(edit, new MenuAction.EditPlaylist(data.name() == null ? "" : data.name()))
                .build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, String name) {
        MenuItem loading = new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"),
                List.of(messages.format("gui.playlist.loading.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, name));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(breadcrumb(messages, name))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .back(backItem(messages))
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        PlaylistData data = request.playlist() == null ? PlaylistData.empty() : request.playlist();
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.playlist.error"),
                List.of(messages.format("gui.playlist.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, data.name()));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(breadcrumb(messages, data.name()))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(error))
                .header(header)
                .back(backItem(messages))
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    private static String breadcrumb(Messages messages, String playlistName) {
        return messages.format("gui.playlist.breadcrumb", "playlist",
                playlistName == null ? "" : playlistName);
    }

    private static MenuItem backItem(Messages messages) {
        return PlaylistBrowserView.backItem(messages);
    }
}
