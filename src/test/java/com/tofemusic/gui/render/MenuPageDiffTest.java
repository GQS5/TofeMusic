package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.BarLayout;
import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Partial-refresh decision logic: which slots actually changed between two
 * renders, and when a full re-render is required instead. Pure and headless.
 */
class MenuPageDiffTest {

    @Test
    void identicalPagesChangeNothing() {
        MenuPage page = contentPage("test", List.of("A", "B", "C"));
        assertEquals(List.of(), MenuPageDiff.changedSlots(page, page),
                "re-rendering the identical page rewrites no slots");
    }

    @Test
    void aSingleChangedRowYieldsJustThatSlot() {
        MenuPage before = contentPage("test", List.of("A", "B", "C"));
        MenuPage after = contentPage("test", List.of("A", "X", "C"));
        assertEquals(List.of(Slots.cardSlot(1)), MenuPageDiff.changedSlots(before, after),
                "only the row that changed is rewritten");
    }

    @Test
    void navBandChangesAreReportedIndividually() {
        MenuPage before = navPage("test", 1, 2, "Page 1 of 2");
        MenuPage after = navPage("test", 1, 2, "Page 1 of 3");
        List<Integer> changed = MenuPageDiff.changedSlots(before, after);
        assertFalse(changed.isEmpty(), "nav band differs after the breadcrumb changes");
        assertTrue(changed.contains(Slots.PAGE_INDICATOR), "page indicator slot changes");
        assertTrue(changed.contains(Slots.TITLE), "header slot changes with the breadcrumb");
        assertFalse(changed.contains(Slots.BACK), "back button stays put");
    }

    @Test
    void differentViewRequiresFullRender() {
        MenuPage before = contentPage("test", List.of("A", "B", "C"));
        MenuPage after = contentPage("other", List.of("A", "B", "C"));
        assertFalse(MenuPageDiff.isDiffable(before, after));
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(before, after));
    }

    @Test
    void differentPageRequiresFullRender() {
        MenuPage before = navPage("test", 1, 3, "Page 1 of 3");
        MenuPage after = navPage("test", 2, 3, "Page 1 of 3");
        assertFalse(MenuPageDiff.isDiffable(before, after),
                "paging changes the whole content region");
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(before, after));
    }

    @Test
    void differentPageCountRequiresFullRender() {
        MenuPage before = navPage("test", 1, 3, "Page 1 of 3");
        MenuPage after = navPage("test", 1, 4, "Page 1 of 3");
        assertFalse(MenuPageDiff.isDiffable(before, after));
    }

    @Test
    void nullPreviousRequiresFullRender() {
        MenuPage after = contentPage("test", List.of("A"));
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(null, after),
                "a fresh inventory has no previous page to diff against");
    }

    @Test
    void samePageAcceptsPartialRefresh() {
        MenuPage before = contentPage("test", List.of("A", "B", "C"));
        MenuPage after = contentPage("test", List.of("A", "X", "C"));
        assertTrue(MenuPageDiff.isDiffable(before, after));
    }

    @Test
    void aBarOnlyRefreshReportsOnlyTheBar() {
        MenuPage before = contentPage("test", List.of("A", "B", "C"));
        MenuPage after = before.withBar(new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat: On"),
                        new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), null),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Playing"),
                        new MenuAction.Open("now-playing")),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), null))));

        for (int slot : MenuPageDiff.changedSlots(before, after)) {
            assertTrue(slot >= Slots.BAR_FIRST && slot <= Slots.BAR_LAST, "bar-only change: " + slot);
        }
    }

    private static MenuPage contentPage(String id, List<String> rows) {
        return new MenuPage.Builder(id, "parent")
                .content(rows.stream().map(MenuPageDiffTest::row).toList())
                .bar(testBar())
                .build();
    }

    private static MenuPage navPage(String id, int page, int pages, String breadcrumb) {
        return new MenuPage.Builder(id, "parent")
                .page(page)
                .pages(pages)
                .breadcrumb(breadcrumb)
                .back(row("Back"))
                .paging(row("Prev"), row(breadcrumb), row("Next"))
                .title(row(breadcrumb))
                .bar(testBar())
                .build();
    }

    private static MenuItem row(String name) {
        return MenuItem.of(Icon.of("note"), name);
    }

    private static BarLayout testBar() {
        return new BarLayout(List.of(
                MenuSlot.of(Slots.BAR_REPEAT, MenuItem.of(Icon.of("repeat"), "Repeat"),
                        new MenuAction.Repeat()),
                MenuSlot.of(Slots.BAR_PREV, MenuItem.of(Icon.of("prev"), "Prev"), null),
                MenuSlot.of(Slots.BAR_NOW_PLAYING, MenuItem.of(Icon.of("now-playing"), "Now Playing"),
                        new MenuAction.Open("now-playing")),
                MenuSlot.of(Slots.BAR_NEXT, MenuItem.of(Icon.of("next"), "Next"), null)));
    }

    private static List<Integer> fullSlots() {
        java.util.ArrayList<Integer> all = new java.util.ArrayList<>();
        for (int i = 0; i < Slots.SIZE; i++) {
            all.add(i);
        }
        return all;
    }
}
