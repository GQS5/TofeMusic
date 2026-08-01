package com.tofemusic.model;

public record SongMetadata(
        String title,
        String author,
        String originalAuthor,
        String description,
        double tempoTicksPerSecond,
        int timeSignature,
        boolean loop,
        int maxLoopCount,
        int loopStartTick,
        int formatVersion) {

    public SongMetadata {
        title = title == null ? "" : title;
        author = author == null ? "" : author;
        originalAuthor = originalAuthor == null ? "" : originalAuthor;
        description = description == null ? "" : description;
    }
}
