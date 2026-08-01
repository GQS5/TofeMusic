package com.tofemusic.gui.view;

import java.util.List;

/**
 * Pre-formatted content for the generic {@link ConfirmView}. The GUI controller
 * builds one from the player's pending confirmation so the view stays a pure
 * render function over already-localized strings.
 */
public record ConfirmData(String title, String confirmLabel, String cancelLabel, List<String> lore) {

    public ConfirmData {
        title = title == null ? "" : title;
        confirmLabel = confirmLabel == null ? "" : confirmLabel;
        cancelLabel = cancelLabel == null ? "" : cancelLabel;
        lore = lore == null ? List.of() : List.copyOf(lore);
    }
}
