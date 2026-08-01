package com.tofemusic.parser;

/**
 * Hard caps applied while parsing a song so that crafted or corrupt files
 * cannot exhaust memory (unbounded note/layer/tick counts or oversized input).
 */
public record ParserLimits(long maxFileBytes, int maxNotes, int maxLayers, int maxTicks) {

    public static final ParserLimits DEFAULT = new ParserLimits(
            50L * 1024 * 1024,
            500_000,
            512,
            1_000_000);

    public ParserLimits {
        maxFileBytes = Math.max(1, maxFileBytes);
        maxNotes = Math.max(1, maxNotes);
        maxLayers = Math.max(1, maxLayers);
        maxTicks = Math.max(1, maxTicks);
    }
}
