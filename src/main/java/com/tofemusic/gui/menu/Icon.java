package com.tofemusic.gui.menu;

public record Icon(String key, boolean glowing) {

    public Icon {
        if (key == null || key.isBlank()) {
            key = "filler";
        }
    }

    public static Icon of(String key) {
        return new Icon(key, false);
    }

    public static Icon glowing(String key) {
        return new Icon(key, true);
    }
}
