package com.tofemusic.gui.render;

import com.tofemusic.gui.menu.MenuPage;
import com.tofemusic.gui.menu.MenuSlot;
import org.bukkit.inventory.Inventory;

public final class InventoryRenderer {

    private final IconFactory icons;

    public InventoryRenderer(IconFactory icons) {
        this.icons = icons;
    }

    public void render(Inventory inventory, MenuPage page) {
        if (inventory == null || page == null) {
            return;
        }
        int accent = page.accent();
        for (MenuSlot entry : page.slots()) {
            inventory.setItem(entry.slot(), icons.create(entry.item(), accent));
        }
    }

    /**
     * Refreshes only the slots whose content actually changed, leaving the
     * rest untouched so repeated re-renders (statistics live rows, a settings
     * row, a favorite marker) do not rebuild the whole inventory. The diff
     * decision lives in the pure {@link MenuPageDiff}; non-diffable pages fall
     * back to a full render.
     */
    public void renderDiff(Inventory inventory, MenuPage previous, MenuPage next) {
        if (inventory == null || next == null) {
            return;
        }
        for (int slot : MenuPageDiff.changedSlots(previous, next)) {
            inventory.setItem(slot, icons.create(next.slots().get(slot).item(), next.accent()));
        }
    }
}
