package com.tofemusic.modules.group;

import com.tofemusic.messages.Messages;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Corner selection with the configured item: right-click a block for position
 * 1, left-click for position 2. Only administrators with the disco permission
 * can select. The selection stays temporary until a region is created.
 */
public final class RegionSelectionListener implements Listener {

    private final GroupRegionSelection selection;
    private final Messages messages;
    private final Material item;

    public RegionSelectionListener(GroupRegionSelection selection, Messages messages,
                                   String selectionItem) {
        this.selection = selection;
        this.messages = messages;
        Material resolved = selectionItem == null ? null : Material.matchMaterial(selectionItem);
        this.item = resolved == null ? Material.BLAZE_ROD : resolved;
    }

    public Material selectionItem() {
        return item;
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        ItemStack held = event.getItem();
        if (held == null || held.getType() != item) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || (event.getAction() != Action.RIGHT_CLICK_BLOCK
                && event.getAction() != Action.LEFT_CLICK_BLOCK)) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission(GroupCommands.PERMISSION)) {
            return;
        }
        event.setCancelled(true);
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            selection.setPos1(player.getUniqueId(), block.getWorld().getUID(),
                    block.getX(), block.getY(), block.getZ());
            player.sendMessage(messages.format("group.selection.pos1", "value",
                    block.getX() + "," + block.getY() + "," + block.getZ()));
        } else {
            selection.setPos2(player.getUniqueId(), block.getWorld().getUID(),
                    block.getX(), block.getY(), block.getZ());
            player.sendMessage(messages.format("group.selection.pos2", "value",
                    block.getX() + "," + block.getY() + "," + block.getZ()));
        }
    }
}
