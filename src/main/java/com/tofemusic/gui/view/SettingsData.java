package com.tofemusic.gui.view;

import com.tofemusic.settings.PlayerSettings;

/**
 * Immutable snapshot of the Settings screens' data. The per-player settings
 * come from a {@link PlayerSettings} snapshot (consumed via {@code SettingsAPI});
 * {@code category} is set only on a category page. Loading/error states exist
 * so the view stays a pure render function.
 */
public record SettingsData(PlayerSettings settings, boolean loading, String error,
                           SettingsCategory category) {

    public SettingsData {
        settings = settings == null ? PlayerSettings.defaults() : settings;
    }

    public static SettingsData empty() {
        return new SettingsData(PlayerSettings.defaults(), false, null, null);
    }

    public static SettingsData of(PlayerSettings settings) {
        return new SettingsData(settings, false, null, null);
    }

    public static SettingsData of(PlayerSettings settings, SettingsCategory category) {
        return new SettingsData(settings, false, null, category);
    }

    public static SettingsData loadingState() {
        return new SettingsData(PlayerSettings.defaults(), true, null, null);
    }

    public static SettingsData error(String message) {
        return new SettingsData(PlayerSettings.defaults(), false, message, null);
    }

    public boolean hasError() {
        return error != null;
    }

    public boolean isLoading() {
        return loading && !hasError();
    }
}
