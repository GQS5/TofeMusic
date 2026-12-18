package com.tofemusic.gui;

import com.tofemusic.gui.menu.GuiClick;
import org.bukkit.event.inventory.ClickType;

/**
 * Pure interaction policy for clicks while a TofeMusic GUI is the top
 * inventory. The listener cancels <b>every</b> such click (and every drag) so
 * no item can ever be taken from or placed into a GUI; this class only decides
 * whether the click may additionally run an action.
 *
 * <p>Only plain and shift left/right clicks on a slot of the GUI inventory
 * itself act. Number-key swaps, double-click collection, drops, middle and
 * creative clicks, off-hand swaps, border clicks and clicks in the player's own
 * inventory never act.</p>
 */
public final class GuiClickPolicy {

    private GuiClickPolicy() {
    }

    /**
     * The action-bearing click kind, or {@code null} when the click must be
     * cancelled without an action.
     *
     * @param type      Bukkit click type
     * @param rawSlot   raw slot in the open view
     * @param topSize   size of the GUI (top) inventory
     */
    public static GuiClick classify(ClickType type, int rawSlot, int topSize) {
        if (type == null || rawSlot < 0 || rawSlot >= topSize) {
            return null;
        }
        return switch (type) {
            case LEFT -> GuiClick.LEFT;
            case RIGHT -> GuiClick.RIGHT;
            case SHIFT_LEFT -> GuiClick.SHIFT_LEFT;
            case SHIFT_RIGHT -> GuiClick.SHIFT_RIGHT;
            default -> null;
        };
    }
}
