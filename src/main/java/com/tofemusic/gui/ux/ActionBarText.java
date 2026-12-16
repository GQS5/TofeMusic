package com.tofemusic.gui.ux;

import com.tofemusic.model.PlaybackSession;
import com.tofemusic.model.RepeatMode;
import com.tofemusic.model.Song;

/**
 * Pure, thread-agnostic layout of the persistent action bar. All inputs come
 * from an immutable {@link PlaybackSession} snapshot, so this builder is
 * trivially testable and safe to call from any thread.
 *
 * <p>The rendered line follows the configured MiniMessage template with RGB
 * colors:
 * <pre>{@code
 * <#FFD54F>♪ {song}</#FFD54F> <#A5D6A7>{filled}</#A5D6A7><#8D8D8D>{empty}</#8D8D8D> <#FFB300>{current}/{total}</#FFB300>
 * }</pre>
 * The progress bar is exactly 10 blocks, filled with {@code █} and empty with
 * {@code ░}, clamped to the range [0, 10].
 */
final class ActionBarText {

    static final int BAR_LENGTH = 10;
    static final char FILLED = '\u2588';
    static final char EMPTY = '\u2591';

    private ActionBarText() {
    }

    /**
     * Number of filled blocks in [0, {@link #BAR_LENGTH}] for a progress in
     * [0, 1], clamping both ends so out-of-range values can never overflow the
     * bar.
     */
    static int filledBlocks(double progress) {
        if (progress <= 0.0) {
            return 0;
        }
        if (progress >= 1.0) {
            return BAR_LENGTH;
        }
        int blocks = (int) Math.round(progress * BAR_LENGTH);
        return Math.max(0, Math.min(BAR_LENGTH, blocks));
    }

    /** The filled substring of the bar for the given number of filled blocks. */
    static String filledBar(int filled) {
        filled = Math.max(0, Math.min(BAR_LENGTH, filled));
        return String.valueOf(FILLED).repeat(filled);
    }

    /** The empty substring of the bar for the given number of filled blocks. */
    static String emptyBar(int filled) {
        filled = Math.max(0, Math.min(BAR_LENGTH, filled));
        return String.valueOf(EMPTY).repeat(BAR_LENGTH - filled);
    }

    /** A dimmed loop marker, empty when the repeat mode is {@link RepeatMode#NONE}. */
    static String repeatMarker(RepeatMode mode) {
        if (mode == null || mode == RepeatMode.NONE) {
            return "";
        }
        return " <#8D8D8D>\u21ba</#8D8D8D>";
    }

    /** Formats a duration in seconds as {@code mm:ss} (e.g. {@code 01:42}). */
    static String formatDuration(double seconds) {
        long total = Math.max(0, Math.round(seconds));
        long minutes = total / 60;
        long secs = total % 60;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, secs);
    }

    private static String songName(Song song) {
        if (song == null) {
            return "";
        }
        if (song.metadata() != null && song.metadata().title() != null && !song.metadata().title().isBlank()) {
            return song.metadata().title();
        }
        return song.id() == null ? "" : song.id();
    }

    /**
     * Builds the full MiniMessage line for a session. {@code currentSeconds} is
     * the real playback position in seconds (see
     * {@code TempoMap#secondsFor}) and {@code totalSeconds} the song duration.
     * A non-{@code NONE} {@code repeat} appends a dimmed loop marker.
     */
    static String render(Song song, double currentSeconds, double totalSeconds, RepeatMode repeat) {
        double total = Math.max(1.0, totalSeconds);
        double progress = total <= 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, currentSeconds / total));
        int filled = filledBlocks(progress);
        String title = songName(song);
        // Titles are untrusted data; make sure angle brackets can't be parsed
        // as MiniMessage tags.
        String safeTitle = title.replace("<", "").replace(">", "");
        return "<#FFD54F>\u266a " + safeTitle + "</#FFD54F> "
                + "<#A5D6A7>" + filledBar(filled) + "</#A5D6A7>"
                + "<#8D8D8D>" + emptyBar(filled) + "</#8D8D8D> "
                + "<#FFB300>" + formatDuration(currentSeconds) + " / " + formatDuration(total) + "</#FFB300>"
                + repeatMarker(repeat);
    }

    /** Builds the line for a session, deriving timing from the session snapshot. */
    static String render(PlaybackSession session) {
        return render(session, RepeatMode.NONE);
    }

    /** As {@link #render(PlaybackSession)}, but with an explicit repeat mode. */
    static String render(PlaybackSession session, RepeatMode repeat) {
        if (session == null || session.getSong() == null) {
            return "";
        }
        Song song = session.getSong();
        double total = song.durationSeconds();
        double current = song.tempoMap().secondsFor(session.getPositionTicks());
        return render(song, current, total, repeat);
    }
}