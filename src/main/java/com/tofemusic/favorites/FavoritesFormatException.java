package com.tofemusic.favorites;

/**
 * Signals a malformed favorites file. The message is a friendly,
 * message-key-safe reason (never a stack trace).
 */
public final class FavoritesFormatException extends RuntimeException {

    private final String reason;

    public FavoritesFormatException(String reason) {
        super(reason);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
