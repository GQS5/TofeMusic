package com.tofemusic.gui;

public record GuiSettings(
        boolean enabled,
        GuiOverlayStyle overlayStyle,
        long nowPlayingTimeoutMillis,
        int pageSize) {

    public GuiSettings {
        pageSize = Math.max(1, pageSize);
    }
}
