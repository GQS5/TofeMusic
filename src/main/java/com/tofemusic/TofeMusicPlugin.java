package com.tofemusic;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.command.LegacyDiscoCommand;
import com.tofemusic.command.MusicCommand;
import com.tofemusic.command.MusicDevCommand;
import com.tofemusic.command.bukkit.BukkitCommandBackend;
import com.tofemusic.config.TofeMusicConfig;
import com.tofemusic.core.TofeCore;
import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.integration.ExternalApiProvider;
import com.tofemusic.integration.LoadedWorldIndex;
import com.tofemusic.integration.OnlinePlayerIndex;
import org.bukkit.plugin.ServicePriority;
import com.tofemusic.core.config.CoreConfig;
import com.tofemusic.core.config.ModuleConfigurationException;
import com.tofemusic.core.module.ModuleStartupException;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.engine.debug.PlaybackProfiler;
import com.tofemusic.engine.sound.BukkitNotePlayer;
import com.tofemusic.engine.sound.NotePlayer;
import com.tofemusic.favorites.FavoritesService;
import com.tofemusic.favorites.FavoritesStore;
import com.tofemusic.gui.GuiManager;
import com.tofemusic.gui.GuiOverlayStyle;
import com.tofemusic.gui.GuiSettings;
import com.tofemusic.gui.GuiServices;
import com.tofemusic.gui.input.GuiEventListener;
import com.tofemusic.listener.BukkitListenerRegistrar;
import com.tofemusic.gui.menu.Slots;
import com.tofemusic.gui.ux.ActionBarDisplay;
import com.tofemusic.gui.ux.BukkitActionBarDisplay;
import com.tofemusic.gui.ux.BukkitOverlayDisplay;
import com.tofemusic.gui.ux.GradientAnimator;
import com.tofemusic.gui.ux.GuiTicker;
import com.tofemusic.gui.ux.NowPlayingOverlay;
import com.tofemusic.gui.ux.PersistentActionBar;
import com.tofemusic.listener.PlayerDataListener;
import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.GroupConfig;
import com.tofemusic.modules.group.GroupModule;
import com.tofemusic.modules.individual.IndividualModule;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.platform.Platforms;
import com.tofemusic.playback.FadeManager;
import com.tofemusic.playback.PlaybackExperienceConfig;
import com.tofemusic.playlist.PlaylistCoordinator;
import com.tofemusic.playlist.PlaylistStore;
import com.tofemusic.settings.SettingsService;
import com.tofemusic.settings.SettingsStore;
import com.tofemusic.stats.PlayerStatsTracker;
import com.tofemusic.stats.StatsStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;

public final class TofeMusicPlugin extends JavaPlugin {

    private TofeMusicConfig config;
    private SongLibrary songLibrary;
    private PlaybackEngine playbackEngine;
    private MusicAPI musicAPI;
    private PlaylistCoordinator playlistCoordinator;
    private FavoritesService favoritesService;
    private SettingsService settingsService;
    private PlayerStatsTracker statsTracker;
    private GuiManager guiManager;
    private NowPlayingOverlay nowPlayingOverlay;
    private GuiTicker overlayTicker;
    private FadeManager fadeManager;
    private PersistentActionBar persistentActionBar;
    private BukkitOverlayDisplay overlayDisplay;
    private TofeCore core;
    private ExternalApiProvider apiProvider;
    private OnlinePlayerIndex onlinePlayers;
    private LoadedWorldIndex loadedWorlds;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        config = new TofeMusicConfig().load(getConfig());

