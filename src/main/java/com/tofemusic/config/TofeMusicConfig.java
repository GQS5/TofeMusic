package com.tofemusic.config;

import com.tofemusic.parser.ParserLimits;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

public final class TofeMusicConfig {

    private int maxCachedSongs = 64;
    private long schedulerPeriodTicks = 1;
    private int listPageSize = 10;
    private ParserLimits parserLimits = ParserLimits.DEFAULT;

    private boolean guiEnabled = true;
    private boolean guiActionBarEnabled = true;
    private String guiOverlayStyle = "bossbar";
    private int guiNowPlayingTimeoutSeconds = 5;
    private List<String> guiOverlayGradient = List.of("FFD54F", "FF8F00", "FF5252", "E040FB");
    private int guiPageSize = 36;
    private String groupSelectionItem = "BLAZE_ROD";
    private int groupMaxRegions = 100;
    private long groupMaxRegionVolume = 1_000_000L;
    private boolean playbackProfilerEnabled;
    private int maxPlaylistsPerPlayer = 5;

    private boolean fadeEnabled = true;
    private long fadeDurationMs = 2000;

    public TofeMusicConfig load(FileConfiguration config) {
        maxCachedSongs = Math.max(1, config.getInt("cache.max-songs", 64));
        schedulerPeriodTicks = Math.max(1, config.getLong("scheduler.period-ticks", 1));
        listPageSize = Math.max(1, config.getInt("commands.list-page-size", 10));
        long maxFileBytes = config.getLong("parser.max-file-bytes", ParserLimits.DEFAULT.maxFileBytes());
        int maxNotes = config.getInt("parser.max-notes", ParserLimits.DEFAULT.maxNotes());
        int maxLayers = config.getInt("parser.max-layers", ParserLimits.DEFAULT.maxLayers());
        int maxTicks = config.getInt("parser.max-ticks", ParserLimits.DEFAULT.maxTicks());
        parserLimits = new ParserLimits(maxFileBytes, maxNotes, maxLayers, maxTicks);

        guiEnabled = config.getBoolean("gui.enabled", true);
        guiActionBarEnabled = config.getBoolean("gui.action-bar", true);
        guiOverlayStyle = config.getString("gui.overlay-style", "bossbar");
        guiNowPlayingTimeoutSeconds = Math.max(1, config.getInt("gui.now-playing-timeout-seconds", 5));
        List<String> gradient = config.getStringList("gui.overlay-gradient");
        if (gradient != null && !gradient.isEmpty()) {
            guiOverlayGradient = List.copyOf(gradient);
        }
        guiPageSize = Math.max(1, config.getInt("gui.page-size", 36));
        groupSelectionItem = config.getString("group.selection-item", "BLAZE_ROD");
        groupMaxRegions = Math.max(1, config.getInt("group.max-regions", 100));
        groupMaxRegionVolume = Math.max(1, config.getLong("group.max-region-volume", 1_000_000L));

        playbackProfilerEnabled = config.getBoolean("debug.playback-profiler", false);
        maxPlaylistsPerPlayer = Math.max(1, config.getInt("playlists.max-per-player", 5));

        fadeEnabled = config.getBoolean("playback.fade.enabled", true);
        fadeDurationMs = Math.max(100, config.getLong("playback.fade.duration", 2000));

        return this;
    }

    private static int parseHexColor(String hex) {
        if (hex == null || hex.isBlank()) {
            return 0xFFFFB300;
        }
        try {
            String cleaned = hex.startsWith("#") ? hex.substring(1) : hex;
            return 0xFF000000 | Integer.parseInt(cleaned, 16);
        } catch (NumberFormatException e) {
            return 0xFFFFB300;
        }
    }

    public int getMaxCachedSongs() {
        return maxCachedSongs;
    }

    public long getSchedulerPeriodTicks() {
        return schedulerPeriodTicks;
    }

    public int getListPageSize() {
        return listPageSize;
    }

    public ParserLimits getParserLimits() {
        return parserLimits;
    }

    public boolean isGuiEnabled() {
        return guiEnabled;
    }

    /** Persistent progress action bar shown to every listener while playing. */
    public boolean isGuiActionBarEnabled() {
        return guiActionBarEnabled;
    }

    public String getGuiOverlayStyle() {
        return guiOverlayStyle;
    }

    public int getGuiNowPlayingTimeoutSeconds() {
        return guiNowPlayingTimeoutSeconds;
    }

    /** Gradient stops as 0xRRGGBB ints, in cycle order. */
    public int[] getGuiOverlayGradient() {
        int[] colors = new int[guiOverlayGradient.size()];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = parseHexColor(guiOverlayGradient.get(i)) & 0xFFFFFF;
        }
        return colors;
    }

    public int getGuiPageSize() {
        return guiPageSize;
    }

    /** Material used to select Music Disco corners. */
    public String getGroupSelectionItem() {
        return groupSelectionItem;
    }

    public int getGroupMaxRegions() {
        return groupMaxRegions;
    }

    public long getGroupMaxRegionVolume() {
        return groupMaxRegionVolume;
    }

    public boolean isPlaybackProfilerEnabled() {
        return playbackProfilerEnabled;
    }

    /** Maximum number of playlists a single owner (player or the server) may keep. */
    public int getMaxPlaylistsPerPlayer() {
        return maxPlaylistsPerPlayer;
    }

    public boolean isFadeEnabled() {
        return fadeEnabled;
    }

    public long getFadeDurationMs() {
        return fadeDurationMs;
    }
}
