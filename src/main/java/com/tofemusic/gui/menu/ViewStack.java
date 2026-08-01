package com.tofemusic.gui.menu;

import java.util.ArrayDeque;
import java.util.Deque;

public final class ViewStack {

    public static final int MAX_DEPTH = 12;

    private final Deque<String> ids = new ArrayDeque<>();

    public boolean isEmpty() {
        return ids.isEmpty();
    }

    public String peek() {
        return ids.peekLast();
    }

    public boolean push(String viewId) {
        if (ids.size() >= MAX_DEPTH) {
            return false;
        }
        ids.addLast(viewId);
        return true;
    }

    public String pop() {
        return ids.pollLast();
    }

    public void home() {
        String root = ids.peekFirst();
        ids.clear();
        if (root != null) {
            ids.addLast(root);
        }
    }

    public void clear() {
        ids.clear();
    }

    public int depth() {
        return ids.size();
    }
}
