package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Paging;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * The playlist editor: the full library, paged, with a left-click toggle that
 * builds an ordered selection (selection order is the playlist order).
 * Selected rows glow and carry a checkmark. Editing never writes to the API;
 * only the Confirm action (via the generic Confirm dialog) commits the
 * selection through {@code PlaylistAPI.setSongs}.
 */
public final class PlaylistEditorView implements MenuView {

    private static final String ID = "playlist-editor";
    private static final String PARENT_ID = "playlist";
    private static final int ACCENT = 0xFF55AA00;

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
        SongsData songs = request.songs() == null ? SongsData.provisioning() : request.songs();
        PlaylistData playlist = request.playlist() == null ? PlaylistData.empty() : request.playlist();
        if (songs.hasError()) {
            return errorPage(messages, request, songs.error());
        }
        if (songs.isLoading()) {
            return loadingPage(messages, request, playlist);
        }
        if (songs.names().isEmpty()) {
            return emptyPage(messages, request, playlist);
        }
        return contentPage(messages, request, songs, playlist);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, SongsData songs, PlaylistData playlist) {
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());
        List<MenuItem> rows = new ArrayList<>();
        for (String name : slice.items()) {
            rows.add(songRow(messages, name, playlist.isSelected(name), playlist.selectionPosition(name)));
        }

        MenuItem selected = new MenuItem(Icon.of("check"),
                messages.format("gui.editor.selected", "count", String.valueOf(playlist.selection().size())),
                List.of(messages.format("gui.editor.selected.lore")));
        MenuItem current = MenuItem.of(Icon.of("playlist"),
                messages.format("gui.editor.current", "name", playlist.name(),
                        "count", String.valueOf(playlist.songIds().size())));
        MenuItem clearSelection = new MenuItem(Icon.of("clear"),
                messages.format("gui.editor.clear-selection"),
                List.of(messages.format("gui.editor.clear-selection.lore")));
        MenuItem back = new MenuItem(Icon.of("cancel"), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem confirm = new MenuItem(Icon.of("confirm"), messages.format("gui.editor.confirm"),
                List.of(messages.format("gui.editor.confirm.lore")));
        MenuItem selectAll = new MenuItem(Icon.of("playlists"), messages.format("gui.editor.select-all"),
                List.of(messages.format("gui.editor.select-all.lore")));
        MenuItem clearAll = MenuItem.of(Icon.of("clear"), messages.format("gui.editor.clear-all"));
        MenuItem prev = MenuItem.of(Icon.of("prev"), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of("page"),
                messages.format("gui.nav.page", "page", String.valueOf(slice.page()),
                        "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of("next"), messages.format("gui.nav.next-page"));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, playlist));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(ACCENT)
                .page(slice.page())
                .pages(slice.pages())
                .content(rows)
                .context(0, selected, null)
                .context(1, current, null)
                .context(2, clearSelection, new MenuAction.ClearAllSongs())
                .header(header)
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .paging(prev, indicator, next)
                .primary(confirm, new MenuAction.Confirm())
                .slot(Slots.HINTS, selectAll, new MenuAction.SelectAllSongs())
                .slot(Slots.HINTS + 1, clearAll, new MenuAction.ClearAllSongs());
        if (!playlist.createMode()) {
            MenuItem clearPlaylist = new MenuItem(Icon.of("delete"),
                    messages.format("gui.editor.clear-playlist"),
                    List.of(messages.format("gui.editor.clear-playlist.lore")));
            builder.slot(Slots.HINTS + 2, clearPlaylist, new MenuAction.ClearPlaylist(playlist.name()));
        }
        for (int i = 0; i < slice.items().size(); i++) {
            int slot = Slots.CONTENT_FIRST + i;
            builder.slot(slot, rows.get(i), new MenuAction.SelectSongForPlaylist(slice.items().get(i)));
        }
        return builder.build();
    }

    private static MenuItem songRow(Messages messages, String name, boolean selected, int position) {
        List<String> lore = new ArrayList<>();
        lore.add(selected
                ? messages.format("gui.editor.row.selected", "position", String.valueOf(position))
                : messages.format("gui.editor.row.select-hint"));
        String displayName = selected
                ? messages.format("gui.editor.row.selected-marker") + " " + name
                : name;
        Icon icon = selected
                ? Icon.glowing(SongsView.iconKeyFor(name))
                : Icon.of(SongsView.iconKeyFor(name));
        return new MenuItem(icon, displayName, lore);
    }

    private MenuPage emptyPage(Messages messages, ViewRequest request, PlaylistData playlist) {
        MenuItem illustration = new MenuItem(Icon.of("info"), messages.format("gui.editor.empty"),
                List.of(messages.format("gui.editor.empty.lore")));
        MenuItem back = new MenuItem(Icon.of("cancel"), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, playlist));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(ACCENT)
                .content(List.of(illustration))
                .header(header)
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, PlaylistData playlist) {
        MenuItem loading = MenuItem.of(Icon.of("note"), messages.format("gui.loading"));
        MenuItem back = new MenuItem(Icon.of("cancel"), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem header = MenuItem.of(Icon.of("header"), breadcrumb(messages, playlist));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(ACCENT)
                .content(List.of(loading))
                .header(header)
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of("close"), messages.format("gui.songs.error"),
                List.of(messages.format("gui.songs.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of("refresh"), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of("header"), messages.format("gui.editor.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.editor.breadcrumb"))
                .accent(ACCENT)
                .content(List.of(error))
                .header(header)
                .slot(Slots.BACK, backItem(messages), new MenuAction.Cancel())
                .primary(retry, new MenuAction.Refresh())
                .build();
    }

    private static String breadcrumb(Messages messages, PlaylistData playlist) {
        String key = playlist.createMode() ? "gui.editor.breadcrumb.create" : "gui.editor.breadcrumb";
        return messages.format(key, "playlist", playlist.name() == null ? "" : playlist.name());
    }

    private static MenuItem backItem(Messages messages) {
        return PlaylistBrowserView.backItem(messages);
    }
}
