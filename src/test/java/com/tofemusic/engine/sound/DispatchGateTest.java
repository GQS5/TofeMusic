package com.tofemusic.engine.sound;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchGateTest {

    private final DispatchGate gate = new DispatchGate();
    private final UUID playerId = UUID.randomUUID();

    @Test
    void cancelInvalidatesEveryCapturedGeneration() {
        long captured = gate.current(playerId);
        assertTrue(gate.isCurrent(playerId, captured));

        gate.cancel(playerId);

        assertFalse(gate.isCurrent(playerId, captured), "a queued task must not play after the stop");
        long next = gate.current(playerId);
        assertEquals(captured + 1, next);
        assertTrue(gate.isCurrent(playerId, next), "new batches after the stop still play");
    }

    @Test
    void everyCancelBumpsTheGeneration() {
        long first = gate.current(playerId);
        gate.cancel(playerId);
        gate.cancel(playerId);
        assertEquals(first + 2, gate.current(playerId));
    }

    @Test
    void playersAreIndependent() {
        UUID other = UUID.randomUUID();
        long mine = gate.current(playerId);
        long theirs = gate.current(other);

        gate.cancel(other);

        assertTrue(gate.isCurrent(playerId, mine), "cancelling one player never silences another");
        assertFalse(gate.isCurrent(other, theirs));
    }

    /**
     * Deterministic schedule: a note has already passed the generation check
     * and is being sent when the stop arrives. The stop must wait for that one
     * note and then no further note may start - proving the check and the
     * sound share one critical section.
     */
    @Test
    void aStopArrivingMidBatchWaitsForTheNoteAndSilencesTheRest() throws Exception {
        long generation = gate.current(playerId);

        CountDownLatch firstNoteStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstNote = new CountDownLatch(1);
        CountDownLatch cancelReturned = new CountDownLatch(1);
        List<String> played = Collections.synchronizedList(new ArrayList<>());

        Thread entityThread = new Thread(() -> {
            for (int i = 0; i < 10; i++) {
                int index = i;
                boolean ran = gate.runIfCurrent(playerId, generation, () -> {
                    played.add("note-" + index);
                    if (index == 0) {
                        firstNoteStarted.countDown();
                        await(releaseFirstNote);
                    }
                });
                if (!ran) {
                    return;
                }
                if (index == 0) {
                    // The entity thread is preempted right after the first note.
                    await(cancelReturned);
                }
            }
        }, "entity-thread");
        entityThread.start();
        assertTrue(firstNoteStarted.await(2, TimeUnit.SECONDS), "the first note starts");

        Thread stopper = new Thread(() -> {
            gate.cancel(playerId);
            cancelReturned.countDown();
        }, "stopper");
        stopper.start();

        assertFalse(cancelReturned.await(100, TimeUnit.MILLISECONDS),
                "cancel must not return while a note that passed the check is still being sent");
        releaseFirstNote.countDown();
        assertTrue(cancelReturned.await(2, TimeUnit.SECONDS), "cancel completes after that note");

        entityThread.join(2000);
        stopper.join(2000);
        assertEquals(List.of("note-0"), played, "nothing may start after the stop returned");
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
