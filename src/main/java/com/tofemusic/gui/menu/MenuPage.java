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

        public Builder content(List<MenuItem> contentItems) {
            if (contentItems == null) {
                return this;
            }
            for (int i = 0; i < contentItems.size() && i < Slots.PAGE_SIZE; i++) {
                int slot = Slots.CONTENT_FIRST + i;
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

        public Builder context(int slotOffset, MenuItem item, MenuAction action) {
            int actual = Slots.CONTEXT_FIRST + slotOffset;
            if (actual >= Slots.CONTEXT_FIRST && actual <= Slots.CONTEXT_LAST) {
                slots.put(actual, MenuSlot.of(actual, item, action));
            }
            return this;
        }

        public Builder back(MenuItem item) {
            slots.put(Slots.BACK, MenuSlot.of(Slots.BACK, item, new MenuAction.Back()));
            return this;
        }

        public Builder primary(MenuItem item, MenuAction action) {
            slots.put(Slots.PRIMARY, MenuSlot.of(Slots.PRIMARY, item, action));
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
            for (int i = 0; i < Slots.SIZE; i++) {
                slots.putIfAbsent(i, fillerSlot(i));
            }
            return Map.copyOf(slots);
        }

        public MenuPage build() {
            return new MenuPage(this);
        }
    }
}
