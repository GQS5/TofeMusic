# ADR 0008: Batched note dispatch

## Status
Accepted

## Context
Playback advances by wall-clock elapsed time. After a stall — a GC pause, a
slow parse elsewhere, server lag — a session can be behind by many song ticks,
each of which may contain notes. If every note were dispatched as its own
scheduler task, a single engine tick could spawn hundreds of tasks. On Folia
each task is region/entity-scheduled and carries overhead, so this amplifies
bursts, degrades the scheduler, and can reorder work across players.

## Decision
Notes are dispatched in batches, not per note:

- `NotePlayer` exposes `playBatch(UUID playerId, List<Note>)`, replacing
  per-note `play(...)` calls.
- Each engine tick, `PlaybackEngine` collects due notes per player into one
  list and hands it to the note player once.
- `BukkitNotePlayer` schedules exactly one `runOnEntity` per player per tick
  and plays all notes in that batch, in list order.
- `MAX_CATCHUP_TICKS = 40` additionally caps how far a session may advance in a
  single engine tick, bounding worst-case batch size.

## Alternatives considered
- **One scheduler task per note**. Rejected: scheduling overhead and burst
  amplification scale with note volume.
- **One task per layer**. Rejected: still per-note-ish; doesn't bound bursts.
- **No catch-up cap** (advance by full elapsed time regardless). Rejected:
  unbounded batch sizes after a stall.

## Consequences
- Scheduling cost is O(active players) per tick, not O(notes) — cheap
  regardless of song density.
- Burst amplification is bounded by the catch-up cap; a 5-second stall cannot
  dump thousands of notes in one tick.
- Per-player note order is preserved within a batch (notes are collected in
  tick order, layers in order).
- Cost: a larger single task per player after a stall (bounded), and the engine
  must collect-then-dispatch rather than emit inline.

## Rationale
The engine's performance should scale with active sessions, not with the size of
the biggest song on the server. Batching plus a catch-up cap keeps worst-case
behavior bounded while preserving ordering — the two things playback correctness
requires.

## Notes
Regression test `catchUpIsCappedToPreventBursts`: a 5s stall yields at most
`MAX_CATCHUP_TICKS + 1` notes in one tick and the song still completes.
`CountingNotePlayer` in the test suite verifies batch sizes.
