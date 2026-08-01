package com.tofemusic.gui.menu;

import java.util.ArrayList;
import java.util.List;

public final class Paging {

    private Paging() {
    }

    public static <T> PageSlice<T> slice(List<T> allItems, int requestedPage, int pageSize) {
        int clampedPageSize = Math.max(1, pageSize);
        List<T> safe = allItems == null ? List.of() : List.copyOf(allItems);
        int total = safe.size();
        int pages = Math.max(1, (total + clampedPageSize - 1) / clampedPageSize);
        int page = Math.max(1, Math.min(requestedPage, pages));
        int from = (page - 1) * clampedPageSize;
        int to = Math.min(from + clampedPageSize, total);
        return new PageSlice<>(safe.subList(from, to), page, pages);
    }

    public record PageSlice<T>(List<T> items, int page, int pages) {
    }
}
