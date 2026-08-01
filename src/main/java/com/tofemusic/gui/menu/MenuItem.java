package com.tofemusic.gui.menu;

import java.util.List;

public record MenuItem(Icon icon, String name, List<String> lore) {

    public MenuItem {
        if (icon == null) {
            icon = new Icon("filler", false);
        }
        name = name == null ? "" : name;
        lore = lore == null ? List.of() : List.copyOf(lore);
    }

    public static MenuItem of(Icon icon, String name) {
        return new MenuItem(icon, name, List.of());
    }

    public static MenuItem of(Icon icon, String name, List<String> lore) {
        return new MenuItem(icon, name, lore);
    }
}
