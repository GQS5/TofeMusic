package com.tofemusic.gui.input;

import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Bukkit-facing seam for text input: opens an anvil and delivers the typed
 * result. Submitting (clicking the result) invokes {@code onSubmit} with the
 * typed text; dismissing the anvil (Esc, click-outside) invokes {@code onCancel}.
 * Exactly one callback fires. All callbacks run on the player's entity thread.
 */
public interface AnvilPrompt {

    /**
     * Opens the anvil for the player. {@code title} is the window title and
     * {@code hint} is shown as lore on the rename item.
     */
    void open(Player player, String title, String hint, Consumer<String> onSubmit, Runnable onCancel);

    boolean isOpen(UUID playerId);

    void close(UUID playerId);
}
