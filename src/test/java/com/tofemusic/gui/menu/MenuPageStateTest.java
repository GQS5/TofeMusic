package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuPageStateTest {

    /** A minimal player bar satisfying the Builder's {@code requireBar()} lock. */
    private static BarLayout testBar() {
        return new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_CLOSE, MenuItem.of(Icon.of("close"), "Close"), new MenuAction.Close()),
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat"), new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), null),
                MenuSlot.of(Slots.BAR_PLAY, MenuItem.of(Icon.of("play"), "Play"), new MenuAction.PlayPause()),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), null),
                MenuSlot.of(Slots.BAR_FAVORITE, MenuItem.of(Icon.of("favorite"), "Favorite"), null),
                MenuSlot.of(Slots.BAR_SHUFFLE, MenuItem.of(Icon.of("shuffle"), "Shuffle"), new MenuAction.Shuffle()),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Now Playing"), new MenuAction.Open("now-playing")),                MenuSlot.of(Slots.BAR_STATUS, MenuItem.of(Icon.of("status"), "Status"), null)));
    }

    @Test
    void contentStateHasMetadataInSlots() {
        MenuPage page = new MenuPage.Builder("content-test", "parent")
                .state(PageState.CONTENT)
                .breadcrumb("Browse")
                .accent(0xFF55FFFF)
                .content(List.of(MenuItem.of(Icon.of("songs"), "Item A")))
                .back(MenuItem.of(Icon.of("back"), "Back"))
                .primary(MenuItem.of(Icon.of("close"), "Close"), new MenuAction.Close())
                .bar(testBar())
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
                .title(MenuItem.of(Icon.of("header"), "Please Wait"))
                .bar(testBar())
                .build();

        assertEquals(PageState.LOADING, page.state());
        assertEquals("Loading...", page.breadcrumb());

        MenuSlot headerSlot = page.slots().get(Slots.TITLE);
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
                .bar(testBar())
                .build();

        assertEquals(PageState.EMPTY, page.state());
        assertEquals("Empty", page.breadcrumb());
        assertTrue(page.hasBack());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertNotNull(backSlot.action());
        assertTrue(backSlot.action() instanceof MenuAction.Back);

        String firstName = page.slots().get(Slots.cardSlot(0)).item().name();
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
                .bar(testBar())
                .build();

        assertEquals(PageState.ERROR, page.state());
        assertEquals("Error", page.breadcrumb());

        assertEquals("Load failed: timeout", page.slots().get(Slots.cardSlot(0)).item().name());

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
                .bar(testBar())
                .build();

        assertEquals(PageState.CONFIRM, page.state());
        assertEquals("Confirm", page.breadcrumb());

        assertEquals("Delete \"MyList\"?", page.slots().get(Slots.cardSlot(0)).item().name());

        MenuSlot backSlot = page.slots().get(Slots.BACK);
        assertTrue(backSlot.action() instanceof MenuAction.Back);
        assertEquals("Cancel", backSlot.item().name());

        MenuSlot primarySlot = page.slots().get(Slots.PRIMARY);
        assertTrue(primarySlot.action() instanceof MenuAction.Close);
        assertEquals("Confirm", primarySlot.item().name());
    }

    @Test
    void allStatesContainTheFullGridOfSlots() {
        for (PageState state : PageState.values()) {
            MenuPage page = new MenuPage.Builder("state-test", "parent")
                    .state(state)
                    .bar(testBar())
                    .build();
            assertEquals(Slots.SIZE, page.slots().size(),
                    "PageState " + state + " should produce " + Slots.SIZE + " slots");
        }
    }

    @Test
    void contentStateFillsTheSevenByThreeCardGrid() {
        List<MenuItem> items = new ArrayList<>();
        for (int i = 0; i < Slots.PAGE_SIZE + 5; i++) {
            items.add(MenuItem.of(Icon.of("songs"), "Item " + i));
        }

        MenuPage page = new MenuPage.Builder("boundary-test", null)
                .state(PageState.CONTENT)
                .content(items)
                .bar(testBar())
                .build();

        for (int i = 0; i < Slots.PAGE_SIZE; i++) {
            assertEquals("Item " + i, page.slots().get(Slots.cardSlot(i)).item().name(),
                    "Content card " + i + " should hold a content item");
        }
        assertEquals("filler", page.slots().get(Slots.TITLE).item().icon().key(),
                "an unset header title stays filler");
    }

    @Test
    void barRequirementIsEnforced() {
        try {
            new MenuPage.Builder("no-bar", "parent")
                    .state(PageState.CONTENT)
                    .build();
            throw new AssertionError("Expected IllegalStateException for a page without a player bar");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("player bar"));
        }
    }
}
