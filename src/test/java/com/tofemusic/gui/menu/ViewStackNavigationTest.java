package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewStackNavigationTest {

    @Test
    void backFromRootReturnsToEmptyStack() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        assertEquals(1, stack.depth());
        assertEquals("main", stack.peek());

        stack.pop();
        assertTrue(stack.isEmpty());
        assertNull(stack.peek());
    }

    @Test
    void mainToSettingsBackToMain() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        stack.push("settings");
        assertEquals("settings", stack.peek());
        assertEquals(2, stack.depth());

        stack.pop();
        assertEquals("main", stack.peek());
        assertEquals(1, stack.depth());
    }

    @Test
    void backSequencePreservesLifoOrder() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        stack.push("songs");
        stack.push("playlists");
        assertEquals(3, stack.depth());

        assertEquals("playlists", stack.pop());
        assertEquals("songs", stack.pop());
        assertEquals("main", stack.pop());
        assertTrue(stack.isEmpty());
    }

    @Test
    void homeFromDeepStackRestoresOnlyRoot() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        stack.push("settings");
        stack.push("playlists");
        assertEquals(3, stack.depth());

        stack.home();
        assertEquals(1, stack.depth());
        assertEquals("main", stack.peek());
    }

    @Test
    void homeOnEmptyStackDoesNothing() {
        ViewStack stack = new ViewStack();
        stack.home();
        assertTrue(stack.isEmpty());
    }

    @Test
    void homeOnSingleRootPreservesIt() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        stack.home();
        assertEquals(1, stack.depth());
        assertEquals("main", stack.peek());
    }

    @Test
    void closeClearsEmptyStack() {
        ViewStack stack = new ViewStack();
        stack.clear();
        assertTrue(stack.isEmpty());
        assertEquals(0, stack.depth());
    }

    @Test
    void closeClearsPopulatedStack() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        stack.push("settings");
        stack.clear();
        assertTrue(stack.isEmpty());
        assertEquals(0, stack.depth());
        assertNull(stack.peek());
    }

    @Test
    void popFromEmptyStackReturnsNull() {
        ViewStack stack = new ViewStack();
        assertNull(stack.pop());
        assertTrue(stack.isEmpty());
    }

    @Test
    void popLastElementEmptiesStack() {
        ViewStack stack = new ViewStack();
        stack.push("main");
        assertEquals("main", stack.pop());
        assertTrue(stack.isEmpty());
        assertNull(stack.peek());
        assertNull(stack.pop());
    }
}
