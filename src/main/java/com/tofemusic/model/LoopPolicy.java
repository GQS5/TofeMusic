package com.tofemusic.model;

public record LoopPolicy(boolean enabled, int loopStartTick, int maxLoopCount) {

    public static LoopPolicy disabled() {
        return new LoopPolicy(false, 0, 0);
    }

    public static LoopPolicy fromFlag(boolean loop) {
        return new LoopPolicy(loop, 0, 0);
    }

    public static LoopPolicy fromMetadata(SongMetadata metadata) {
        if (metadata == null) {
            return disabled();
        }
        return new LoopPolicy(metadata.loop(), Math.max(0, metadata.loopStartTick()), Math.max(0, metadata.maxLoopCount()));
    }

    public boolean loopsForever() {
        return enabled && maxLoopCount <= 0;
    }

    public LoopPolicy {
        loopStartTick = Math.max(0, loopStartTick);
        maxLoopCount = Math.max(0, maxLoopCount);
    }
}
