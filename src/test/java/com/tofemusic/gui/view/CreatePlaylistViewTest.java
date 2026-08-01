package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatePlaylistViewTest {

    private final CreatePlaylistView view = new CreatePlaylistView();
    private final Messages messages = Messages.defaults();

    @Test
    void idParentAndState() {
        assertEquals("create-playlist", view.id());
        assertEquals("playlists", view.parentId());
        MenuPage page = render();
        assertEquals(PageState.CONTENT, page.state());
    }

    @Test
    void primaryOpensTheNamePrompt() {
        MenuPage page = render();
        assertInstanceOf(MenuAction.CreatePlaylist.class, page.actionAt(Slots.PRIMARY),
                "the wizard's primary re-invokes the create action, which opens the anvil");
        assertTrue(page.slots().get(Slots.PRIMARY).item().name().contains("Enter name"));
    }

    @Test
    void backNavigatesToBrowser() {
        MenuPage page = render();
        assertInstanceOf(MenuAction.Back.class, page.actionAt(Slots.BACK));
        assertTrue(page.hasBack());
    }

    @Test
    void breadcrumbAnnouncesCreate() {
        assertTrue(render().breadcrumb().contains("Create Playlist"));
    }

    private MenuPage render() {
        return view.render(messages, new ViewRequest("create-playlist", 1, null, 0L, 0xFF55FFFF, 24,
                Set.of(), SongsData.empty(), PlaylistData.empty(), null));
    }
}
