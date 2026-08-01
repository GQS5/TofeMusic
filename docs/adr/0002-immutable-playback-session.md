# ADR 0002: Immutable PlaybackSession snapshots

## Status
Accepted

## Context
Commands, listeners, and API consumers need to read session state: current
state (`PLAYING`/`PAUSED`/...), position, progress, and notes played. If the
object handed out were the live mutable cursor, any caller could corrupt a
running session by calling a setter, and concurrent readers could see a
half-applied transition between "advance position" and "update pointers".

## Decision
`PlaybackSession` is a fully immutable value object. All eight fields
(`id`, `playerId`, `song`, `loopPolicy`, `startedAtMillis`, `state`,
`positionTicks`, `notesPlayed`) are final and exposed only through getters;
there are no setters and no mutable internal state. The engine produces a fresh
snapshot after every transition and on every read via `SessionState.snapshot()`.
Progress is derived (`positionTicks / lengthTicks`), never stored.

## Alternatives considered
- **Expose the mutable cursor as the "session"**. Rejected: external code could
  corrupt a running session directly.
- **Defensive copies on every read**. Rejected: copies diverge from live state,
  and "forgot to copy" is an easy, silent bug.
- **Copies only in the listener callbacks**. Rejected: commands and API readers
  also need a safe view, so the guarantee must live in the type itself.

## Consequences
- Callers cannot corrupt engine state; correctness is protected by the type, not
  by discipline.
- Listeners observe a consistent point-in-time view.
- Constraint: seeing progress requires re-fetching a fresh snapshot via
  `getSession`; an old snapshot does not move.
- Cost: one small allocation per read, negligible next to per-tick note dispatch.

## Rationale
Immutability-by-construction eliminates an entire class of bugs at near-zero
cost and is required to safely hand state across the API and listener
boundaries. This ADR concerns the immutable **view**; where mutation may live is
a separate decision ([ADR-0010](0010-session-state-internalization.md)).

## Notes
Guarded by the `snapshotIsImmutable` regression test, which advances the engine
and asserts an old snapshot is unchanged while a new one reflects progress.
