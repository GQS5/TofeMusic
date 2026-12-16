package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuPageTest {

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
    void allSlotsHaveItemsWhenBuiltWithFillers() {
        MenuPage page = new MenuPage.Builder("test", null).bar(testBar()).build();
        List<MenuSlot> slots = page.slots();
        assertEquals(Slots.SIZE, slots.size());
        for (MenuSlot slot : slots) {
            assertNotNull(slot.item());
        }
    }

    @Test
    void navBandBackPrimaryHeaderHints() {
        Icon icon = Icon.of("test");
        MenuItem backItem = MenuItem.of(icon, "Back");
        MenuItem primaryItem = MenuItem.of(icon, "Primary");
        MenuItem headerItem = MenuItem.of(icon, "Header");
        MenuItem hintsItem = MenuItem.of(icon, "Hints");

        MenuPage page = new MenuPage.Builder("test", null)
                .back(backItem)
                .primary(primaryItem, new MenuAction.Close())
                .title(headerItem)
                .secondary(0, hintsItem, null)
                .bar(testBar())
                .build();

        List<MenuSlot> slots = page.slots();

        assertEquals(backItem, slots.get(Slots.BACK).item());
        assertInstanceOf(MenuAction.Back.class, slots.get(Slots.BACK).action());

        assertEquals(primaryItem, slots.get(Slots.PRIMARY).item());
        assertInstanceOf(MenuAction.Close.class, slots.get(Slots.PRIMARY).action());

        assertEquals(headerItem, slots.get(Slots.TITLE).item());
        assertNull(slots.get(Slots.TITLE).action());

        assertEquals(hintsItem, slots.get(Slots.SECONDARY_FIRST).item());
        assertNull(slots.get(Slots.SECONDARY_FIRST).action());
    }

    @Test
    void pagingBandPrevIndicatorNext() {
        Icon icon = Icon.of("test");
        MenuItem prev = MenuItem.of(icon, "Prev");
        MenuItem indicator = MenuItem.of(icon, "Page 1/2");
        MenuItem next = MenuItem.of(icon, "Next");

        MenuPage page = new MenuPage.Builder("test", null)
                .paging(prev, indicator, next)
                .bar(testBar())
                .build();

        List<MenuSlot> slots = page.slots();

        assertEquals(prev, slots.get(Slots.PAGE_PREV).item());
        assertInstanceOf(MenuAction.PreviousPage.class, slots.get(Slots.PAGE_PREV).action());

        assertEquals(indicator, slots.get(Slots.PAGE_INDICATOR).item());
        assertNull(slots.get(Slots.PAGE_INDICATOR).action());

        assertEquals(next, slots.get(Slots.PAGE_NEXT).item());
        assertInstanceOf(MenuAction.NextPage.class, slots.get(Slots.PAGE_NEXT).action());
    }

    @Test
    void stateDefaultsToContentPreservesEmpty() {
        MenuPage defaultPage = new MenuPage.Builder("test", null).bar(testBar()).build();
        assertEquals(PageState.CONTENT, defaultPage.state());

        MenuPage emptyPage = new MenuPage.Builder("test", null)
                .state(PageState.EMPTY)
                .bar(testBar())
                .build();
        assertEquals(PageState.EMPTY, emptyPage.state());
    }

    @Test
    void parentIdNullForRootSetForChild() {
        MenuPage root = new MenuPage.Builder("root", null).bar(testBar()).build();
        assertNull(root.parentId());
        assertFalse(root.hasBack());

        MenuPage child = new MenuPage.Builder("child", "parent").bar(testBar()).build();
        assertEquals("parent", child.parentId());
        assertTrue(child.hasBack());
    }

    @Test
    void breadcrumbPreserved() {
        MenuPage page = new MenuPage.Builder("test", null)
                .breadcrumb("My Breadcrumb")
                .bar(testBar())
                .build();
        assertEquals("My Breadcrumb", page.breadcrumb());
    }

    @Test
    void accentPreserved() {
        int accent = 0xFF55FFFF;
        MenuPage page = new MenuPage.Builder("test", null)
                .accent(accent)
                .bar(testBar())
                .build();
        assertEquals(accent, page.accent());
    }

    @Test
    void contentItemsFillCardSlots() {
        Icon icon = Icon.of("test");
        MenuItem item0 = MenuItem.of(icon, "0");
        MenuItem item1 = MenuItem.of(icon, "1");
        MenuItem item2 = MenuItem.of(icon, "2");

        MenuPage page = new MenuPage.Builder("test", null)
                .content(List.of(item0, item1, item2))
                .bar(testBar())
                .build();

        List<MenuSlot> slots = page.slots();
        assertEquals(item0, slots.get(Slots.cardSlot(0)).item());
        assertEquals(item1, slots.get(Slots.cardSlot(1)).item());
        assertEquals(item2, slots.get(Slots.cardSlot(2)).item());
    }

    @Test
    void slotsBeyondContentFilledWithFiller() {
        MenuItem songItem = MenuItem.of(Icon.of("songs"), "Song");
        MenuPage page = new MenuPage.Builder("test", null)
                .content(List.of(songItem))
                .bar(testBar())
                .build();

        List<MenuSlot> slots = page.slots();
        assertEquals(songItem, slots.get(Slots.cardSlot(0)).item());
        MenuSlot filler = slots.get(Slots.cardSlot(1));
        assertEquals("filler", filler.item().icon().key());
        assertEquals("", filler.item().name());
        assertNull(filler.action());
    }

    @Test
    void slotsListIsCachedBetweenCalls() {
        MenuPage page = new MenuPage.Builder("test", null).bar(testBar()).build();
        assertSame(page.slots(), page.slots(),
                "the ordered slot list is materialized once and reused so repeated renders allocate nothing");
    }

    @Test
    void withBarSwapsOnlyThePlayerBar() {
        MenuItem back = MenuItem.of(Icon.of("back"), "Back");
        MenuItem card = MenuItem.of(Icon.of("note"), "Card");
        MenuPage original = new MenuPage.Builder("test", "parent")
                .back(back)
                .content(List.of(card))
                .bar(testBar())
                .build();

        BarLayout live = new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_CLOSE, MenuItem.of(Icon.of("close"), "Close"), new MenuAction.Close()),
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat: All"), new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), new MenuAction.PreviousTrack()),
                MenuSlot.of(Slots.BAR_PLAY, MenuItem.of(Icon.of("pause"), "Pause"), new MenuAction.PlayPause()),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), new MenuAction.NextTrack()),
                MenuSlot.of(Slots.BAR_FAVORITE, MenuItem.of(Icon.of("favorite"), "Favorite"), new MenuAction.FavoriteCurrent()),
                MenuSlot.of(Slots.BAR_SHUFFLE, MenuItem.of(Icon.of("shuffle"), "Shuffle"), new MenuAction.Shuffle()),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Now Playing"), new MenuAction.Open("now-playing")),                MenuSlot.of(Slots.BAR_STATUS, MenuItem.of(Icon.of("status"), "Status"), null)));

        MenuPage refreshed = original.withBar(live);

        assertEquals("test", refreshed.id(), "id is preserved");
        assertEquals("parent", refreshed.parentId(), "parent is preserved");
        assertEquals(original.accent(), refreshed.accent(), "accent is preserved");
        assertEquals(original.breadcrumb(), refreshed.breadcrumb(), "breadcrumb is preserved");
        assertEquals(back, refreshed.slots().get(Slots.BACK).item(), "header back survives the bar swap");
        assertEquals(card, refreshed.slots().get(Slots.cardSlot(0)).item(), "content survives the bar swap");
        assertInstanceOf(MenuAction.PreviousTrack.class, refreshed.actionAt(Slots.BAR_PREV),
                "the live bar wires track navigation");
        assertInstanceOf(MenuAction.NextTrack.class, refreshed.actionAt(Slots.BAR_NEXT));
        assertEquals("pause", refreshed.slots().get(Slots.BAR_PLAY).item().icon().key(),
                "the live bar shows the pause glyph");
        assertInstanceOf(MenuAction.Close.class, refreshed.actionAt(Slots.BAR_CLOSE),
                "the bar close action survives the swap");
    }
}
