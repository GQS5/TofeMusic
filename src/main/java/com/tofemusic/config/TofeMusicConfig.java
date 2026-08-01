package com.tofemusic.config;

import com.tofemusic.parser.ParserLimits;
import org.bukkit.configuration.file.FileConfiguration;

public final class TofeMusicConfig {

    private int maxCachedSongs = 64;
    private long schedulerPeriodTicks = 1;
    private int listPageSize = 10;
    private ParserLimits parserLimits = ParserLimits.DEFAULT;

    public TofeMusicConfig load(FileConfiguration config) {
        maxCachedSongs = config.getInt("cache.max-songs", 64);
        schedulerPeriodTicks = config.getLong("scheduler.period-ticks", 1);
        listPageSize = Math.max(1, config.getInt("commands.list-page-size", 10));
        long maxFileBytes = config.getLong("parser.max-file-bytes", ParserLimits.DEFAULT.maxFileBytes());
        int maxNotes = config.getInt("parser.max-notes", ParserLimits.DEFAULT.maxNotes());
        int maxLayers = config.getInt("parser.max-layers", ParserLimits.DEFAULT.maxLayers());
        int maxTicks = config.getInt("parser.max-ticks", ParserLimits.DEFAULT.maxTicks());
        parserLimits = new ParserLimits(maxFileBytes, maxNotes, maxLayers, maxTicks);
        return this;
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
}
