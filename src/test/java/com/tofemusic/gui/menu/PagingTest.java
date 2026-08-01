package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PagingTest {

    @Test
    void emptyListPageOneNoItems() {
        Paging.PageSlice<String> slice = Paging.slice(List.of(), 1, 24);
        assertEquals(1, slice.page());
        assertEquals(1, slice.pages());
        assertTrue(slice.items().isEmpty());
    }

    @Test
    void emptyListRequestAnyPage() {
        Paging.PageSlice<String> slice = Paging.slice(List.of(), 5, 24);
        assertEquals(1, slice.page());
        assertEquals(1, slice.pages());
        assertTrue(slice.items().isEmpty());
    }

    @Test
    void twentyFourItemsFitInOnePage() {
        List<String> items = listOfSize(24);
        Paging.PageSlice<String> slice = Paging.slice(items, 1, 24);
        assertEquals(1, slice.page());
        assertEquals(1, slice.pages());
        assertEquals(24, slice.items().size());
        assertEquals(items, slice.items());
    }

    @Test
    void twentyFiveItemsSpansTwoPages() {
        List<String> items = listOfSize(25);
        Paging.PageSlice<String> slice = Paging.slice(items, 1, 24);
        assertEquals(1, slice.page());
        assertEquals(2, slice.pages());
        assertEquals(24, slice.items().size());

        Paging.PageSlice<String> page2 = Paging.slice(items, 2, 24);
        assertEquals(2, page2.page());
        assertEquals(2, page2.pages());
        assertEquals(1, page2.items().size());
    }

    @Test
    void requestPageZeroClampsToOne() {
        List<String> items = listOfSize(50);
        Paging.PageSlice<String> slice = Paging.slice(items, 0, 24);
        assertEquals(1, slice.page());
    }

    @Test
    void requestPageBeyondTotalClampsDown() {
        List<String> items = listOfSize(50);
        Paging.PageSlice<String> slice = Paging.slice(items, 5, 24);
        assertEquals(3, slice.page());
    }

    @Test
    void requestNegativePageClampsToOne() {
        List<String> items = listOfSize(50);
        Paging.PageSlice<String> slice = Paging.slice(items, -3, 24);
        assertEquals(1, slice.page());
    }

    @Test
    void pageSizeOfOneWorks() {
        List<String> items = listOfSize(5);
        Paging.PageSlice<String> slice = Paging.slice(items, 3, 1);
        assertEquals(3, slice.page());
        assertEquals(5, slice.pages());
        assertEquals(1, slice.items().size());
        assertEquals("2", slice.items().getFirst());
    }

    @Test
    void nullListTreatedAsEmpty() {
        Paging.PageSlice<String> slice = Paging.slice(null, 1, 24);
        assertEquals(1, slice.page());
        assertEquals(1, slice.pages());
        assertTrue(slice.items().isEmpty());
    }

    private static List<String> listOfSize(int size) {
        return IntStream.range(0, size)
                .mapToObj(String::valueOf)
                .toList();
    }
}
