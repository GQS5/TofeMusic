package com.tofemusic.gui.menu;

import java.util.List;

public record MenuSlot(int slot, MenuItem item, MenuAction action) {

    public MenuSlot {
        if (slot < 0 || slot >= Slots.SIZE) {
            throw new IllegalArgumentException("slot must be in 0.." + (Slots.SIZE - 1) + ", was " + slot);
        }
        if (item == null) {
            item = new MenuItem(new Icon("filler", false), "", List.of());
        }
    }

    public static MenuSlot of(int slot, MenuItem item) {
        return new MenuSlot(slot, item, null);
    }

    public static MenuSlot of(int slot, MenuItem item, MenuAction action) {
        return new MenuSlot(slot, item, action);
    }

    public boolean hasAction() {
        return action != null;
    }
}
