package com.tofemusic.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * The custom {@link InventoryHolder} of every TofeMusic GUI inventory. It ties
 * the inventory to exactly one {@link PlayerGui} session, so event handling
 * identifies GUI ownership by object identity - never by the inventory title.
 *
 * <p>Each session has its own holder and its own inventory; nothing is shared
 * between players.</p>
 */
public final class GuiHolder implements InventoryHolder {

    private final PlayerGui session;
    private Inventory inventory;

    GuiHolder(PlayerGui session) {
        this.session = session;
    }

    /** The session this inventory belongs to (possibly already disposed). */
    public PlayerGui session() {
        return session;
    }

    void attach(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
