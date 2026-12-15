package com.tofemusic;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.command.MusicCommand;
import com.tofemusic.command.MusicDevCommand;
import com.tofemusic.config.TofeMusicConfig;
import com.tofemusic.disco.DiscoCommand;
import com.tofemusic.disco.DiscoManager;
import com.tofemusic.disco.DiscoStore;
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
import com.tofemusic.gui.input.BukkitAnvilPrompt;
import com.tofemusic.gui.input.GuiEventListener;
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
    private DiscoStore discoStore;
    private DiscoManager discoManager;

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

        discoStore = new DiscoStore(getDataFolder().toPath(), getLogger());
        discoManager = new DiscoManager(playlistCoordinator, settingsService, platform, getLogger());
        discoManager.setRegions(discoStore.loadAll());
        getServer().getPluginManager().registerEvents(discoManager, this);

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
                Math.min(config.getGuiPageSize(), Slots.PAGE_SIZE),
                config.isGuiMiniPlayerEnabled(),
                config.getGuiAccentArgb(),
                config.getGuiFrameMaterial());
        BukkitAnvilPrompt anvilPrompt = new BukkitAnvilPrompt(platform);
        guiManager = new GuiManager(musicAPI, playlistCoordinator, platform, messages, guiSettings,
                getLogger(), anvilPrompt, favoritesService, statsTracker, settingsService);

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
                getPluginMeta().getVersion(), config.getListPageSize(), getLogger(), guiManager, fadeManager, settingsService);
        PluginCommand musicPluginCommand = getCommand("music");
        if (musicPluginCommand != null) {
            musicPluginCommand.setExecutor(musicCommand);
            musicPluginCommand.setTabCompleter(musicCommand);
        }

        DiscoCommand discoCommand = new DiscoCommand(discoManager, discoStore, playlistCoordinator,
                messages, getLogger());
        PluginCommand discoPluginCommand = getCommand("musicdisco");
        if (discoPluginCommand != null) {
            discoPluginCommand.setExecutor(discoCommand);
            discoPluginCommand.setTabCompleter(discoCommand);
        }

        getServer().getPluginManager().registerEvents(new GuiEventListener(guiManager), this);
        getServer().getPluginManager().registerEvents(anvilPrompt, this);

        getLogger().info("TofeMusic " + getPluginMeta().getVersion() + " enabled on "
                + (Platforms.isFolia() ? "Folia" : "Paper") + ". Songs: " + songsDirectory);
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

    @Override
    public void onDisable() {
        if (overlayTicker != null) {
            overlayTicker.stop();
        }
        if (nowPlayingOverlay != null) {
            musicAPI.removeListener(nowPlayingOverlay);
            nowPlayingOverlay.closeAll();
        }
        if (overlayDisplay != null) {
            overlayDisplay.closeAll();
        }
        if (persistentActionBar != null) {
            musicAPI.removeListener(persistentActionBar);
            persistentActionBar.closeAll();
        }
        if (guiManager != null) {
            guiManager.shutdown();
        }
        if (musicAPI != null) {
            musicAPI.shutdown();
        }
        if (favoritesService != null) {
            favoritesService.shutdown();
        }
        if (settingsService != null) {
            settingsService.shutdown();
        }
        if (statsTracker != null) {
            statsTracker.shutdown();
        }
        if (playlistCoordinator != null) {
            playlistCoordinator.shutdown();
        }
        if (discoStore != null) {
            discoStore.shutdown();
        }
        if (fadeManager != null) {
            fadeManager.shutdown();
        }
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
