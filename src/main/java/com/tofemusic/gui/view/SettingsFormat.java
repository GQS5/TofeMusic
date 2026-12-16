package com.tofemusic.gui.view;

import com.tofemusic.gui.menu.Icon;
import com.tofemusic.gui.menu.IconRegistry;
import com.tofemusic.gui.menu.MenuItem;
import com.tofemusic.messages.Messages;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.settings.PlayerSettings;
import com.tofemusic.settings.SettingKey;

import java.util.ArrayList;
import java.util.List;

/** Shared label/value/icon rendering for every settings row. */
final class SettingsFormat {

    private SettingsFormat() {
    }

    static String label(Messages messages, SettingKey key) {
        return messages.format(labelKey(key));
    }

    static String value(Messages messages, PlayerSettings settings, SettingKey key) {
        return switch (key) {
            case VOLUME -> messages.format("gui.value.percent", "value", String.valueOf(settings.volume()));
            case SPEED -> messages.format("gui.value.speed", "value", String.valueOf(settings.playbackSpeed()));
            case REPEAT -> onOff(messages, settings.repeatMode() != RepeatMode.NONE);
            case SHUFFLE -> onOff(messages, settings.shuffle());
            case OVERLAY_ENABLED -> onOff(messages, settings.overlayEnabled());
            case OVERLAY_STYLE -> switch (settings.overlayStyle()) {
                case ACTIONBAR -> messages.format("gui.value.actionbar");
                case BOSSBAR -> messages.format("gui.value.bossbar");
                case OFF -> messages.format("gui.value.off");
            };
            case AUTO_RESUME -> onOff(messages, settings.autoResume());
            case AUTO_PLAY_NEXT -> onOff(messages, settings.autoPlayNext());
            case PAGE_SIZE -> String.valueOf(settings.pageSize());
            case ACTION_BAR -> onOff(messages, settings.actionBarEnabled());
            case DISCO -> onOff(messages, settings.discoEnabled());
        };
    }

    static MenuItem row(Messages messages, PlayerSettings settings, SettingKey key) {
        List<String> lore = new ArrayList<>();
        lore.add(messages.format(loreKey(key)));
        lore.add(messages.format("gui.settings.row.hint"));
        return new MenuItem(Icon.of(iconKey(key)),
                messages.format("gui.settings.row.name", "setting", label(messages, key),
                        "value", messages.format("gui.value.highlight", "value",
                                value(messages, settings, key))),
                lore);
    }

    static String iconKey(SettingKey key) {
        return switch (key) {
            case VOLUME -> IconRegistry.VOLUME;
            case SPEED -> IconRegistry.SPEED;
            case REPEAT -> IconRegistry.REPEAT;
            case SHUFFLE -> IconRegistry.SHUFFLE;
            case OVERLAY_ENABLED -> IconRegistry.OVERLAY;
            case OVERLAY_STYLE -> IconRegistry.OVERLAY_STYLE;
            case AUTO_RESUME -> IconRegistry.AUTO_RESUME;
            case AUTO_PLAY_NEXT -> IconRegistry.AUTO_PLAY;
            case PAGE_SIZE -> IconRegistry.PAGE;
            case ACTION_BAR -> IconRegistry.ACTION_BAR;
            case DISCO -> IconRegistry.DISCO;
        };
    }

    private static String labelKey(SettingKey key) {
        return switch (key) {
            case VOLUME -> "gui.settings.volume";
            case SPEED -> "gui.settings.speed";
            case REPEAT -> "gui.settings.repeat";
            case SHUFFLE -> "gui.settings.shuffle";
            case OVERLAY_ENABLED -> "gui.settings.overlay-enabled";
            case OVERLAY_STYLE -> "gui.settings.overlay-style";
            case AUTO_RESUME -> "gui.settings.auto-resume";
            case AUTO_PLAY_NEXT -> "gui.settings.auto-play-next";
            case PAGE_SIZE -> "gui.settings.page-size";
            case ACTION_BAR -> "gui.settings.action-bar";
            case DISCO -> "gui.settings.disco";
        };
    }

    private static String loreKey(SettingKey key) {
        return labelKey(key) + "-lore";
    }

    private static String onOff(Messages messages, boolean value) {
        return messages.format(value ? "gui.value.on" : "gui.value.off");
    }
}
