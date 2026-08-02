package com.tofemusic.gui;

public record GuiSettings(
        boolean enabled,
        GuiOverlayStyle overlayStyle,
        long nowPlayingTimeoutMillis,
        int pageSize,
        boolean miniPlayerEnabled,
        int accentArgb,
        String frameMaterial) {

    public GuiSettings {
        pageSize = Math.max(1, pageSize);
        if (frameMaterial == null || frameMaterial.isBlank()) {
            frameMaterial = "black_stained_glass_pane";
        }
    }
}
