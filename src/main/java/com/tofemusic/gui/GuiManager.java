package com.tofemusic.gui;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.PlaybackListener;
import com.tofemusic.api.PlaylistAPI;
import com.tofemusic.favorites.FavoritesAPI;
import com.tofemusic.gui.menu.GuiClick;
import com.tofemusic.gui.menu.MenuAction;
import com.tofemusic.gui.menu.MenuPage;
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
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.settings.SettingsAPI;
import com.tofemusic.stats.StatsAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns every GUI session and routes inventory events to the right controller.
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li><b>Open</b>: a new {@link PlayerGui} session is installed in the
 *       {@link GuiSessionRegistry} (disposing the session it replaces) and its
 *       inventory is created with that session's {@link GuiHolder}.</li>
 *   <li><b>Navigate / refresh</b>: happen inside the same session and the same
 *       inventory; only changed slots are written.</li>
 *   <li><b>Close / replace / quit / shutdown</b>: end the session through the
 *       registry; disposal happens exactly once, and late callbacks see a
 *       disposed session and do nothing.</li>
 * </ul>
 *
 * <h2>Scheduling</h2>
 * There are no per-session tasks. The plugin's single global ticker calls
 * {@link #tickLiveGui()} (throttled to 1 Hz), which schedules one entity task
 * per <em>open</em> session - never per online player. Module disable is
 * observed there: an admin menu whose Group services disappeared is closed.
 */
public final class GuiManager implements PlaybackListener, GuiLauncher {

    /** Minimum gap between two GUI actions from the same session. */
    static final long CLICK_COOLDOWN_MS = 150;

    private final PlatformScheduler platform;
    private final Messages messages;
    private final GuiSettings settings;
    private final Logger logger;
    private final GuiServices services;
    private final GuiSessionRegistry registry = new GuiSessionRegistry();
    private final PlayerGuiController controller;
    private final AdminGuiController admin;
    private final MusicAPI musicAPI;
    private final Function<UUID, Player> playerLookup;
    private long lastLiveTick;

    public GuiManager(MusicAPI musicAPI, PlaylistAPI playlistAPI, PlatformScheduler platform,
                      Messages messages, GuiSettings settings, Logger logger,
                      FavoritesAPI favoritesAPI, StatsAPI statsAPI, SettingsAPI settingsAPI,
                      GuiServices services, String selectionItem) {
        this(musicAPI, playlistAPI, platform, messages, settings, logger, favoritesAPI, statsAPI,
                settingsAPI, services, selectionItem, Bukkit::getPlayer);
    }

    GuiManager(MusicAPI musicAPI, PlaylistAPI playlistAPI, PlatformScheduler platform,
               Messages messages, GuiSettings settings, Logger logger,
               FavoritesAPI favoritesAPI, StatsAPI statsAPI, SettingsAPI settingsAPI,
               GuiServices services, String selectionItem, Function<UUID, Player> playerLookup) {
        this.platform = platform;
        this.messages = messages;
        this.settings = settings;
        this.logger = logger;
        this.musicAPI = musicAPI;
        this.services = services == null ? GuiServices.none() : services;
        this.playerLookup = playerLookup;

        InventoryRenderer renderer = new InventoryRenderer(new IconFactory());
        this.controller = new PlayerGuiController(playerViews(), renderer, messages, settings, this.services,
                SongCatalog.of(musicAPI), platform, favoritesAPI, statsAPI, settingsAPI);
        this.admin = new AdminGuiController(messages, renderer, this.services, platform,
                playlistAPI == null ? List::of : playlistAPI::playlistNames, selectionItem);

        // Observation only: playback events trigger a bar refresh for an open GUI.
        musicAPI.addListener(this);
    }

    /** The six player screens of the 0.9.0 menu. */
    static Map<String, MenuView> playerViews() {
        Map<String, MenuView> views = new LinkedHashMap<>();
        views.put("main", new MainMenuView());
        views.put("now-playing", new NowPlayingView());
        views.put("songs", new SongsView());
        views.put("settings", new SettingsView());
        views.put("settings-category", new SettingsCategoryView());
        views.put("stats", new StatsView());
        return views;
    }

    // ------------------------------------------------------------------
    // Open
    // ------------------------------------------------------------------

    @Override
    public boolean open(Player player) {
        if (!settings.enabled()) {
            return false;
        }
        platform.runOnEntity(player, () -> doOpen(player, GuiKind.PLAYER));
        return true;
    }

    @Override
    public boolean openAdmin(Player player) {
        if (!settings.enabled()) {
            return false;
        }
        if (!AdminGuiController.mayOpen(player)) {
            player.sendMessage(messages.prefixed("errors.no-permission", "permission", AdminGuiController.PERMISSION));
            return true;
        }
        if (services.group().isEmpty()) {
            player.sendMessage(messages.prefixed("gui.admin.requires-group"));
            return true;
        }
        platform.runOnEntity(player, () -> doOpen(player, GuiKind.ADMIN));
        return true;
    }

    private void doOpen(Player player, GuiKind kind) {
        if (!player.isOnline()) {
            return;
        }
        PlayerGui gui = new PlayerGui(player, kind);
        registry.install(gui);
        try {
            if (kind == GuiKind.ADMIN) {
                admin.open(player, gui);
            } else {
                controller.open(player, gui, "main");
            }
        } catch (Exception e) {
            registry.end(gui);
            logger.log(Level.SEVERE, "TofeMusic: failed to open GUI for " + player.getName(), e);
        }
    }

    // ------------------------------------------------------------------
    // Session access
    // ------------------------------------------------------------------

    /** The player's current session, or null. */
    public PlayerGui gui(UUID playerId) {
        return registry.current(playerId).orElse(null);
    }

    GuiSessionRegistry registry() {
        return registry;
    }

    PlayerGuiController playerController() {
        return controller;
    }

    AdminGuiController adminController() {
        return admin;
    }

    /** Registers an already-open GUI for a player (test seam; production uses {@link #open}). */
    void registerGui(Player player, PlayerGui gui) {
        registry.install(gui);
    }

    /** True when the inventory holder belongs to a TofeMusic session. */
    public static boolean isGuiHolder(InventoryHolder holder) {
        return holder instanceof GuiHolder;
    }

    // ------------------------------------------------------------------
    // Interaction
    // ------------------------------------------------------------------

    /**
     * Runs the action behind {@code slot} for an action-bearing click. The
     * session must still be the player's current one; the click is debounced
     * and the slot must map to an explicit action, otherwise nothing happens.
     * Entity thread (inventory event).
     */
    public void dispatch(Player player, PlayerGui gui, int slot, GuiClick click) {
        if (!registry.isCurrent(gui) || !gui.playerId().equals(player.getUniqueId())) {
            return;
        }
        MenuPage page = gui.currentPage();
        if (page == null) {
            return;
        }
        MenuAction action = GuiClick.resolve(page.actionAt(slot), click);
        if (action == null) {
            return;
        }
        if (!gui.acceptClick(System.currentTimeMillis(), CLICK_COOLDOWN_MS)) {
            return;
        }
        // String key: avoids loading the Sound registry and works on every 1.21 build.
        player.playSound(player.getLocation(), "minecraft:ui.button.click", 0.5f, 1.0f);
        try {
            if (gui.kind() == GuiKind.ADMIN) {
                admin.handle(player, gui, action);
            } else {
                controller.handle(player, gui, action);
            }
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "TofeMusic: GUI action " + action + " failed for " + player.getName(), e);
            player.sendMessage(messages.prefixed("errors.internal"));
        }
    }

    /** Compatibility overload: plain left/right click. */
    public void dispatch(Player player, PlayerGui gui, int slot, boolean rightClick) {
        dispatch(player, gui, slot, rightClick ? GuiClick.RIGHT : GuiClick.LEFT);
    }

    /** Maps a left-click action to what a right-click means on the same slot. */
    static MenuAction remapForRightClick(MenuAction action) {
        return GuiClick.remapForRightClick(action);
    }

    /** The inventory of {@code gui} was closed (by the player, a replacement or the server). */
    public void closed(PlayerGui gui) {
        registry.end(gui);
    }

    /** Ends the player's session (quit / kick). */
    public void quit(Player player) {
        registry.endFor(player.getUniqueId());
    }

    /** Ends the player's current session if any (compatibility). */
    public void close(Player player) {
        quit(player);
    }

    /**
     * Ends every session and closes the inventories that still show one.
     * Called on plugin disable after the core (and with it every module) shut
     * down; idempotent.
     */
    public void shutdown() {
        musicAPI.removeListener(this);
        for (PlayerGui gui : registry.clear()) {
            Player player = playerLookup.apply(gui.playerId());
            if (player == null) {
                continue;
            }
            try {
                platform.runOnEntity(player, () -> {
                    InventoryHolder top = player.getOpenInventory().getTopInventory().getHolder(false);
                    if (top instanceof GuiHolder) {
                        player.closeInventory();
                    }
                });
            } catch (RuntimeException e) {
                logger.log(Level.FINE, "TofeMusic: could not close GUI inventory during shutdown", e);
            }
        }
    }

    // ------------------------------------------------------------------
    // Live refresh
    // ------------------------------------------------------------------

    @Override
    public void onStart(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    @Override
    public void onPause(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    @Override
    public void onResume(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    @Override
    public void onStop(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    @Override
    public void onFinish(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    @Override
    public void onLoop(PlaybackSession session) {
        refreshFor(session.getPlayerId());
    }

    /** A playback event for a player with an open player menu: refresh its live state. */
    private void refreshFor(UUID playerId) {
        PlayerGui gui = gui(playerId);
        if (gui == null || gui.kind() != GuiKind.PLAYER) {
            return;
        }
        Player player = playerLookup.apply(playerId);
        if (player == null) {
            return;
        }
        platform.runOnEntity(player, () -> {
            if (player.isOnline() && registry.isCurrent(gui)) {
                controller.refreshLive(player, gui);
            }
        });
    }

    /**
     * Advances live GUI state for every open session: the player bar and the
     * Now Playing / Statistics live cards, and the live admin screens. Called
     * by the single global ticker and throttled to ~1 Hz; each refresh runs on
     * that player's entity thread. Sessions whose player is gone are ended.
     */
    public void tickLiveGui() {
        long now = System.currentTimeMillis();
        if (now - lastLiveTick < 1000) {
            return;
        }
        lastLiveTick = now;
        if (registry.size() == 0) {
            return;
        }
        for (PlayerGui gui : registry.all()) {
            Player player = playerLookup.apply(gui.playerId());
            if (player == null) {
                registry.end(gui);
                continue;
            }
            platform.runOnEntity(player, () -> tickSession(player, gui), () -> registry.end(gui));
        }
    }

    private void tickSession(Player player, PlayerGui gui) {
        if (!player.isOnline() || !registry.isCurrent(gui)) {
            return;
        }
        try {
            if (gui.kind() == GuiKind.ADMIN) {
                if (services.group().isEmpty()) {
                    // The Group module was disabled: its services are gone.
                    registry.end(gui);
                    player.closeInventory();
                    player.sendMessage(messages.prefixed("gui.admin.unavailable"));
                    return;
                }
                admin.refreshLive(player, gui);
            } else {
                controller.refreshLive(player, gui);
            }
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "TofeMusic: GUI refresh failed for " + player.getName(), e);
        }
    }

    /** Number of open sessions (diagnostics and tests). */
    public int openSessions() {
        return registry.size();
    }
}
