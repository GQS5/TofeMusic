package com.tofemusic.gui.view;

import com.tofemusic.settings.PlayerSettings;

/**
 * Immutable snapshot of the Settings menu's data. The per-player settings come
 * from a {@link PlayerSettings} snapshot (consumed via {@code SettingsAPI});
 * the loading/error states exist so the view stays a pure render function even
 * if provisioning is ever made asynchronous. All provisioning lives in the
 * controller.
 */
public record SettingsData(PlayerSettings settings, boolean loading, String error) {

    public SettingsData {
        settings = settings == null ? PlayerSettings.defaults() : settings;
    }

    public static SettingsData empty() {
        return new SettingsData(PlayerSettings.defaults(), false, null);
    }

    public static SettingsData of(PlayerSettings settings) {
        return new SettingsData(settings, false, null);
    }

    public static SettingsData loadingState() {
        return new SettingsData(PlayerSettings.defaults(), true, null);
    }

    public static SettingsData error(String message) {
        return new SettingsData(PlayerSettings.defaults(), false, message);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }
}
