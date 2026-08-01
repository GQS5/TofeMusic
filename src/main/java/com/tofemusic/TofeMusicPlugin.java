package com.tofemusic;

import com.tofemusic.api.MusicAPI;
import com.tofemusic.api.TofeMusicApi;
import com.tofemusic.command.MusicDevCommand;
import com.tofemusic.config.TofeMusicConfig;
import com.tofemusic.engine.PlaybackDispatcher;
import com.tofemusic.engine.PlaybackEngine;
import com.tofemusic.engine.SongCache;
import com.tofemusic.engine.SongLibrary;
import com.tofemusic.engine.sound.BukkitNotePlayer;
import com.tofemusic.engine.sound.NotePlayer;
import com.tofemusic.listener.PlayerQuitListener;
import com.tofemusic.parser.nbs.NbsSongParser;
import com.tofemusic.platform.PlatformScheduler;
import com.tofemusic.platform.Platforms;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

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

        getServer().getPluginManager().registerEvents(new PlayerQuitListener(musicAPI), this);

        MusicDevCommand command = new MusicDevCommand(musicAPI, platform);
        PluginCommand pluginCommand = getCommand("musicdev");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }

        getLogger().info("TofeMusic " + getPluginMeta().getVersion() + " enabled on "
                + (Platforms.isFolia() ? "Folia" : "Paper") + ". Songs: " + songsDirectory);
    }

    @Override
    public void onDisable() {
        if (musicAPI != null) {
            musicAPI.shutdown();
        }
    }

    public MusicAPI getMusicAPI() {
        return musicAPI;
    }
}
