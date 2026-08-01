package com.tofemusic.gui.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewStackTest {

    @Test
    void pushPeekPopRoundTrip() {
        ViewStack stack = new ViewStack();
        assertTrue(stack.push("a"));
        assertEquals("a", stack.peek());
        assertEquals("a", stack.pop());
        assertNull(stack.peek());
    }

    @Test
    void depthReturnsCorrectCount() {
        ViewStack stack = new ViewStack();
        assertEquals(0, stack.depth());
        stack.push("a");
        assertEquals(1, stack.depth());
        stack.push("b");
        assertEquals(2, stack.depth());
        stack.pop();
        assertEquals(1, stack.depth());
    }

    @Test
    void pushBeyondMaxDepthReturnsFalse() {
        ViewStack stack = new ViewStack();
        for (int i = 0; i < ViewStack.MAX_DEPTH; i++) {
            assertTrue(stack.push(String.valueOf(i)));
        }
        assertEquals(ViewStack.MAX_DEPTH, stack.depth());
        assertFalse(stack.push("13th"));
        assertEquals(ViewStack.MAX_DEPTH, stack.depth());
    }

    @Test
    void homeClearsAllButRoot() {
        ViewStack stack = new ViewStack();
        stack.push("a");
        stack.push("b");
        stack.push("c");
        assertEquals("c", stack.peek());
        stack.home();
        assertEquals("a", stack.peek());
        assertEquals(1, stack.depth());
    }

    @Test
    void clearEmptiesCompletely() {
        ViewStack stack = new ViewStack();
        stack.push("a");
        stack.push("b");
        stack.clear();
        assertTrue(stack.isEmpty());
        assertEquals(0, stack.depth());
    }

    @Test
    void isEmptyWhenEmptyAndNonEmpty() {
        ViewStack stack = new ViewStack();
        assertTrue(stack.isEmpty());
        stack.push("a");
        assertFalse(stack.isEmpty());
        stack.pop();
        assertTrue(stack.isEmpty());
    }

    @Test
    void popOnEmptyReturnsNull() {
        ViewStack stack = new ViewStack();
        assertNull(stack.pop());
    }

    @Test
    void popWhenOnlyRootReturnsRoot() {
        ViewStack stack = new ViewStack();
        stack.push("root");
        assertEquals("root", stack.pop());
        assertNull(stack.peek());
    }

    @Test
    void pushOnFullStackReturnsFalseAndTopIsStillTwelfthElement() {
        ViewStack stack = new ViewStack();
        for (int i = 0; i < ViewStack.MAX_DEPTH; i++) {
            stack.push(String.valueOf(i));
        }
        assertEquals("11", stack.peek());
        assertFalse(stack.push("rejected"));
        assertEquals("11", stack.peek());
    }
}
