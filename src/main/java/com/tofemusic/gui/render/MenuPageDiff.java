package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import com.tofemusic.gui.menu.Slots;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, headless-friendly logic behind partial inventory refreshes. Two pages
 * can be diffed slot-by-slot only when they represent the same view with the
 * same accent and page bounds; otherwise every slot must be rewritten.
 * {@code MenuSlot} is a value record, so equality is content-based and the
 * comparison is deterministic on the entity thread.
 */
public final class MenuPageDiff {

    private MenuPageDiff() {
    }

    /** True when {@code previous} and {@code next} can be compared slot-by-slot. */
    public static boolean isDiffable(MenuPage previous, MenuPage next) {
        return previous != null && next != null
                && next.id().equals(previous.id())
                && next.accent() == previous.accent()
                && next.page() == previous.page()
                && next.pages() == previous.pages();
    }

    /**
     * The slot indices that must be rewritten when moving from {@code previous}
     * to {@code next}. When the two pages are not diffable, every slot is
     * returned (a full re-render).
     */
    public static List<Integer> changedSlots(MenuPage previous, MenuPage next) {
        if (!isDiffable(previous, next)) {
            List<Integer> all = new ArrayList<>(Slots.SIZE);
            for (int i = 0; i < Slots.SIZE; i++) {
                all.add(i);
            }
            return all;
        }
        List<MenuSlot> prevSlots = previous.slots();
        List<MenuSlot> nextSlots = next.slots();
        List<Integer> changed = new ArrayList<>();
        for (int i = 0; i < Slots.SIZE; i++) {
            if (!nextSlots.get(i).equals(prevSlots.get(i))) {
                changed.add(i);
            }
        }
        return changed;
    }
}
