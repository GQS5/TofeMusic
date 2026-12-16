package com.tofemusic.gui.input;

import com.tofemusic.gui.GuiManager;
import com.tofemusic.gui.PlayerGui;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class GuiEventListener implements Listener {

    private final GuiManager manager;

    public GuiEventListener(GuiManager manager) {
        this.manager = manager;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui == null || gui.inventory() == null) {
            return;
        }
        if (!event.getInventory().equals(gui.inventory())) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(gui.inventory())) {
            return;
        }
        manager.dispatch(player, gui, event.getSlot(), event.isRightClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui != null && gui.inventory() != null && event.getInventory().equals(gui.inventory())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui == null || gui.inventory() == null || !event.getInventory().equals(gui.inventory())) {
            return;
        }
        manager.close(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        manager.close(event.getPlayer());
    }
}
