package com.tofemusic.gui.ux;

import com.tofemusic.gui.GuiOverlayStyle;
import com.tofemusic.gui.GuiSettings;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bukkit adapter that renders overlay text through the configured channel
 * (action bar or boss bar). All Bukkit work happens inside
 * {@link PlatformScheduler#runOnEntity} so the global ticker thread and the
 * playback listener thread never touch a player directly. The player is
 * resolved from the id the same way {@code BukkitNotePlayer} does, which works
 * on both Paper and Folia.
 */
public final class BukkitOverlayDisplay implements OverlayDisplay {

    private final PlatformScheduler platform;
    private final GuiSettings settings;
    private final Map<UUID, BossBar> bossBars = new ConcurrentHashMap<>();

    public BukkitOverlayDisplay(PlatformScheduler platform, GuiSettings settings) {
        this.platform = platform;
        this.settings = settings;
    }

    @Override
    public void show(UUID playerId, String text, double progress) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        String formatted = ChatColor.translateAlternateColorCodes('&', text);
        platform.runOnEntity(player, () -> {
            if (settings.overlayStyle() == GuiOverlayStyle.ACTIONBAR) {
                player.sendActionBar(formatted);
                return;
            }
            BossBar bar = bossBars.computeIfAbsent(playerId,
                    ignored -> player.getServer().createBossBar("", BarColor.WHITE, BarStyle.SOLID));
            bar.setTitle(formatted);
            bar.setProgress(Math.max(0.0, Math.min(1.0, progress)));
            bar.setVisible(true);
            bar.addPlayer(player);
        });
    }

    @Override
    public void clear(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        platform.runOnEntity(player, () -> {
            if (settings.overlayStyle() == GuiOverlayStyle.ACTIONBAR) {
                player.sendActionBar("");
                return;
            }
            BossBar bar = bossBars.remove(playerId);
            if (bar != null) {
                bar.removePlayer(player);
                bar.setVisible(false);
            }
        });
    }

    /** Drops every held boss bar; safe to call from shutdown. */
    public void closeAll() {
        for (UUID id : new ArrayList<>(bossBars.keySet())) {
            clear(id);
        }
        bossBars.clear();
    }
}
