package com.tofemusic.gui.menu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MenuPage {

    private final String id;
    private final String parentId;
    private final PageState state;
    private final String breadcrumb;
    private final int accent;
    private final int page;
    private final int pages;
    private final Map<Integer, MenuSlot> slotMap;
    private final List<MenuSlot> orderedSlots;

    private MenuPage(Builder builder) {
        this.id = builder.id;
        this.parentId = builder.parentId;
        this.state = builder.state;
        this.breadcrumb = builder.breadcrumb == null ? builder.id : builder.breadcrumb;
        this.accent = builder.accent;
        this.page = builder.page;
        this.pages = Math.max(1, builder.pages);
        this.slotMap = builder.buildSlots();
        this.orderedSlots = buildOrderedSlots();
    }

    public String id() {
        return id;
    }

    public String parentId() {
        return parentId;
    }

    public PageState state() {
        return state;
    }

    public String breadcrumb() {
        return breadcrumb;
    }

    public int accent() {
        return accent;
    }

    public int page() {
        return page;
    }

    public int pages() {
        return pages;
    }

    public boolean hasBack() {
        return parentId != null;
    }

    public List<MenuSlot> slots() {
        return orderedSlots;
    }

    public MenuAction actionAt(int slot) {
        MenuSlot entry = slotMap.get(slot);
        return entry != null ? entry.action() : null;
    }

    private List<MenuSlot> buildOrderedSlots() {
        List<MenuSlot> ordered = new ArrayList<>(Slots.SIZE);
        for (int i = 0; i < Slots.SIZE; i++) {
            MenuSlot entry = slotMap.get(i);
            ordered.add(entry != null ? entry : fillerSlot(i));
        }
        return List.copyOf(ordered);
    }

    /**
     * A copy of this page with the player bar rebuilt from {@code bar}; every
     * non-bar slot (header, content, context) is preserved exactly. Used to
     * refresh only the bar on live transport changes so the rest of the page
     * stays untouched (and the diff renders only the changed bar slots).
     */
    public MenuPage withBar(BarLayout bar) {
        Builder copy = new Builder(id, parentId)
                .state(state)
                .breadcrumb(breadcrumb)
                .accent(accent)
                .page(page)
                .pages(pages);
        for (MenuSlot entry : orderedSlots) {
            if (entry.slot() >= Slots.BAR_FIRST && entry.slot() <= Slots.BAR_LAST) {
                continue;
            }
            copy.slot(entry.slot(), entry.item(), entry.action());
        }
        return copy.bar(bar).build();
    }

    private static MenuSlot fillerSlot(int slot) {
        return MenuSlot.of(slot, new MenuItem(new Icon("filler", false), "", List.of()));
    }

    public static final class Builder {

        private final String id;
        private final String parentId;
        private PageState state = PageState.CONTENT;
        private String breadcrumb;
        private int accent;
        private int page = 1;
        private int pages = 1;
        private final Map<Integer, MenuSlot> slots = new HashMap<>();

        public Builder(String id, String parentId) {
            this.id = id;
            this.parentId = parentId;
        }

        public Builder state(PageState state) {
            this.state = state;
            return this;
        }

        public Builder breadcrumb(String breadcrumb) {
            this.breadcrumb = breadcrumb;
            return this;
        }

        public Builder accent(int accent) {
            this.accent = accent;
            return this;
        }

        public Builder page(int page) {
            this.page = page;
            return this;
        }

        public Builder pages(int pages) {
            this.pages = pages;
            return this;
        }

        /**
         * Fills the 7x3 content window (rows 2-4, middle 7 columns) with up to
         * {@link Slots#PAGE_SIZE} cards. Card {@code i} lands in
         * {@link Slots#cardSlot(int)}; the gutter columns stay frame.
         */
        public Builder content(List<MenuItem> contentItems) {
            if (contentItems == null) {
                return this;
            }
            for (int i = 0; i < contentItems.size() && i < Slots.PAGE_SIZE; i++) {
                int slot = Slots.cardSlot(i);
                slots.put(slot, MenuSlot.of(slot, contentItems.get(i)));
            }
            return this;
        }

        public Builder slot(int slot, MenuItem item) {
            if (slot >= 0 && slot < Slots.SIZE) {
                slots.put(slot, MenuSlot.of(slot, item));
            }
            return this;
        }

        public Builder slot(int slot, MenuItem item, MenuAction action) {
            if (slot >= 0 && slot < Slots.SIZE) {
                slots.put(slot, MenuSlot.of(slot, item, action));
            }
            return this;
        }

        /** A dynamic context-row control (row 5). Offset 0 = slot 36. */
        public Builder context(int slotOffset, MenuItem item, MenuAction action) {
            int actual = Slots.CONTEXT_FIRST + slotOffset;
            if (actual >= Slots.CONTEXT_FIRST && actual <= Slots.CONTEXT_LAST) {
                slots.put(actual, MenuSlot.of(actual, item, action));
            }
            return this;
        }

        /** A display-only context-row item (row 5). Offset 0 = slot 36. */
        public Builder context(int slotOffset, MenuItem item) {
            return context(slotOffset, item, null);
        }

        /** Fills the dynamic context row (36-44) with display-only items. */
        public Builder contextRow(List<MenuItem> items) {
            if (items == null) {
                return this;
            }
            for (int i = 0; i < items.size() && Slots.CONTEXT_FIRST + i <= Slots.CONTEXT_LAST; i++) {
                context(i, items.get(i));
            }
            return this;
        }

        public Builder back(MenuItem item) {
            slots.put(Slots.BACK, MenuSlot.of(Slots.BACK, item, new MenuAction.Back()));
            return this;
        }

        public Builder breadcrumb(MenuItem item) {
            slots.put(Slots.BREADCRUMB, MenuSlot.of(Slots.BREADCRUMB, item));
            return this;
        }

        public Builder currentPage(MenuItem item) {
            slots.put(Slots.CURRENT_PAGE, MenuSlot.of(Slots.CURRENT_PAGE, item));
            return this;
        }

        public Builder pageArrows(MenuItem prev, MenuItem next) {
            slots.put(Slots.PAGE_PREV, MenuSlot.of(Slots.PAGE_PREV, prev, new MenuAction.PreviousPage()));
            slots.put(Slots.PAGE_NEXT, MenuSlot.of(Slots.PAGE_NEXT, next, new MenuAction.NextPage()));
            return this;
        }

        /** A header left-cluster control (slots 1-3). Offset 0 = slot 1. */
        public Builder headerContext(int slotOffset, MenuItem item, MenuAction action) {
            int actual = Slots.HEADER_CONTEXT_FIRST + slotOffset;
            if (actual >= Slots.HEADER_CONTEXT_FIRST && actual <= Slots.HEADER_CONTEXT_LAST) {
                slots.put(actual, MenuSlot.of(actual, item, action));
            }
            return this;
        }

        public Builder primary(MenuItem item, MenuAction action) {
            slots.put(Slots.PRIMARY, MenuSlot.of(Slots.PRIMARY, item, action));
            return this;
        }

        /** Fills the permanent player bar (45-52) from a {@link BarLayout}. */
        public Builder bar(BarLayout bar) {
            if (bar == null) {
                return this;
            }
            for (MenuSlot entry : bar.slots()) {
                if (entry.slot() >= Slots.BAR_FIRST && entry.slot() <= Slots.BAR_LAST) {
                    slots.put(entry.slot(), entry);
                }
            }
            return this;
        }

        public Builder paging(MenuItem prev, MenuItem indicator, MenuItem next) {
            slots.put(Slots.PREV, MenuSlot.of(Slots.PREV, prev, new MenuAction.PreviousPage()));
            slots.put(Slots.PAGE_INDICATOR, MenuSlot.of(Slots.PAGE_INDICATOR, indicator));
            slots.put(Slots.NEXT, MenuSlot.of(Slots.NEXT, next, new MenuAction.NextPage()));
            return this;
        }

        public Builder header(MenuItem item) {
            slots.put(Slots.HEADER, MenuSlot.of(Slots.HEADER, item));
            return this;
        }

        public Builder hints(MenuItem item) {
            slots.put(Slots.HINTS, MenuSlot.of(Slots.HINTS, item));
            return this;
        }

        Map<Integer, MenuSlot> buildSlots() {
            requireBar();
            for (int i = 0; i < Slots.SIZE; i++) {
                slots.putIfAbsent(i, fillerSlot(i));
            }
            return Map.copyOf(slots);
        }

        /**
         * Locks the permanent player bar: every built page must carry the
         * transport actions on slots 45-51 so no view can accidentally drop it.
         */
        private void requireBar() {
            int[] barActions = {Slots.BAR_CLOSE, Slots.BAR_REPEAT, Slots.BAR_PLAY,
                    Slots.BAR_SHUFFLE};
            for (int slot : barActions) {
                MenuSlot entry = slots.get(slot);
                if (entry == null || entry.action() == null) {
                    throw new IllegalStateException("MenuPage '" + id
                            + "' is missing the player bar transport action at slot " + slot);
                }
            }
            for (int slot : new int[]{Slots.BAR_PREV, Slots.BAR_NEXT, Slots.BAR_FAVORITE}) {
                if (!slots.containsKey(slot)) {
                    throw new IllegalStateException("MenuPage '" + id
                            + "' is missing the player bar slot " + slot);
                }
            }
        }

        public MenuPage build() {
            return new MenuPage(this);
        }
    }
}
