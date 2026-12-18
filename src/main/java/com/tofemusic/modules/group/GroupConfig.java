package com.tofemusic.modules.group;

import com.tofemusic.model.RepeatMode;

/**
 * Group module configuration, read by the composition root from
 * {@code config.yml}:
 *
 * <pre>
 * group:
 *   selection-item: BLAZE_ROD
 *   max-regions: 100
 *   max-region-volume: 1000000
 * </pre>
 *
 * <p>The last two values seed Default Music on first start; once
 * {@code default-music.yml} exists its persisted values win.</p>
 */
public record GroupConfig(String selectionItem, int maxRegions, long maxRegionVolume,
                          long defaultMusicFadeMillis, RepeatMode defaultMusicRepeat) {

    public GroupConfig {
        selectionItem = selectionItem == null || selectionItem.isBlank()
                ? "BLAZE_ROD" : selectionItem.trim();
        maxRegions = Math.max(1, maxRegions);
        maxRegionVolume = Math.max(1, maxRegionVolume);
        defaultMusicFadeMillis = Math.max(0L,
                Math.min(DefaultMusicConfig.MAX_FADE_MILLIS, defaultMusicFadeMillis));
        defaultMusicRepeat = defaultMusicRepeat == null ? RepeatMode.ALL : defaultMusicRepeat;
    }

    /** Compatibility constructor with the Default Music defaults. */
    public GroupConfig(String selectionItem, int maxRegions, long maxRegionVolume) {
        this(selectionItem, maxRegions, maxRegionVolume,
                DefaultMusicConfig.DEFAULT_FADE_MILLIS, RepeatMode.ALL);
    }

    /** Compatibility constructor seeding only the fade duration. */
    public GroupConfig(String selectionItem, int maxRegions, long maxRegionVolume,
                       long defaultMusicFadeMillis) {
        this(selectionItem, maxRegions, maxRegionVolume, defaultMusicFadeMillis, RepeatMode.ALL);
    }

    public static GroupConfig defaults() {
        return new GroupConfig("BLAZE_ROD", 100, 1_000_000L);
    }
}
