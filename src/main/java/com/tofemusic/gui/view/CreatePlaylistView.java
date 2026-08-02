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

import java.util.List;

/**
 * The entry screen of the create-playlist wizard: explains the flow and offers
 * a single primary action that opens the anvil name prompt. From there the
 * wizard drops straight into the empty editor.
 */
public final class CreatePlaylistView implements MenuView {

    private static final String ID = "create-playlist";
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
        MenuItem intro = new MenuItem(Icon.of(IconRegistry.PLAYLIST), messages.format("gui.playlists.create.intro"),
                List.of(messages.format("gui.playlists.create.intro.lore")));
        MenuItem enterName = new MenuItem(Icon.of(IconRegistry.RENAME),
                messages.format("gui.playlists.create.enter-name"),
                List.of(messages.format("gui.playlists.create.enter-name.lore")));
        MenuItem header = MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), messages.format("gui.playlists.create.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.playlists.create.breadcrumb"))
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()))
                .content(List.of(intro))
                .header(header)
                .back(PlaylistBrowserView.backItem(messages))
                .primary(enterName, new MenuAction.CreatePlaylist())
                .build();
    }
}
