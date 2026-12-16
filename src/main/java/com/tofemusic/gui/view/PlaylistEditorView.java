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

import java.util.ArrayList;
import java.util.List;

/**
 * The playlist editor: the full library, paged, with a left-click toggle that
 * builds an ordered selection (selection order is the playlist order).
 * Selected rows glow and carry a checkmark. Nothing is written to the API
 * until the header Save verb is confirmed.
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
            return errorPage(messages, request, songs.error(), playlist);
        }
        if (songs.isLoading()) {
            return loadingPage(messages, request, playlist);
        }
        if (songs.names().isEmpty()) {
            return emptyPage(messages, request, playlist);
        }
        return contentPage(messages, request, songs, playlist);
    }

    private MenuPage contentPage(Messages messages, ViewRequest request, SongsData songs,
                                 PlaylistData playlist) {
        Paging.PageSlice<String> slice = Paging.slice(songs.names(), request.page(), request.pageSize());
        String title = breadcrumb(messages, playlist);

        MenuPage.Builder builder = MenuFrame.titled(messages, request, ID, PARENT_ID, title)
                .title(new MenuItem(Icon.of(IconRegistry.BREADCRUMB), title, titleLore(messages, playlist)))
                .state(PageState.CONTENT)
                .back(MenuFrame.cancelItem(messages), new MenuAction.Cancel())
                .secondary(0, new MenuItem(Icon.of(IconRegistry.SELECT_ALL),
                                messages.format("gui.editor.select-all"),
                                List.of(messages.format("gui.editor.select-all.lore"))),
                        new MenuAction.SelectAllSongs())
                .secondary(1, new MenuItem(Icon.of(IconRegistry.CLEAR_ALL),
                                messages.format("gui.editor.clear-all"),
                                List.of(messages.format("gui.editor.clear-all.lore"))),
                        new MenuAction.ClearAllSongs())
                .primary(new MenuItem(Icon.of(IconRegistry.CONFIRM), messages.format("gui.editor.confirm"),
                        List.of(messages.format("gui.editor.confirm.lore"))), new MenuAction.Confirm());
        if (!playlist.createMode()) {
            builder.secondary(2, new MenuItem(Icon.of(IconRegistry.DELETE),
                            messages.format("gui.editor.clear-playlist"),
                            List.of(messages.format("gui.editor.clear-playlist.lore"))),
                    new MenuAction.ClearPlaylist(playlist.name()));
        }
        MenuFrame.paging(builder, messages, slice.page(), slice.pages());
        for (int i = 0; i < slice.items().size(); i++) {
            String name = slice.items().get(i);
            builder.slot(Slots.cardSlot(i),
                    songRow(messages, name, playlist.isSelected(name), playlist.selectionPosition(name)),
                    new MenuAction.SelectSongForPlaylist(name));
        }
        return builder.build();
    }

    private static List<String> titleLore(Messages messages, PlaylistData playlist) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format("gui.editor.selected.lore.count",
                "count", String.valueOf(playlist.selection().size())));
        lore.add(messages.format("gui.editor.current", "name", playlist.name() == null ? "" : playlist.name(),
                "count", String.valueOf(playlist.songIds().size())));
        return lore;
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
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.EMPTY,
                breadcrumb(messages, playlist), illustration,
                MenuFrame.cancelItem(messages), new MenuAction.Cancel(), null, null);
    }

    private MenuPage loadingPage(Messages messages, ViewRequest request, PlaylistData playlist) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.LOADING,
                breadcrumb(messages, playlist),
                MenuFrame.loadingCard(messages, "gui.editor.loading.lore"),
                MenuFrame.cancelItem(messages), new MenuAction.Cancel(), null, null);
    }

    private MenuPage errorPage(Messages messages, ViewRequest request, String reason,
                               PlaylistData playlist) {
        return MenuFrame.state(messages, request, ID, PARENT_ID, PageState.ERROR,
                breadcrumb(messages, playlist),
                MenuFrame.errorCard(messages, "gui.songs.error", reason),
                MenuFrame.cancelItem(messages), new MenuAction.Cancel(),
                MenuFrame.retryItem(messages), new MenuAction.Refresh());
    }

    private static String breadcrumb(Messages messages, PlaylistData playlist) {
        String key = playlist.createMode() ? "gui.editor.breadcrumb.create" : "gui.editor.breadcrumb";
        return messages.format(key, "playlist", playlist.name() == null ? "" : playlist.name());
    }
}
