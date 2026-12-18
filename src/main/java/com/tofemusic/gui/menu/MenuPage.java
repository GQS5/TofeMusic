package com.tofemusic.gui.menu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One rendered screen: a full 54-slot model made of the fixed header, the
 * content grid and the permanent transport bar. Views build pages through the
 * {@link Builder}; the renderer only ever reads the finished page.
 */
public final class MenuPage {

    private final String id;
    private final String parentId;
    private final PageState state;
    private final String breadcrumb;
    private final int page;
    private final int pages;
    private final Map<Integer, MenuSlot> slotMap;
    private final List<MenuSlot> orderedSlots;

    private MenuPage(Builder builder) {
        this.id = builder.id;
        this.parentId = builder.parentId;
        this.state = builder.state;
        this.breadcrumb = builder.breadcrumb == null ? builder.id : builder.breadcrumb;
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
     * non-bar slot (header and content) is preserved exactly. Used to refresh
     * only the bar on live transport changes so the rest of the page stays
     * untouched (and the diff renders only the changed bar slots).
     */
    public MenuPage withBar(BarLayout bar) {
        Builder copy = new Builder(id, parentId)
                .state(state)
                .breadcrumb(breadcrumb)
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
        return MenuSlot.of(slot, new MenuItem(new Icon("empty", false), "", List.of()));
    }

    public static final class Builder {

        private final String id;
        private final String parentId;
        private PageState state = PageState.CONTENT;
        private String breadcrumb;
        private int page = 1;
        private int pages = 1;
        private final Map<Integer, MenuSlot> slots = new HashMap<>();
        private boolean playerBar = true;

        public Builder(String id, String parentId) {
            this.id = id;
            this.parentId = parentId;
        }

        /**
         * Marks an administrator page: it has no personal player bar, so the
         * bar invariant is not enforced. Player pages never call this.
         */
        public Builder withoutPlayerBar() {
            this.playerBar = false;
            return this;
        }

        public Builder state(PageState state) {
            this.state = state;
            return this;
        }

        public Builder breadcrumb(String breadcrumb) {
            this.breadcrumb = breadcrumb;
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
         * Fills the content grid with up to {@link Slots#PAGE_SIZE} cards.
         * Card {@code i} lands in {@link Slots#cardSlot(int)}.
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

        /** A single card in the visual centre of the content grid. */
        public Builder center(MenuItem item) {
            return slot(Slots.centerSlot(), item);
        }

        /** A single clickable card in the visual centre of the content grid. */
        public Builder center(MenuItem item, MenuAction action) {
            return slot(Slots.centerSlot(), item, action);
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

        public Builder back(MenuItem item) {
            slots.put(Slots.BACK, MenuSlot.of(Slots.BACK, item, new MenuAction.Back()));
            return this;
        }

        public Builder back(MenuItem item, MenuAction action) {
            slots.put(Slots.BACK, MenuSlot.of(Slots.BACK, item, action));
            return this;
        }

        public Builder title(MenuItem item) {
            slots.put(Slots.TITLE, MenuSlot.of(Slots.TITLE, item));
            return this;
        }

        public Builder pageIndicator(MenuItem item) {
            slots.put(Slots.PAGE_INDICATOR, MenuSlot.of(Slots.PAGE_INDICATOR, item));
            return this;
        }

        public Builder pageArrows(MenuItem prev, MenuItem next) {
            slots.put(Slots.PAGE_PREV, MenuSlot.of(Slots.PAGE_PREV, prev, new MenuAction.PreviousPage()));
            slots.put(Slots.PAGE_NEXT, MenuSlot.of(Slots.PAGE_NEXT, next, new MenuAction.NextPage()));
            return this;
        }

        /** A header secondary action (slots 1-3). Offset 0 = slot 1. */
        public Builder secondary(int slotOffset, MenuItem item, MenuAction action) {
            int actual = Slots.SECONDARY_FIRST + slotOffset;
            if (actual >= Slots.SECONDARY_FIRST && actual <= Slots.SECONDARY_LAST) {
                slots.put(actual, MenuSlot.of(actual, item, action));
            }
            return this;
        }

        public Builder primary(MenuItem item, MenuAction action) {
            slots.put(Slots.PRIMARY, MenuSlot.of(Slots.PRIMARY, item, action));
            return this;
        }

        /** Fills the permanent player bar from a {@link BarLayout}. */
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
            pageIndicator(indicator);
            return pageArrows(prev, next);
        }

        Map<Integer, MenuSlot> buildSlots() {
            if (playerBar) {
                requireBar();
            }
            for (int i = 0; i < Slots.SIZE; i++) {
                slots.putIfAbsent(i, fillerSlot(i));
            }
            return Map.copyOf(slots);
        }

        /**
         * Locks the permanent player bar: every built page must carry the four
         * centred transport slots so no view can accidentally drop or move one.
         */
        private void requireBar() {
            int[] withAction = {Slots.BAR_REPEAT, Slots.BAR_NOW_PLAYING};
            for (int slot : withAction) {
                MenuSlot entry = slots.get(slot);
                if (entry == null || entry.action() == null) {
                    throw new IllegalStateException("MenuPage '" + id
                            + "' is missing the player bar transport action at slot " + slot);
                }
            }
            for (int slot = Slots.BAR_REPEAT; slot <= Slots.BAR_NEXT; slot++) {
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