        Path songsDirectory = getDataFolder().toPath().resolve("songs");
        try {
            Files.createDirectories(songsDirectory);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not create songs directory: " + songsDirectory, e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PlatformScheduler platform = Platforms.create(this);

        SongCache songCache = new SongCache(config.getMaxCachedSongs());
        songLibrary = new SongLibrary(songsDirectory, songCache,
                List.of(new NbsSongParser(config.getParserLimits())), getLogger());

        Path settingsDirectory = getDataFolder().toPath().resolve("settings");
        GuiOverlayStyle overlayStyle = parseOverlay(config.getGuiOverlayStyle());
        com.tofemusic.settings.OverlayStyle defaultOverlay = switch (overlayStyle) {
            case ACTIONBAR -> com.tofemusic.settings.OverlayStyle.ACTIONBAR;
            case BOSSBAR -> com.tofemusic.settings.OverlayStyle.BOSSBAR;
            case OFF -> com.tofemusic.settings.OverlayStyle.OFF;
        };
        SettingsStore settingsStore = new SettingsStore(settingsDirectory, getLogger(),
                Math.min(config.getGuiPageSize(), Slots.PAGE_SIZE), defaultOverlay);
        settingsStore.loadAll();
        settingsService = new SettingsService(settingsStore);

        PlaybackExperienceConfig fadeConfig = config.isFadeEnabled()
                ? new PlaybackExperienceConfig(true, config.getFadeDurationMs())
                : PlaybackExperienceConfig.disabled();
        fadeManager = new FadeManager(fadeConfig);

        PlaybackProfiler profiler = config.isPlaybackProfilerEnabled()
                ? PlaybackProfiler.enabled(getLogger()) : PlaybackProfiler.noop();
        NotePlayer notePlayer = new BukkitNotePlayer(platform, profiler, settingsService, fadeManager);
        playbackEngine = new PlaybackEngine(notePlayer, settingsService);
        playbackEngine.setProfiler(profiler);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(playbackEngine, platform, config.getSchedulerPeriodTicks());
        dispatcher.setProfiler(profiler);
        dispatcher.start();

        musicAPI = new TofeMusicApi(dispatcher, songLibrary, new com.tofemusic.engine.SessionRepeat(), settingsService);

        Path playlistsDirectory = getDataFolder().toPath().resolve("playlists");
        PlaylistStore playlistStore = new PlaylistStore(playlistsDirectory, getLogger());
        playlistStore.loadAll();
        long fadeDelayMs = fadeConfig.fadeEnabled() ? fadeConfig.fadeDurationMillis() : 0;
        playlistCoordinator = new PlaylistCoordinator(musicAPI, playlistStore, getLogger(), settingsService,
                fadeDelayMs, config.getMaxPlaylistsPerPlayer());
        musicAPI.addListener(playlistCoordinator);
        musicAPI.addListener(fadeManager);

        warnAboutLegacyDiscoFile();

        Path favoritesDirectory = getDataFolder().toPath().resolve("favorites");
        FavoritesStore favoritesStore = new FavoritesStore(favoritesDirectory, getLogger());
        favoritesStore.loadAll();
        favoritesService = new FavoritesService(favoritesStore);

        Path statsDirectory = getDataFolder().toPath().resolve("stats");
        StatsStore statsStore = new StatsStore(statsDirectory, getLogger());
        statsStore.loadAll();
        statsTracker = new PlayerStatsTracker(statsStore);
        musicAPI.addListener(statsTracker);

        getServer().getPluginManager().registerEvents(
                new PlayerDataListener(musicAPI, settingsService, favoritesService, statsTracker), this);

        Messages messages = loadMessages();

        core = new TofeCore(new CoreConfig(
                getConfig().getBoolean("modules.individual.enabled", true),
                getConfig().getBoolean("modules.group.enabled", false),
                getConfig().getString("storage.directory", "data")),
                getDataFolder().toPath(), platform, musicAPI, fadeManager,
                new BukkitListenerRegistrar(this), getLogger());
        core.commands().bind(new BukkitCommandBackend(this, platform,
                core.commands()::dispatch, core.commands()::complete, getLogger()));
        try {
            core.register(IndividualModule.DESCRIPTOR,
                    () -> new IndividualModule(settingsService, favoritesService, statsTracker,
                            playlistCoordinator, messages));
            core.register(GroupModule.DESCRIPTOR, () -> new GroupModule(playlistCoordinator,
                    messages, new GroupConfig(config.getGroupSelectionItem(),
                    config.getGroupMaxRegions(), config.getGroupMaxRegionVolume(),
                    config.isFadeEnabled() ? config.getFadeDurationMs() : 0L),
                    () -> getServer().getOnlinePlayers()));
            core.start();
        } catch (ModuleConfigurationException e) {
            getLogger().severe("TofeMusic: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        } catch (ModuleStartupException e) {
            getLogger().severe("TofeMusic: module startup failed: " + e.getMessage());
            core.shutdown();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        publishDeveloperApi();

        MusicDevCommand command = new MusicDevCommand(musicAPI, platform, messages);
        PluginCommand pluginCommand = getCommand("musicdev");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }
        GuiSettings guiSettings = new GuiSettings(
                config.isGuiEnabled(),
                overlayStyle,
                config.getGuiNowPlayingTimeoutSeconds() * 1000L,
                Math.min(config.getGuiPageSize(), Slots.PAGE_SIZE));
        // The GUI consumes module services through the core registry (resolved
        // per use, so a disabled module's services are never called).
        guiManager = new GuiManager(musicAPI, playlistCoordinator, platform, messages, guiSettings,
                getLogger(), favoritesService, statsTracker, settingsService,
                GuiServices.of(core.services()), config.getGroupSelectionItem());

        if (guiSettings.enabled()) {
            if (guiSettings.overlayStyle() != GuiOverlayStyle.OFF) {
                GradientAnimator gradient = new GradientAnimator(config.getGuiOverlayGradient(),
                        Math.max(1000L, guiSettings.nowPlayingTimeoutMillis() / 2));
                BukkitOverlayDisplay display = new BukkitOverlayDisplay(platform, guiSettings, settingsService);
                overlayDisplay = display;
                nowPlayingOverlay = new NowPlayingOverlay(display, messages, gradient,
                        guiSettings.nowPlayingTimeoutMillis(), musicAPI, settingsService);
                musicAPI.addListener(nowPlayingOverlay);
            }
            overlayTicker = new GuiTicker(platform, () -> {
                if (nowPlayingOverlay != null) {
                    nowPlayingOverlay.tick(System.currentTimeMillis());
                }
                fadeManager.tick();
                guiManager.tickLiveGui();
            }, config.getSchedulerPeriodTicks());
            overlayTicker.start();
        }

        ActionBarDisplay actionBarDisplay = new BukkitActionBarDisplay(platform);
        if (config.isGuiActionBarEnabled()) {
            persistentActionBar = new PersistentActionBar(platform, musicAPI, actionBarDisplay, settingsService);
            musicAPI.addListener(persistentActionBar);
        }

        MusicCommand musicCommand = new MusicCommand(musicAPI, playlistCoordinator, platform, messages,
                getPluginMeta().getVersion(), config.getListPageSize(), getLogger(), guiManager, fadeManager,
                settingsService, core.commands());
        PluginCommand musicPluginCommand = getCommand("music");
        if (musicPluginCommand != null) {
            musicPluginCommand.setExecutor(musicCommand);
            musicPluginCommand.setTabCompleter(musicCommand);
        }

        // The legacy Music Disco is retired: /music disco (Group module) is the
        // only region authority. /musicdisco only points there.
        LegacyDiscoCommand discoCommand = new LegacyDiscoCommand(messages,
                () -> core.commands().branch("music", "disco").isPresent());
        PluginCommand discoPluginCommand = getCommand("musicdisco");
        if (discoPluginCommand != null) {
            discoPluginCommand.setExecutor(discoCommand);
            discoPluginCommand.setTabCompleter(discoCommand);
        }

        getServer().getPluginManager().registerEvents(new GuiEventListener(guiManager), this);

        getLogger().info("TofeMusic " + getPluginMeta().getVersion() + " enabled on "
                + (Platforms.isFolia() ? "Folia" : "Paper") + ". Songs: " + songsDirectory);
    }

    /**
     * Registers the public developer API (com.tofemusic.api.v1) with Bukkit's
     * ServicesManager. External plugins discover TofeMusicProvider there; the
     * internal ServiceRegistry stays private.
     */
    private void publishDeveloperApi() {
        onlinePlayers = new OnlinePlayerIndex();
        onlinePlayers.seed(getServer().getOnlinePlayers());
        getServer().getPluginManager().registerEvents(onlinePlayers, this);
        loadedWorlds = new LoadedWorldIndex();
        loadedWorlds.seed(getServer().getWorlds());
        getServer().getPluginManager().registerEvents(loadedWorlds, this);
        com.tofemusic.core.mode.MusicMode mode = core.config().groupEnabled()
                ? com.tofemusic.core.mode.MusicMode.GROUP : com.tofemusic.core.mode.MusicMode.INDIVIDUAL;
        apiProvider = new ExternalApiProvider(core.services(), mode, getPluginMeta().getVersion(),
                onlinePlayers, loadedWorlds, getLogger());
        getServer().getServicesManager().register(TofeMusicProvider.class, apiProvider, this,
                ServicePriority.Normal);
    }

    /** Unregisters and closes the developer API before any module stops. Idempotent. */
    private void withdrawDeveloperApi() {
        if (apiProvider != null) {
            getServer().getServicesManager().unregister(TofeMusicProvider.class, apiProvider);
            apiProvider.shutdown();
            apiProvider = null;
        }
        if (onlinePlayers != null) {
            onlinePlayers.clear();
            onlinePlayers = null;
        }
        if (loadedWorlds != null) {
            loadedWorlds.clear();
            loadedWorlds = null;
        }
    }

    private Messages loadMessages() {
        File messagesFile = new File(getDataFolder(), "messages.yml");
        if (!messagesFile.isFile()) {
            saveResource("messages.yml", false);
        }
        return Messages.load(YamlConfiguration.loadConfiguration(messagesFile));
    }

    private static GuiOverlayStyle parseOverlay(String value) {
        if (value == null) {
            return GuiOverlayStyle.ACTIONBAR;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "bossbar" -> GuiOverlayStyle.BOSSBAR;
            case "off" -> GuiOverlayStyle.OFF;
            default -> GuiOverlayStyle.ACTIONBAR;
        };
    }

    /**
     * The retired legacy Music Disco kept its regions in disco.yml. They are not
     * loaded any more; the file is left untouched so no data is lost.
     */
    private void warnAboutLegacyDiscoFile() {
        Path legacy = getDataFolder().toPath().resolve("disco.yml");
        if (java.nio.file.Files.exists(legacy)) {
            getLogger().warning("TofeMusic: disco.yml belongs to the retired /musicdisco feature and is no "
                    + "longer loaded. Its regions are not active. Recreate them with /music disco (Group "
                    + "module); the file is left untouched.");
        }
    }

    @Override
    public void onDisable() {
        // External consumers lose the API first, so none of them calls into a
        // module that is already stopping.
        // Every step runs even if an earlier one throws, so one broken component
        // cannot leave later ones (stores, schedulers) unflushed (R-24).
        shutdownStep("developer API", this::withdrawDeveloperApi);
        if (core != null) {
            shutdownStep("core", core::shutdown);
        }
        if (overlayTicker != null) {
            shutdownStep("overlay ticker", overlayTicker::stop);
        }
        if (nowPlayingOverlay != null) {
            shutdownStep("now-playing overlay", () -> {
                musicAPI.removeListener(nowPlayingOverlay);
                nowPlayingOverlay.closeAll();
            });
        }
        if (overlayDisplay != null) {
            shutdownStep("overlay display", overlayDisplay::closeAll);
        }
        if (persistentActionBar != null) {
            shutdownStep("action bar", () -> {
                musicAPI.removeListener(persistentActionBar);
                persistentActionBar.closeAll();
            });
        }
        if (guiManager != null) {
            shutdownStep("GUI", guiManager::shutdown);
        }
        if (musicAPI != null) {
            shutdownStep("music API", musicAPI::shutdown);
        }
        if (favoritesService != null) {
            shutdownStep("favorites", favoritesService::shutdown);
        }
        if (settingsService != null) {
            shutdownStep("settings", settingsService::shutdown);
        }
        if (statsTracker != null) {
            shutdownStep("stats", statsTracker::shutdown);
        }
        if (playlistCoordinator != null) {
            shutdownStep("playlists", playlistCoordinator::shutdown);
        }
        if (fadeManager != null) {
            shutdownStep("fades", fadeManager::shutdown);
        }
    }

    /** Runs one shutdown step; a failure is logged and the remaining steps still run. */
    static void shutdownStep(java.util.logging.Logger logger, String step, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            logger.log(java.util.logging.Level.SEVERE,
                    "TofeMusic: shutdown step '" + step + "' failed; continuing with the rest", e);
        }
    }

    private void shutdownStep(String step, Runnable action) {
        shutdownStep(getLogger(), step, action);
    }

    public MusicAPI getMusicAPI() {
        return musicAPI;
    }

    public com.tofemusic.api.PlaylistAPI getPlaylistAPI() {
        return playlistCoordinator;
    }

    public com.tofemusic.favorites.FavoritesAPI getFavoritesAPI() {
        return favoritesService;
    }

    public com.tofemusic.settings.SettingsAPI getSettingsAPI() {
        return settingsService;
    }
}
