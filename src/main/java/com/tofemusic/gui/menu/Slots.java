package com.tofemusic.gui.menu;

/**
 * The single 54-slot menu geometry shared by every screen.
 *
 * <pre>
 * row 0  [back] [sec] [sec] [sec] [title] [page] [verb] [ &lt; ] [ &gt; ]
 * row 1  [                              content                            ]
 * row 2  [                              content                            ]
 * row 3  [                              content                            ]
 * row 4  [                              content                            ]
 * row 5  [close] [repeat] [prev] [play] [next] [fav] [shuffle] [now] [status]
 * </pre>
 *
 * The header and the transport bar are fixed furniture: a screen only fills
 * the content grid (and optionally the header verbs). Nothing else in the
 * plugin may invent its own slot numbers.
 */
public final class Slots {

    private Slots() {
    }

    public static final int SIZE = 54;
    public static final int ROWS = 6;
    public static final int COLUMNS = 9;

    // ---- Header (row 0) ------------------------------------------------
    public static final int BACK = 0;
    public static final int SECONDARY_FIRST = 1;
    public static final int SECONDARY_LAST = 3;
    public static final int TITLE = 4;
    public static final int PAGE_INDICATOR = 5;
    public static final int PRIMARY = 6;
    public static final int PAGE_PREV = 7;
    public static final int PAGE_NEXT = 8;

    // ---- Content grid (rows 1-4) ---------------------------------------
    public static final int CONTENT_FIRST = 9;
    public static final int CONTENT_LAST = 44;
    public static final int CONTENT_ROWS = 4;
    public static final int CONTENT_COLUMNS = 9;
    public static final int PAGE_SIZE = CONTENT_ROWS * CONTENT_COLUMNS;

    // ---- Player bar (row 5) --------------------------------------------
    public static final int BAR_FIRST = 45;
    public static final int BAR_CLOSE = 45;
    public static final int BAR_REPEAT = 46;
    public static final int BAR_PREV = 47;
    public static final int BAR_PLAY = 48;
    public static final int BAR_NEXT = 49;
    public static final int BAR_FAVORITE = 50;
    public static final int BAR_SHUFFLE = 51;
    public static final int BAR_NOW_PLAYING = 52;
    public static final int BAR_STATUS = 53;
    public static final int BAR_LAST = 53;

    /**
     * The inventory slot of the {@code index}-th card of the 9x4 content grid.
     * Out-of-range indices clamp into the grid.
     */
    public static int cardSlot(int index) {
        int clamped = Math.max(0, Math.min(index, PAGE_SIZE - 1));
        int row = clamped / CONTENT_COLUMNS;
        int column = clamped % CONTENT_COLUMNS;
        return CONTENT_FIRST + row * COLUMNS + column;
    }

    /** The visual centre of the content grid, used by single-card states. */
    public static int centerSlot() {
        return CONTENT_FIRST + CONTENT_COLUMNS + 4;
    }

    /**
     * Clamps a page size to a whole number of content rows so a page never
     * leaves a ragged half-row. Values below one row become one row.
     */
    public static int normalizePageSize(int pageSize) {
        int clamped = Math.max(COLUMNS, Math.min(pageSize, PAGE_SIZE));
        return clamped - (clamped % COLUMNS);
    }
}
