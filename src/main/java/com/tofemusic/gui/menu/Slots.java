package com.tofemusic.gui.menu;

public final class Slots {

    private Slots() {
    }

    public static final int SIZE = 36;
    public static final int ROWS = 4;
    public static final int COLUMNS = 9;

    // Header (row 1: slots 0-8)
    public static final int BACK = 0;
    public static final int HEADER_CONTEXT_FIRST = 1;
    public static final int HEADER_CONTEXT_LAST = 3;
    public static final int BREADCRUMB = 4;
    public static final int CURRENT_PAGE = 5;
    public static final int PRIMARY = 6;
    public static final int PAGE_PREV = 7;
    public static final int PAGE_NEXT = 8;

    // Content (rows 2-3: slots 9-20). Row 3 also leaves room for context.
    public static final int CONTENT_FIRST = 9;
    public static final int CONTENT_LAST = 20;
    public static final int CONTENT_ROWS = 2;
    public static final int CONTENT_COLUMNS = 9;

    // Context strip (row 3, slots 21-26).
    public static final int CONTEXT_FIRST = 21;
    public static final int CONTEXT_LAST = 26;

    // Player bar (row 4: slots 27-34). RESERVED - never moves, never relocates.
    public static final int BAR_FIRST = 27;
    public static final int BAR_CLOSE = 27;
    public static final int BAR_REPEAT = 28;
    public static final int BAR_PREV = 29;
    public static final int BAR_PLAY = 30;
    public static final int BAR_NEXT = 31;
    public static final int BAR_FAVORITE = 32;
    public static final int BAR_SHUFFLE = 33;
    public static final int BAR_STATUS = 34;
    public static final int BAR_LAST = 34;

    public static final int PAGE_SIZE = 12;

    // ---- Legacy aliases (kept during the v0.5.0 -> 0.6.0 migration) ----
    @Deprecated
    public static final int HEADER = BREADCRUMB;
    @Deprecated
    public static final int PREV = PAGE_PREV;
    @Deprecated
    public static final int PAGE_INDICATOR = CURRENT_PAGE;
    @Deprecated
    public static final int NEXT = PAGE_NEXT;
    @Deprecated
    public static final int HINTS = CONTEXT_FIRST;

    /**
     * The inventory slot of the {@code index}-th card of the 9x2 content grid
     * (rows 2-3). Out-of-range indices clamp into the grid.
     */
    public static int cardSlot(int index) {
        int clamped = Math.max(0, Math.min(index, PAGE_SIZE - 1));
        int row = clamped / CONTENT_COLUMNS;
        int column = clamped % CONTENT_COLUMNS;
        return CONTENT_FIRST + row * COLUMNS + column;
    }
}
