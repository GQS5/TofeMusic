package com.tofemusic.api;

import com.tofemusic.model.PlaybackSession;

public interface PlaybackListener {

    default void onStart(PlaybackSession session) {
    }

    default void onPause(PlaybackSession session) {
    }

    default void onResume(PlaybackSession session) {
    }

    default void onStop(PlaybackSession session) {
    }

    default void onFinish(PlaybackSession session) {
    }

    default void onLoop(PlaybackSession session) {
    }
}
