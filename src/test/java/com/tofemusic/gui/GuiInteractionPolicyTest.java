package com.tofemusic.gui;

import com.tofemusic.gui.menu.AdminOp;
import com.tofemusic.gui.menu.GuiClick;
import com.tofemusic.gui.menu.MenuAction;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Interaction policy (spec 13: click safety). The listener cancels every click
 * while a GUI is open; this policy decides which of those clicks may also run
 * an action. Only plain and shift left/right clicks on a GUI slot qualify.
 */
class GuiInteractionPolicyTest {

    private static final int TOP = 54;
    private static final Set<ClickType> ACTION_CLICKS =
            EnumSet.of(ClickType.LEFT, ClickType.RIGHT, ClickType.SHIFT_LEFT, ClickType.SHIFT_RIGHT);

    @Test
    void plainAndShiftClicksOnAGuiSlotAreActions() {
        assertEquals(GuiClick.LEFT, GuiClickPolicy.classify(ClickType.LEFT, 10, TOP));
        assertEquals(GuiClick.RIGHT, GuiClickPolicy.classify(ClickType.RIGHT, 10, TOP));
        assertEquals(GuiClick.SHIFT_LEFT, GuiClickPolicy.classify(ClickType.SHIFT_LEFT, 10, TOP));
        assertEquals(GuiClick.SHIFT_RIGHT, GuiClickPolicy.classify(ClickType.SHIFT_RIGHT, 10, TOP));
    }

    @Test
    void everyOtherClickTypeIsCancelledWithoutAnAction() {
        for (ClickType type : ClickType.values()) {
            if (ACTION_CLICKS.contains(type)) {
                continue;
            }
            assertNull(GuiClickPolicy.classify(type, 10, TOP), type.name());
        }
    }

    @Test
    void numberKeySwapDoubleClickCollectDropAndCreativeNeverAct() {
        assertNull(GuiClickPolicy.classify(ClickType.NUMBER_KEY, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.DOUBLE_CLICK, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.DROP, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.CONTROL_DROP, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.CREATIVE, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.MIDDLE, 10, TOP));
        assertNull(GuiClickPolicy.classify(ClickType.SWAP_OFFHAND, 10, TOP));
    }

    @Test
    void clicksOutsideTheGuiInventoryNeverAct() {
        assertNull(GuiClickPolicy.classify(ClickType.LEFT, -999, TOP), "outside the window");
        assertNull(GuiClickPolicy.classify(ClickType.LEFT, -1, TOP), "window border");
        assertNull(GuiClickPolicy.classify(ClickType.LEFT, TOP, TOP), "first player-inventory slot");
        assertNull(GuiClickPolicy.classify(ClickType.SHIFT_LEFT, TOP + 20, TOP), "shift-click from below");
        assertNull(GuiClickPolicy.classify(null, 10, TOP));
    }

    @Test
    void shiftLeftQueuesASongInsteadOfPlayingIt() {
        assertEquals(new MenuAction.EnqueueSong("a"),
                GuiClick.resolve(new MenuAction.PlaySong("a"), GuiClick.SHIFT_LEFT));
        MenuAction open = new MenuAction.Open("songs");
        assertSame(open, GuiClick.resolve(open, GuiClick.SHIFT_LEFT), "other actions keep their meaning");
    }

    @Test
    void rightClickMapsToTheSecondaryAction() {
        assertEquals(new MenuAction.ToggleFavorite("a"),
                GuiClick.resolve(new MenuAction.PlaySong("a"), GuiClick.RIGHT));
        assertEquals(new MenuAction.AdminDefaultOp(AdminOp.FADE_DOWN),
                GuiClick.resolve(new MenuAction.AdminDefaultOp(AdminOp.FADE_UP), GuiClick.RIGHT));
        assertNull(GuiClick.resolve(null, GuiClick.LEFT), "an empty slot has no action");
    }
}
