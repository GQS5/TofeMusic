package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.settings.SettingKey;

import java.util.List;

/**
 * The Settings hub categories. Each category owns a fixed, ordered list of
 * setting keys, so the hub stays a small index and every setting lives on
 * exactly one page. Repeat is not here: it is a single on/off control in the
 * player bar.
 */
public enum SettingsCategory {

    AUDIO("audio", IconRegistry.AUDIO, List.of(SettingKey.VOLUME)),
    PLAYBACK("playback", IconRegistry.PLAYBACK,
            List.of(SettingKey.SPEED, SettingKey.SHUFFLE, SettingKey.AUTO_PLAY_NEXT)),
    APPEARANCE("appearance", IconRegistry.APPEARANCE,
            List.of(SettingKey.OVERLAY_ENABLED, SettingKey.OVERLAY_STYLE, SettingKey.ACTION_BAR,
                    SettingKey.PAGE_SIZE)),
    ADVANCED("advanced", IconRegistry.ADVANCED, List.of(SettingKey.AUTO_RESUME, SettingKey.DISCO));

    private final String id;
    private final String iconKey;
    private final List<SettingKey> keys;

    SettingsCategory(String id, String iconKey, List<SettingKey> keys) {
        this.id = id;
        this.iconKey = iconKey;
        this.keys = keys;
    }

    public String id() {
        return id;
    }

    public String iconKey() {
        return iconKey;
    }

    public List<SettingKey> keys() {
        return keys;
    }

    public String titleKey() {
        return "gui.settings.category." + id;
    }

    public String loreKey() {
        return "gui.settings.category." + id + "-lore";
    }

    public static SettingsCategory byId(String id) {
        if (id == null) {
            return null;
        }
        for (SettingsCategory category : values()) {
            if (category.id.equalsIgnoreCase(id) || category.name().equalsIgnoreCase(id)) {
                return category;
            }
        }
        return null;
    }
}
