package com.tofemusic.gui.ux;

import com.tofemusic.gui.GuiOverlayStyle;
import com.tofemusic.gui.GuiSettings;
import com.tofemusic.messages.Messages;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.OverlayStyle;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingsAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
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
    private final SettingsAPI settingsApi;
    private final Map<UUID, BossBar> bossBars = new ConcurrentHashMap<>();

    public BukkitOverlayDisplay(PlatformScheduler platform, GuiSettings settings) {
        this(platform, settings, null);
    }

    public BukkitOverlayDisplay(PlatformScheduler platform, GuiSettings settings, SettingsAPI settingsApi) {
        this.platform = platform;
        this.settings = settings;
        this.settingsApi = settingsApi;
    }

    /** Per-player channel, falling back to the server default when unavailable. */
    private OverlayStyle styleFor(UUID playerId) {
        if (settingsApi == null) {
            return settings.overlayStyle() == GuiOverlayStyle.ACTIONBAR
                    ? OverlayStyle.ACTIONBAR : OverlayStyle.BOSSBAR;
        }
        PlayerSettings playerSettings = settingsApi.getSettings(playerId);
        if (playerSettings == null || !playerSettings.overlayEnabled()) {
            return OverlayStyle.OFF;
        }
        return playerSettings.overlayStyle();
    }

    @Override
    public void show(UUID playerId, String text, double progress) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        Component formatted = Messages.toComponent(text);
        platform.runOnEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            OverlayStyle style = styleFor(playerId);
            if (style == OverlayStyle.OFF) {
                player.sendActionBar(Component.empty());
                BossBar existing = bossBars.remove(playerId);
                if (existing != null) {
                    existing.removePlayer(player);
                    existing.setVisible(false);
                }
                return;
            }
            if (style == OverlayStyle.ACTIONBAR) {
                player.sendActionBar(formatted);
                return;
            }
            BossBar bar = bossBars.computeIfAbsent(playerId,
                    ignored -> player.getServer().createBossBar("", BarColor.WHITE, BarStyle.SOLID));
            bar.setTitle(Messages.colorize(text));
            bar.setProgress(Math.max(0.0, Math.min(1.0, progress)));
            bar.setVisible(true);
            bar.addPlayer(player);
        });
    }

    @Override
    public void clear(UUID playerId) {
        BossBar bar = bossBars.remove(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        platform.runOnEntity(player, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (styleFor(playerId) != OverlayStyle.BOSSBAR) {
                player.sendActionBar(Component.empty());
            }
            if (bar != null) {
                bar.removePlayer(player);
                bar.setVisible(false);
            }
        }, () -> {
            if (bar != null) {
                bar.setVisible(false);
            }
        });
    }

    /** Drops every held boss bar; safe to call from shutdown. */
    public void closeAll() {
        for (UUID id : new ArrayList<>(bossBars.keySet())) {
            BossBar bar = bossBars.remove(id);
            if (bar != null) {
                bar.setVisible(false);
                bar.removeAll();
            }
        }
        bossBars.clear();
    }
}
