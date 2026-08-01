package com.tofemusic.playlist;

/**
 * Signals an invalid playlist name or a malformed playlist file. The message
 * is a friendly, message-key-safe reason (never a stack trace).
 */
public final class PlaylistFormatException extends RuntimeException {

    private final String reason;

    public PlaylistFormatException(String reason) {
        super(reason);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
