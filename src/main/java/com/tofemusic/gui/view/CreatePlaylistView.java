package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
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
    private static final int ACCENT = 0xFF00AA00;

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
        MenuItem intro = new MenuItem(Icon.of("create"), messages.format("gui.playlists.create.intro"),
                List.of(messages.format("gui.playlists.create.intro.lore")));
        MenuItem enterName = new MenuItem(Icon.of("rename"),
                messages.format("gui.playlists.create.enter-name"),
                List.of(messages.format("gui.playlists.create.enter-name.lore")));
        MenuItem header = MenuItem.of(Icon.of("header"), messages.format("gui.playlists.create.breadcrumb"));
        return new MenuPage.Builder(ID, PARENT_ID)
                .state(PageState.CONTENT)
                .breadcrumb(messages.format("gui.playlists.create.breadcrumb"))
                .accent(ACCENT)
                .content(List.of(intro))
                .header(header)
                .back(PlaylistBrowserView.backItem(messages))
                .primary(enterName, new MenuAction.CreatePlaylist())
                .build();
    }
}
