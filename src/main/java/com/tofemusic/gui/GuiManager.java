package com.tofemusic.gui;

import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.api.PlaylistListener;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.render.IconFactory;
import com.tofemusic.gui.render.InventoryRenderer;
import com.tofemusic.gui.view.MainMenuView;
import com.tofemusic.gui.view.MenuView;
import com.tofemusic.gui.view.NowPlayingView;
import com.tofemusic.gui.view.SettingsCategoryView;
import com.tofemusic.gui.view.SettingsView;
import com.tofemusic.gui.view.SongsView;
import com.tofemusic.gui.view.StatsView;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.PlaylistSnapshot;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.StatsAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class GuiManager implements PlaybackListener, PlaylistListener, GuiLauncher {

    private final PlatformScheduler platform;
    private final Messages messages;
    private final GuiSettings settings;
    private final Logger logger;
    private final GuiController controller;
    private final MusicAPI musicAPI;
    private final PlaylistAPI playlistAPI;
    private final Map<UUID, PlayerGui> guis = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastClick = new ConcurrentHashMap<>();
    private final Function<UUID, Player> playerLookup;
    private long lastStatsTick;

    /** Minimum gap between two GUI actions from the same player. */
    private static final long CLICK_COOLDOWN_MS = 150;

    public GuiManager(MusicAPI musicAPI, PlaylistAPI playlistAPI, PlatformScheduler platform,
                      Messages messages, GuiSettings settings, Logger logger,
                      FavoritesAPI favoritesAPI, StatsAPI statsAPI, SettingsAPI settingsAPI) {
        this(musicAPI, playlistAPI, platform, messages, settings, logger,
                favoritesAPI, statsAPI, settingsAPI, Bukkit::getPlayer);
    }

    GuiManager(MusicAPI musicAPI, PlaylistAPI playlistAPI, PlatformScheduler platform,
               Messages messages, GuiSettings settings, Logger logger,
               FavoritesAPI favoritesAPI, StatsAPI statsAPI, SettingsAPI settingsAPI,
               Function<UUID, Player> playerLookup) {
        this.platform = platform;
        this.messages = messages;
        this.settings = settings;
        this.logger = logger;
        this.musicAPI = musicAPI;
        this.playlistAPI = playlistAPI;
        this.playerLookup = playerLookup;

        Map<String, MenuView> views = new LinkedHashMap<>();
        views.put("main", new MainMenuView());
        views.put("now-playing", new NowPlayingView());
        views.put("songs", new SongsView());
        views.put("settings", new SettingsView());
        views.put("settings-category", new SettingsCategoryView());
        views.put("stats", new StatsView());

        IconFactory iconFactory = new IconFactory();
        InventoryRenderer renderer = new InventoryRenderer(iconFactory);
        this.controller = new GuiController(views, renderer, messages, settings, musicAPI,
                playlistAPI, platform, favoritesAPI, statsAPI, settingsAPI);

        musicAPI.addListener(this);
        playlistAPI.addListener(this);
    }

    @Override
    public boolean open(Player player) {
        if (!settings.enabled()) {
            return false;
        }
        platform.runOnEntity(player, () -> doOpen(player));
        return true;
    }

    private void doOpen(Player player) {
        try {
            PlayerGui gui = new PlayerGui(player);
            guis.put(player.getUniqueId(), gui);
            controller.open(player, gui, "main");
        } catch (Exception e) {
            logger.log(Level.SEVERE, "TofeMusic: failed to open GUI for " + player.getName(), e);
        }
    }

    public void close(Player player) {
        UUID id = player.getUniqueId();
        lastClick.remove(id);
        PlayerGui gui = guis.remove(id);
        if (gui != null) {
            controller.close(player, gui);
        }
    }

    public PlayerGui gui(UUID playerId) {
        return guis.get(playerId);
    }

    /** Registers an already-open GUI for a player (test seam; production uses {@link #open}). */
    void registerGui(Player player, PlayerGui gui) {
        guis.put(player.getUniqueId(), gui);
    }

    /**
     * Maps a left-click action to what a right-click means on the same slot.
     * Pure so the mapping is unit-testable without a live player.
     */
    static MenuAction remapForRightClick(MenuAction action) {
        if (action instanceof MenuAction.PlaySong(var songName)) {
            return new MenuAction.ToggleFavorite(songName);
        }
        if (action instanceof MenuAction.NextSetting(var key)) {
            return new MenuAction.PreviousSetting(key);
        }
        return action;
    }

    public void dispatch(Player player, PlayerGui gui, int slot, boolean rightClick) {
        if (gui.currentPage() == null) {
            return;
        }
        MenuAction action = gui.currentPage().actionAt(slot);
        if (rightClick) {
            action = remapForRightClick(action);
        }
        if (action == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long previous = lastClick.put(player.getUniqueId(), now);
        if (previous != null && now - previous < CLICK_COOLDOWN_MS) {
            return;
        }
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 0.5f, 1.0f);
        controller.handle(player, gui, action);
    }

    public void shutdown() {
        musicAPI.removeListener(this);
        playlistAPI.removeListener(this);
        for (Map.Entry<UUID, PlayerGui> entry : guis.entrySet()) {
            Player player = playerLookup.apply(entry.getKey());
            if (player == null) {
                continue;
            }
            try {
                platform.runOnEntity(player, player::closeInventory);
            } catch (RuntimeException e) {
                logger.log(Level.FINE, "TofeMusic: could not close GUI inventory during shutdown", e);
            }
        }
        guis.clear();
        lastClick.clear();
    }

    // ------------------------------------------------------------------
    // Live transport: playback + playlist events re-render just the bar.
    // The bar is cached per PlayerGui and refreshed via diff rendering, so
    // an event never redraws the whole inventory.
    // ------------------------------------------------------------------

    @Override
    public void onStart(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onPause(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onResume(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onStop(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onFinish(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onLoop(PlaybackSession session) {
        refreshBarFor(session.getPlayerId());
    }

    @Override
    public void onStarted(PlaylistSnapshot snapshot) {
        refreshBarFor(snapshot.getPlayerId());
    }

    @Override
    public void onSongChanged(PlaylistSnapshot snapshot) {
        refreshBarFor(snapshot.getPlayerId());
    }

    @Override
    public void onStopped(PlaylistSnapshot snapshot) {
        refreshBarFor(snapshot.getPlayerId());
    }

    @Override
    public void onError(PlaylistSnapshot snapshot, String reason) {
        refreshBarFor(snapshot.getPlayerId());
    }

    private void refreshBarFor(UUID playerId) {
        PlayerGui gui = guis.get(playerId);
        if (gui == null) {
            return;
        }
        Player player = playerLookup.apply(playerId);
        if (player == null) {
            return;
        }
        platform.runOnEntity(player, () -> {
            if (player.isOnline() && gui.inventory() != null) {
                controller.refreshBar(player, gui);
            }
        });
    }

    /**
     * Advances live GUI state for every open GUI (not just Statistics): the
     * player bar re-renders from the live transport snapshot, and the
     * Statistics / Now Playing live rows refresh alongside. Called by the
     * single global {@code GuiTicker} from the main/global thread and throttled
     * to ~1 Hz; each affected player is refreshed on its own entity thread via
     * {@code runOnEntity}. No per-player tasks are ever created.
     */
    public void tickLiveGui() {
        long now = System.currentTimeMillis();
        if (now - lastStatsTick < 1000) {
            return;
        }
        lastStatsTick = now;
        if (guis.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, PlayerGui> entry : guis.entrySet()) {
            PlayerGui gui = entry.getValue();
            if (gui == null) {
                continue;
            }
            Player player = playerLookup.apply(entry.getKey());
            if (player == null) {
                continue;
            }
            platform.runOnEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if ("stats".equals(gui.view())) {
                    controller.refreshStatsLive(player, gui);
                } else if ("now-playing".equals(gui.view())) {
                    controller.refreshNowPlayingLive(player, gui);
                }
                controller.refreshBar(player, gui);
            });
        }
    }
}
