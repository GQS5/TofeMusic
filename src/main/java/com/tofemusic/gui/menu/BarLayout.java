package com.tofemusic.gui.menu;

import java.util.List;

/**
 * The permanent player bar's slots (47-50) as produced by {@link TransportBar}.
 * A view passes a {@code BarLayout} to {@code MenuPage.Builder.bar(...)}; the
 * builder asserts every built page carries the centred transport controls.
 */
public record BarLayout(List<MenuSlot> slots) {

    public BarLayout {
        slots = slots == null ? List.of() : List.copyOf(slots);
    }

    public static BarLayout empty() {
        return new BarLayout(List.of());
    }
}
