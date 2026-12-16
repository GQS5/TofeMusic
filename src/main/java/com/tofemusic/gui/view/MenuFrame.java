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

import java.util.ArrayList;
import java.util.List;

/**
 * The shared frame every view renders into: header furniture (title, page
 * band), the permanent transport bar and the standard loading/empty/error
 * layouts. Views only supply their own content and verbs, which is what keeps
 * all screens looking and behaving the same.
 */
final class MenuFrame {

    private MenuFrame() {
    }

    /** A page pre-wired with the accent and the permanent player bar. */
    static MenuPage.Builder page(Messages messages, ViewRequest request, String id, String parentId) {
        return new MenuPage.Builder(id, parentId)
                .accent(request.accentArgb())
                .bar(TransportBar.build(messages, request.transport()));
    }

    /** A page with its header title item already in place. */
    static MenuPage.Builder titled(Messages messages, ViewRequest request, String id, String parentId,
                                   String title) {
        return page(messages, request, id, parentId)
                .breadcrumb(title)
                .title(MenuItem.of(Icon.of(IconRegistry.BREADCRUMB), title));
    }

    static MenuItem backItem(Messages messages) {
        return new MenuItem(Icon.of(IconRegistry.BACK), messages.format("gui.nav.back"),
                List.of(messages.format("gui.nav.back.lore")));
    }

    static MenuItem cancelItem(Messages messages) {
        return new MenuItem(Icon.of(IconRegistry.CANCEL), messages.format("gui.confirm.cancel"),
                List.of(messages.format("gui.confirm.cancel.lore")));
    }

    static MenuItem prevItem(Messages messages) {
        return MenuItem.of(Icon.of(IconRegistry.PREV), messages.format("gui.nav.prev-page"));
    }

    static MenuItem nextItem(Messages messages) {
        return MenuItem.of(Icon.of(IconRegistry.NEXT), messages.format("gui.nav.next-page"));
    }

    static MenuItem pageItem(Messages messages, int page, int pages) {
        return MenuItem.of(Icon.of(IconRegistry.PAGE),
                messages.format("gui.nav.page", "page", String.valueOf(page), "pages", String.valueOf(pages)));
    }

    /** Page bounds plus the page band; the band appears only when there is more than one page. */
    static void paging(MenuPage.Builder builder, Messages messages, int page, int pages) {
        builder.page(page).pages(pages);
        if (pages > 1) {
            builder.pageIndicator(pageItem(messages, page, pages))
                    .pageArrows(prevItem(messages), nextItem(messages));
        }
    }

    /**
     * The standard single-card state page: one centred card, a back control and
     * an optional primary verb (retry, clear, …).
     */
    static MenuPage state(Messages messages, ViewRequest request, String id, String parentId,
                          PageState state, String title, MenuItem center,
                          MenuItem back, MenuAction backAction,
                          MenuItem primary, MenuAction primaryAction) {
        MenuPage.Builder builder = titled(messages, request, id, parentId, title)
                .state(state)
                .center(center)
                .back(back, backAction);
        if (primary != null && primaryAction != null) {
            builder.primary(primary, primaryAction);
        }
        return builder.build();
    }

    /**
     * The content-grid indices for {@code count} cards laid out in centred
     * rows of at most {@code columns}, vertically centred in the grid. Used by
     * hub screens so a permission-filtered card list never leaves a hole.
     */
    static List<Integer> centeredGrid(int count, int columns) {
        int cols = Math.max(1, Math.min(columns, Slots.CONTENT_COLUMNS));
        int rows = Math.max(1, (count + cols - 1) / cols);
        int startRow = Math.max(0, (Slots.CONTENT_ROWS - rows) / 2);
        List<Integer> indices = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int rowOffset = i / cols;
            int inRow = Math.min(cols, count - rowOffset * cols);
            int startCol = (Slots.CONTENT_COLUMNS - inRow) / 2;
            int row = Math.min(Slots.CONTENT_ROWS - 1, startRow + rowOffset);
            indices.add(row * Slots.CONTENT_COLUMNS + startCol + i % cols);
        }
        return indices;
    }

    /** The standard "loading" card. */
    static MenuItem loadingCard(Messages messages, String loreKey) {
        return new MenuItem(Icon.of(IconRegistry.NOTE), messages.format("gui.loading"),
                List.of(messages.format(loreKey)));
    }

    /** The standard "something failed" card with the reason in its lore. */
    static MenuItem errorCard(Messages messages, String titleKey, String reason) {
        return new MenuItem(Icon.of(IconRegistry.CLOSE), messages.format(titleKey),
                List.of(messages.format("gui.songs.error.lore", "reason", reason)));
    }

    static MenuItem retryItem(Messages messages) {
        return MenuItem.of(Icon.of(IconRegistry.REFRESH), messages.format("gui.error.retry"));
    }
}
