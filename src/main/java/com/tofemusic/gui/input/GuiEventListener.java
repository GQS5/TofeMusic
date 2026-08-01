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
        if (manager.isPromptOpen(player.getUniqueId())) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui == null || gui.inventory() == null) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() == null) {
            return;
        }
        if (!event.getClickedInventory().equals(gui.inventory())) {
            return;
        }
        int slot = event.getSlot();
        manager.dispatch(player, gui, slot, event.isRightClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (manager.isPromptOpen(player.getUniqueId())) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui == null || gui.inventory() == null) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        PlayerGui gui = manager.gui(player.getUniqueId());
        if (gui == null) {
            return;
        }
        if (gui.inventory() == null || event.getInventory().equals(gui.inventory())) {
            manager.close(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        manager.close(event.getPlayer());
    }
}
