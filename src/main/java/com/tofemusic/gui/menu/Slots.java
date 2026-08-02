package com.tofemusic.gui.menu;

public final class Slots {

    private Slots() {
    }

    public static final int SIZE = 54;
    public static final int ROWS = 6;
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

    // Content (rows 2-4: slots 9-35). Song cards occupy the middle 7 columns
    // of each 9-wide row; the first and last column of every row are gutters.
    public static final int CONTENT_FIRST = 9;
    public static final int CONTENT_LAST = 35;
    public static final int CONTENT_ROWS = 3;
    public static final int CONTENT_COLUMNS = 7;

    // Context (row 5: slots 36-44). Dynamic per screen; never reserved content.
    public static final int CONTEXT_FIRST = 36;
    public static final int CONTEXT_LAST = 44;

    // Player bar (row 6: slots 45-53). RESERVED - never moves, never relocates.
    public static final int BAR_FIRST = 45;
    public static final int BAR_CLOSE = 45;
    public static final int BAR_REPEAT = 46;
    public static final int BAR_PREV = 47;
    public static final int BAR_PLAY = 48;
    public static final int BAR_NEXT = 49;
    public static final int BAR_FAVORITE = 50;
    public static final int BAR_SHUFFLE = 51;
    public static final int BAR_STATUS = 52;
    public static final int BAR_LAST = 52;

    public static final int PAGE_SIZE = 21;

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
     * The inventory slot of the {@code index}-th card of the 7x3 content grid
     * (rows 2-4, middle 7 columns). Out-of-range indices clamp into the grid.
     */
    public static int cardSlot(int index) {
        int clamped = Math.max(0, Math.min(index, PAGE_SIZE - 1));
        int row = clamped / CONTENT_COLUMNS;
        int column = clamped % CONTENT_COLUMNS;
        return CONTENT_FIRST + row * COLUMNS + 1 + column;
    }
}
