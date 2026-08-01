package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.gui.menu.MenuPage;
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

    private static final int ACCENT = 0xFF55FFFF;

    @Test
    void identicalPagesChangeNothing() {
        MenuPage page = contentPage("test", ACCENT, List.of("A", "B", "C"));
        assertEquals(List.of(), MenuPageDiff.changedSlots(page, page),
                "re-rendering the identical page rewrites no slots");
    }

    @Test
    void aSingleChangedRowYieldsJustThatSlot() {
        MenuPage before = contentPage("test", ACCENT, List.of("A", "B", "C"));
        MenuPage after = contentPage("test", ACCENT, List.of("A", "X", "C"));
        assertEquals(List.of(1), MenuPageDiff.changedSlots(before, after),
                "only the row that changed is rewritten");
    }

    @Test
    void navBandChangesAreReportedIndividually() {
        MenuPage before = navPage("test", ACCENT, 1, 2, "Page 1 of 2");
        MenuPage after = navPage("test", ACCENT, 1, 2, "Page 1 of 3");
        List<Integer> changed = MenuPageDiff.changedSlots(before, after);
        assertFalse(changed.isEmpty(), "nav band differs after the breadcrumb changes");
        assertTrue(changed.contains(Slots.PAGE_INDICATOR), "page indicator slot changes");
        assertTrue(changed.contains(Slots.HEADER), "header slot changes with the breadcrumb");
        assertFalse(changed.contains(Slots.BACK), "back button stays put");
    }

    @Test
    void differentAccentRequiresFullRender() {
        MenuPage before = contentPage("test", ACCENT, List.of("A", "B", "C"));
        MenuPage after = contentPage("test", 0xFF55FF55, List.of("A", "B", "C"));
        assertFalse(MenuPageDiff.isDiffable(before, after),
                "accent changes the filler material, so the whole page is re-rendered");
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(before, after));
    }

    @Test
    void differentViewRequiresFullRender() {
        MenuPage before = contentPage("test", ACCENT, List.of("A", "B", "C"));
        MenuPage after = contentPage("other", ACCENT, List.of("A", "B", "C"));
        assertFalse(MenuPageDiff.isDiffable(before, after));
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(before, after));
    }

    @Test
    void differentPageRequiresFullRender() {
        MenuPage before = navPage("test", ACCENT, 1, 3, "Page 1 of 3");
        MenuPage after = navPage("test", ACCENT, 2, 3, "Page 1 of 3");
        assertFalse(MenuPageDiff.isDiffable(before, after),
                "paging changes the whole content region");
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(before, after));
    }

    @Test
    void nullPreviousRequiresFullRender() {
        MenuPage after = contentPage("test", ACCENT, List.of("A"));
        assertEquals(fullSlots(), MenuPageDiff.changedSlots(null, after),
                "a fresh inventory has no previous page to diff against");
    }

    @Test
    void samePageAcceptsPartialRefresh() {
        MenuPage before = contentPage("test", ACCENT, List.of("A", "B", "C"));
        MenuPage after = contentPage("test", ACCENT, List.of("A", "X", "C"));
        assertTrue(MenuPageDiff.isDiffable(before, after));
    }

    private static MenuPage contentPage(String id, int accent, List<String> rows) {
        return new MenuPage.Builder(id, "parent")
                .accent(accent)
                .content(rows.stream().map(MenuPageDiffTest::row).toList())
                .build();
    }

    private static MenuPage navPage(String id, int accent, int page, int pages, String breadcrumb) {
        return new MenuPage.Builder(id, "parent")
                .accent(accent)
                .page(page)
                .pages(pages)
                .breadcrumb(breadcrumb)
                .back(row("Back"))
                .paging(row("Prev"), row(breadcrumb), row("Next"))
                .header(row(breadcrumb))
                .build();
    }

    private static MenuItem row(String name) {
        return MenuItem.of(Icon.of("note"), name);
    }

    private static List<Integer> fullSlots() {
        java.util.ArrayList<Integer> all = new java.util.ArrayList<>();
        for (int i = 0; i < Slots.SIZE; i++) {
            all.add(i);
        }
        return all;
    }
}
