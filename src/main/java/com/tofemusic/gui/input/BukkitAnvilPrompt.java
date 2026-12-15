package com.tofemusic.gui.input;

import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.event.inventory.InventoryType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Anvil-based {@link AnvilPrompt} built on Bukkit events. Opens a custom
 * anvil, captures the rename text on the result slot, and resolves the prompt
 * when the window closes. All inventory work is dispatched through
 * {@link PlatformScheduler#runOnEntity} so the same adapter is safe on Paper
 * and Folia.
 */
public final class BukkitAnvilPrompt implements AnvilPrompt, Listener {

    private static final int RESULT_SLOT = 2;

    private final PlatformScheduler platform;
    private final Map<UUID, PromptSession> sessions = new java.util.concurrent.ConcurrentHashMap<>();

    public BukkitAnvilPrompt(PlatformScheduler platform) {
        this.platform = platform;
    }

    @Override
    public void open(Player player, String title, String hint, Consumer<String> onSubmit, Runnable onCancel) {
        UUID playerId = player.getUniqueId();
        PromptSession session = new PromptSession(onSubmit, onCancel);
        sessions.put(playerId, session);
        platform.runOnEntity(player, () -> {
            if (!player.isOnline() || !sessions.containsKey(playerId)) {
                sessions.remove(playerId);
                return;
            }
            Inventory inventory = player.getServer().createInventory(player, InventoryType.ANVIL, title);
            inventory.setItem(0, renameItem(hint));
            player.openInventory(inventory);
        }, () -> sessions.remove(playerId));
    }

    @Override
    public boolean isOpen(UUID playerId) {
        return sessions.containsKey(playerId);
    }

    @Override
    public void close(UUID playerId) {
        sessions.remove(playerId);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        PromptSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        Inventory clicked = event.getClickedInventory();
        if (clicked == null) {
            event.setCancelled(true);
            return;
        }
        if (clicked.equals(event.getInventory())) {
            if (event.getSlot() == RESULT_SLOT) {
                // Read the renamed result without letting the player take the
                // item out of the prompt inventory.
                event.setCancelled(true);
                session.resolve(nameOf(event.getCurrentItem()));
                closeAnvil(player, event.getInventory());
            } else {
                event.setCancelled(true);
            }
        } else {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (sessions.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        PromptSession session = sessions.remove(player.getUniqueId());
        if (session != null) {
            session.close();
        }
    }

    /**
     * Taking the anvil result does not always close the window; schedule the
     * close so the submit callback resolves. The guard keeps us from closing
     * anything but the anvil we opened, even if the player already moved on.
     */
    private void closeAnvil(Player player, Inventory anvil) {
        platform.runOnEntity(player, () -> {
            InventoryView view = player.getOpenInventory();
            if (view.getType() == InventoryType.ANVIL && view.getTopInventory().equals(anvil)) {
                player.closeInventory();
            }
        });
    }

    private static ItemStack renameItem(String hint) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setLore(hint == null ? List.of() : List.of(hint));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String nameOf(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return "";
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) {
            return "";
        }
        return meta.getDisplayName();
    }
}
