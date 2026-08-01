package com.tofemusic.stats;

/**
 * Signals a malformed statistics file. The message is a friendly,
 * message-key-safe reason (never a stack trace).
 */
public final class StatsFormatException extends RuntimeException {

    private final String reason;

    public StatsFormatException(String reason) {
        super(reason);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
