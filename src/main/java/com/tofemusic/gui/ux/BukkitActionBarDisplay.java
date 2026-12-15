package com.tofemusic.gui.ux;

import com.tofemusic.platform.PlatformScheduler;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Bukkit adapter that renders the persistent action bar through Adventure's
 * {@code MiniMessage} (RGB colors) and sends it on the thread that owns the
 * player, which is safe on both Paper and Folia. The player is resolved from
 * the id the same way {@code BukkitNotePlayer} and
 * {@code BukkitOverlayDisplay} do.
 */
public final class BukkitActionBarDisplay implements ActionBarDisplay {

    private final PlatformScheduler platform;

    public BukkitActionBarDisplay(PlatformScheduler platform) {
        this.platform = platform;
    }

    @Override
    public void show(UUID playerId, String miniMessage) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        Component component = MiniMessage.miniMessage().deserialize(miniMessage);
        platform.runOnEntity(player, () -> {
            if (player.isOnline()) {
                player.sendActionBar(component);
            }
        });
    }

    @Override
    public void clear(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        platform.runOnEntity(player, () -> {
            if (player.isOnline()) {
                player.sendActionBar(Component.empty());
            }
        });
    }
}