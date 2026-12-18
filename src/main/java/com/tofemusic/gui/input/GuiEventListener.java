package com.tofemusic.gui.input;

import com.tofemusic.gui.GuiClickPolicy;
import com.tofemusic.gui.GuiHolder;
import com.tofemusic.gui.GuiManager;
import com.tofemusic.gui.menu.GuiClick;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;

/**
 * Bukkit entry point for GUI inventories. Ownership is decided by the
 * {@link GuiHolder} of the <em>top</em> inventory - never by the title.
 *
 * <p>While a TofeMusic GUI is open, <b>every</b> click and drag is cancelled:
 * normal and shift clicks, number-key swaps, double-click collection, drops,
 * creative clicks and clicks in the player's own inventory. Nothing can be
 * taken out of or moved into a GUI. Only plain/shift left/right clicks on a GUI
 * slot are then forwarded as actions ({@link GuiClickPolicy}).</p>
 *
 * <p>Events arrive on the player's entity thread (Folia) or the main thread
 * (Paper), which is where the GUI touches the inventory.</p>
 */
public final class GuiEventListener implements Listener {

    private final GuiManager manager;

    public GuiEventListener(GuiManager manager) {
        this.manager = manager;
    }

    private static GuiHolder guiHolder(Inventory top) {
        return top != null && top.getHolder(false) instanceof GuiHolder holder ? holder : null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        GuiHolder holder = guiHolder(top);
        if (holder == null) {
            return;
        }
        event.setCancelled(true);
        event.setResult(Event.Result.DENY);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        GuiClick click = GuiClickPolicy.classify(event.getClick(), event.getRawSlot(), top.getSize());
        if (click == null) {
            return;
        }
        manager.dispatch(player, holder.session(), event.getRawSlot(), click);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (guiHolder(event.getView().getTopInventory()) != null) {
            event.setCancelled(true);
            event.setResult(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        GuiHolder holder = guiHolder(event.getInventory());
        if (holder != null) {
            manager.closed(holder.session());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        manager.quit(event.getPlayer());
    }
}
