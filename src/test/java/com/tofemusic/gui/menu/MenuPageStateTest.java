package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuPageStateTest {

    @Test
    void contentStateHasMetadataInSlots() {
        MenuPage page = new MenuPage.Builder("content-test", "parent")
                .state(PageState.CONTENT)
                .breadcrumb("Browse")
                .accent(0xFF55FFFF)
                .content(List.of(MenuItem.of(Icon.of("songs"), "Item A")))
                .back(MenuItem.of(Icon.of("back"), "Back"))
                .primary(MenuItem.of(Icon.of("close"), "Close"), new MenuAction.Close())
                .build();

        assertEquals(PageState.CONTENT, page.state());
        assertEquals("Browse", page.breadcrumb());
        assertEquals(0xFF55FFFF, page.accent());
        assertTrue(page.hasBack());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.item());
        assertEquals("Back", backSlot.item().name());

        MenuSlot primarySlot = page.slots().get(Slots.PRIMARY);
        assertNotNull(primarySlot.action());
    }

    @Test
    void loadingStatePreservesBreadcrumbAndHasNoActionOnPrimary() {
        MenuPage page = new MenuPage.Builder("loading-test", null)
                .state(PageState.LOADING)
                .breadcrumb("Loading...")
                .header(MenuItem.of(Icon.of("header"), "Please Wait"))
                .build();

        assertEquals(PageState.LOADING, page.state());
        assertEquals("Loading...", page.breadcrumb());

        MenuSlot headerSlot = page.slots().get(Slots.HEADER);
        assertEquals("Please Wait", headerSlot.item().name());

        MenuSlot primarySlot = page.slots().get(Slots.PRIMARY);
        assertEquals("filler", primarySlot.item().icon().key());
        assertNull(primarySlot.action());
    }

    @Test
    void emptyStateRendersIllustrativeContent() {
        MenuItem illustration = MenuItem.of(Icon.of("info"), "No songs found");
        MenuPage page = new MenuPage.Builder("empty-test", "parent")
                .state(PageState.EMPTY)
                .breadcrumb("Empty")
                .content(List.of(illustration))
                .back(MenuItem.of(Icon.of("back"), "Back"))
                .build();

        assertEquals(PageState.EMPTY, page.state());
        assertEquals("Empty", page.breadcrumb());
        assertTrue(page.hasBack());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.action());
        assertTrue(backSlot.action() instanceof MenuAction.Back);

        String firstName = page.slots().get(0).item().name();
        assertEquals("No songs found", firstName);
    }

    @Test
    void errorStateShowsReasonAndRetryAction() {
        MenuItem errorItem = MenuItem.of(Icon.of("close"), "Load failed: timeout");
        MenuPage page = new MenuPage.Builder("error-test", "parent")
                .state(PageState.ERROR)
                .breadcrumb("Error")
                .content(List.of(errorItem))
                .back(MenuItem.of(Icon.of("back"), "Back"))
                .primary(MenuItem.of(Icon.of("close"), "Retry"), new MenuAction.Refresh())
                .build();

        assertEquals(PageState.ERROR, page.state());
        assertEquals("Error", page.breadcrumb());

        assertEquals("Load failed: timeout", page.slots().get(0).item().name());

        MenuSlot primarySlot = page.slots().get(Slots.PRIMARY);
        assertTrue(primarySlot.action() instanceof MenuAction.Refresh);
        assertEquals("Retry", primarySlot.item().name());
    }

    @Test
    void confirmStateShowsConfirmAndCancelActions() {
        MenuItem confirmItem = MenuItem.of(Icon.of("close"), "Delete \"MyList\"?");
        MenuPage page = new MenuPage.Builder("confirm-test", "parent")
                .state(PageState.CONFIRM)
                .breadcrumb("Confirm")
                .content(List.of(confirmItem))
                .back(MenuItem.of(Icon.of("back"), "Cancel"))
                .primary(MenuItem.of(Icon.of("close"), "Confirm"), new MenuAction.Close())
                .build();

        assertEquals(PageState.CONFIRM, page.state());
        assertEquals("Confirm", page.breadcrumb());

        assertEquals("Delete \"MyList\"?", page.slots().get(0).item().name());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertTrue(backSlot.action() instanceof MenuAction.Back);
        assertEquals("Cancel", backSlot.item().name());

        MenuSlot primarySlot = page.slots().get(Slots.PRIMARY);
        assertTrue(primarySlot.action() instanceof MenuAction.Close);
        assertEquals("Confirm", primarySlot.item().name());
    }

    @Test
    void allStatesStillContainThirtySixSlots() {
        for (PageState state : PageState.values()) {
            MenuPage page = new MenuPage.Builder("state-test", "parent")
                    .state(state)
                    .build();
            assertEquals(Slots.SIZE, page.slots().size(),
                    "PageState " + state + " should produce " + Slots.SIZE + " slots");
        }
    }

    @Test
    void contentStateSlotBoundariesRespected() {
        List<MenuItem> items = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            items.add(MenuItem.of(Icon.of("songs"), "Item " + i));
        }

        MenuPage page = new MenuPage.Builder("boundary-test", null)
                .state(PageState.CONTENT)
                .content(items)
                .build();

        for (int i = 0; i < 24; i++) {
            assertEquals("Item " + i, page.slots().get(i).item().name(),
                    "Content slot " + i + " should hold a content item");
        }
        for (int i = 24; i < Slots.NAV_FIRST; i++) {
            String iconKey = page.slots().get(i).item().icon().key();
            assertEquals("filler", iconKey,
                    "Context strip slot " + i + " should be filler by default");
        }
    }
}
