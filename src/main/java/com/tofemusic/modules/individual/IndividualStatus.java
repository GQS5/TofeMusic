package com.tofemusic.modules.individual;

import com.tofemusic.model.PlaybackState;
import com.tofemusic.model.RepeatMode;

import java.util.List;

/**
 * Immutable snapshot of one player's Individual session: what is playing, the
 * queue behind it, the live controls and the persistent preferences.
 *
 * @param currentSong     the song the session is on, or null when idle
 * @param state           the last known playback state of the session
 * @param repeat          the session repeat mode (OFF / ONE / ALL)
 * @param volume          persisted volume, 0-100
 * @param speed           persisted playback speed multiplier
 * @param queue           the songs waiting behind the current one, in order
 * @param historySize     how many songs can be reached with Previous
 * @param favorite        whether the current song is in the player's favorites
 * @param listeningMillis total listening time from the shared statistics
 * @param lastError       the last failure detail, or null
 */
public record IndividualStatus(String currentSong, PlaybackState state, RepeatMode repeat,
                               int volume, double speed, List<String> queue, int historySize,
                               boolean favorite, long listeningMillis, String lastError) {

    public IndividualStatus {
        state = state == null ? PlaybackState.STOPPED : state;
        repeat = repeat == null ? RepeatMode.NONE : repeat;
        queue = queue == null ? List.of() : List.copyOf(queue);
        historySize = Math.max(0, historySize);
        listeningMillis = Math.max(0L, listeningMillis);
    }

    public boolean isActive() {
        return currentSong != null;
    }
}
