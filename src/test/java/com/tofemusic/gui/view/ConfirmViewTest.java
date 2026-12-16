package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.PageState;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.messages.Messages;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfirmViewTest {

    private final ConfirmView view = new ConfirmView();
    private final Messages messages = Messages.defaults();

    private MenuPage render(ConfirmData data) {
        return view.render(messages, new ViewRequest("confirm", 1, null, 0L, 0xFF55FFFF, 24,
                Set.of(), SongsData.empty(), PlaylistData.empty(), data));
    }

    @Test
    void confirmStateShowsGivenTitleAndLore() {
        MenuPage page = render(new ConfirmData("Delete playlist 'Roadtrip'?", "Confirm", "Cancel",
                List.of("This cannot be undone.")));
        assertEquals(PageState.CONFIRM, page.state());
        assertTrue(page.slots().get(Slots.centerSlot()).item().name().contains("Delete playlist"),
                "confirm dialog shows the title");
        assertTrue(page.slots().get(Slots.centerSlot()).item().lore().stream().anyMatch(l -> l.contains("cannot be undone")));
    }

    @Test
    void confirmAndCancelActions() {
        MenuPage page = render(new ConfirmData("Delete?", "Confirm", "Cancel", List.of()));
        assertInstanceOf(MenuAction.Confirm.class, page.actionAt(Slots.PRIMARY));
        assertTrue(page.slots().get(Slots.PRIMARY).item().name().contains("Confirm"));
        assertInstanceOf(MenuAction.Cancel.class, page.actionAt(Slots.BACK));
        assertTrue(page.slots().get(Slots.BACK).item().name().contains("Cancel"));
    }

    @Test
    void nullDataFallsBackToGenericLabels() {
        MenuPage page = render(null);
        assertEquals(PageState.CONFIRM, page.state());
        assertInstanceOf(MenuAction.Confirm.class, page.actionAt(Slots.PRIMARY));
        assertInstanceOf(MenuAction.Cancel.class, page.actionAt(Slots.BACK));
    }
}
