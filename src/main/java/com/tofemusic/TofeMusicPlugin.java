package com.tofemusic;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.command.MusicCommand;
import com.tofemusic.command.MusicDevCommand;
import com.tofemusic.config.TofeMusicConfig;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.engine.sound.BukkitNotePlayer;
import com.tofemusic.engine.sound.NotePlayer;
import com.tofemusic.listener.PlayerQuitListener;
import com.tofemusic.messages.Messages;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.platform.Platforms;
import com.tofemusic.playlist.PlaylistCoordinator;
import com.tofemusic.playlist.PlaylistStore;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;

public final class TofeMusicPlugin extends JavaPlugin {

    private TofeMusicConfig config;
    private SongLibrary songLibrary;
    private PlaybackEngine playbackEngine;
    private MusicAPI musicAPI;
    private PlaylistCoordinator playlistCoordinator;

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

        NotePlayer notePlayer = new BukkitNotePlayer(platform);
        playbackEngine = new PlaybackEngine(notePlayer);
        PlaybackDispatcher dispatcher = new PlaybackDispatcher(playbackEngine, platform, config.getSchedulerPeriodTicks());
        dispatcher.start();

        musicAPI = new TofeMusicApi(dispatcher, songLibrary);

        Path playlistsDirectory = getDataFolder().toPath().resolve("playlists");
        PlaylistStore playlistStore = new PlaylistStore(playlistsDirectory, getLogger());
        playlistStore.loadAll();
        playlistCoordinator = new PlaylistCoordinator(musicAPI, playlistStore, getLogger());
        musicAPI.addListener(playlistCoordinator);

        getServer().getPluginManager().registerEvents(new PlayerQuitListener(musicAPI), this);

        MusicDevCommand command = new MusicDevCommand(musicAPI, platform);
        PluginCommand pluginCommand = getCommand("musicdev");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        Messages messages = loadMessages();
        MusicCommand musicCommand = new MusicCommand(musicAPI, playlistCoordinator, platform, messages,
                getPluginMeta().getVersion(), config.getListPageSize(), getLogger());
        PluginCommand musicPluginCommand = getCommand("music");
        if (musicPluginCommand != null) {
            musicPluginCommand.setExecutor(musicCommand);
            musicPluginCommand.setTabCompleter(musicCommand);
        }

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

    @Override
    public void onDisable() {
        if (playlistCoordinator != null) {
            playlistCoordinator.shutdown();
        }
        if (musicAPI != null) {
            musicAPI.shutdown();
        }
    }

    public MusicAPI getMusicAPI() {
        return musicAPI;
    }

    public com.tofemusic.api.PlaylistAPI getPlaylistAPI() {
        return playlistCoordinator;
    }
}
