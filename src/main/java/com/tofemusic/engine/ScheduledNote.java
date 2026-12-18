package com.tofemusic.engine;

import com.tofemusic.model.Note;

/**
 * A note waiting to be sent to its player, tagged with the song tick it was
 * due at and the monotonic time it entered the backlog. The backlog keeps
 * these in FIFO order so a stall can never collapse several musical moments
 * into one instant: the queue drains over the next engine ticks instead.
 *
 * <p>{@code scheduledTick} is the musical tick and is diagnostic only: a loop
 * wrap legitimately produces lower ticks later, so it must never be used to
 * order the queue. {@code enqueuedAtNanos} (from {@link System#nanoTime}) is
 * what the backlog-age metric measures.
 */
public record ScheduledNote(Note note, double scheduledTick, long enqueuedAtNanos) {

    public static ScheduledNote of(Note note, long nowNanos) {
        return new ScheduledNote(note, note == null ? 0.0 : note.tick(), nowNanos);
    }
}
