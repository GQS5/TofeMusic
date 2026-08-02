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

        MenuItem selected = new MenuItem(Icon.of(IconRegistry.CHECK),
                messages.format("gui.editor.selected", "count", String.valueOf(playlist.selection().size())),
                List.of(messages.format("gui.editor.selected.lore")));
        MenuItem current = MenuItem.of(Icon.of(IconRegistry.PLAYLIST),
                messages.format("gui.editor.current", "name", playlist.name(),
                        "count", String.valueOf(playlist.songIds().size())));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.CANCEL), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem confirm = new MenuItem(Icon.of(IconRegistry.CONFIRM), messages.format("gui.editor.confirm"),
                List.of(messages.format("gui.editor.confirm.lore")));
        MenuItem selectAll = new MenuItem(Icon.of(IconRegistry.SELECT_ALL), messages.format("gui.editor.select-all"),
                List.of(messages.format("gui.editor.select-all.lore")));
        MenuItem clearAll = MenuItem.of(Icon.of(IconRegistry.CLEAR_ALL), messages.format("gui.editor.clear-all"));
        MenuItem prev = MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page"));
        MenuItem indicator = MenuItem.of(Icon.of(IconRegistry.PAGE),
                messages.format("gui.nav.page", "page", String.valueOf(slice.page()),
                        "pages", String.valueOf(slice.pages())));
        MenuItem next = MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, playlist));

        MenuPage.Builder builder = new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(request.accentArgb())
                .page(slice.page())
                .pages(slice.pages())
                .bar(TransportBar.build(messages, request.transport()))
                .context(0, selected, null)
                .context(1, current, null)
                .header(header)
                .headerContext(0, selectAll, new MenuAction.SelectAllSongs())
                .headerContext(1, clearAll, new MenuAction.ClearAllSongs())
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .paging(prev, indicator, next)
                .primary(confirm, new MenuAction.Confirm());
        if (!playlist.createMode()) {
            MenuItem clearPlaylist = new MenuItem(Icon.of(IconRegistry.DELETE),
                    messages.format("gui.editor.clear-playlist"),
                    List.of(messages.format("gui.editor.clear-playlist.lore")));
            builder.headerContext(2, clearPlaylist, new MenuAction.ClearPlaylist(playlist.name()));
        }
        for (int i = 0; i < slice.items().size(); i++) {
            builder.slot(Slots.cardSlot(i), rows.get(i), new MenuAction.SelectSongForPlaylist(slice.items().get(i)));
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
        MenuItem illustration = new MenuItem(Icon.of(IconRegistry.INFO), messages.format("gui.editor.empty"),
                List.of(messages.format("gui.editor.empty.lore")));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.CANCEL), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, playlist));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.EMPTY)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(illustration))
                .header(header)
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .build();
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, PlaylistData playlist) {
        MenuItem loading = MenuItem.of(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"));
        MenuItem back = new MenuItem(Icon.of(IconRegistry.CANCEL), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), breadcrumb(messages, playlist));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.LOADING)
                .breadcrumb(breadcrumb(messages, playlist))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(loading))
                .header(header)
                .slot(Slots.BACK, back, new MenuAction.Cancel())
                .build();
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason) {
        MenuItem error = new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format("gui.songs.error"),
                List.of(messages.format("gui.songs.error.lore", "reason", reason)));
        MenuItem retry = MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.editor.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.ERROR)
                .breadcrumb(messages.format("gui.editor.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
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
