package com.tofemusic.gui.input;

import java.util.function.Consumer;

/**
 * Pure outcome state for one anvil prompt: a click on the result slot calls
 * {@link #resolve} with the typed text, and the inventory-close event calls
 * {@link #close}, which fires exactly one of the two callbacks. Kept free of
 * Bukkit types so the submit/cancel/empty-input behavior is unit-testable.
 */
final class PromptSession {

    private final Consumer<String> onSubmit;
    private final Runnable onCancel;
    private boolean resolved;
    private String pendingText;

    PromptSession(Consumer<String> onSubmit, Runnable onCancel) {
        this.onSubmit = onSubmit;
        this.onCancel = onCancel;
    }

    void resolve(String text) {
        resolved = true;
        pendingText = text == null ? "" : text;
    }

    boolean resolved() {
        return resolved;
    }

    /** Fires the submit callback if the result slot was clicked, else cancel. */
    void close() {
        if (resolved) {
            onSubmit.accept(pendingText);
        } else {
            onCancel.run();
        }
    }
}
