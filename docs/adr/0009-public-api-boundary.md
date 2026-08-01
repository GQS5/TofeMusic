# ADR 0009: Public API boundary

## Status
Accepted

## Context
Commands today, and future GUI, playlist, and external integrations tomorrow,
need to interact with playback. If the public surface exposed the engine, the
cache, or mutable state, consumers would couple to internals: thread-safety
would become their problem, every internal change would break them, and failure
modes would be ambiguous. The earlier API returned empty `Optional`s in cases
that conflated "song not found" with "song failed to parse".

## Decision
`MusicAPI` is the sole public contract, implemented by `TofeMusicApi` as a thin
delegation layer over the dispatcher (playback) and library (songs/cache). The
API:

- exposes **no** engine, `SessionState`, `SongCache`, or `SongLibrary` objects;
- models outcomes with **sealed result types** — `SongLoadResult`
  (`Loaded`/`NotFound`/`ParseFailed`) and `PlaybackStartResult`
  (`Started`/`NotFound`/`ParseFailed`) — instead of ambiguous empty `Optional`s;
- returns immutable `PlaybackSession` snapshots and value types (`CacheStats`);
- makes long operations async (`CompletableFuture`), so callers never block a
  region thread;
- exposes observer callbacks via `PlaybackListener` (fired on the owner thread).

## Alternatives considered
- **Expose the engine directly**. Rejected: couples consumers to internals and
  to the single-owner threading rules.
- **Return `Optional` everywhere**. Rejected: cannot distinguish failure modes;
  callers guess.
- **Expose cache objects for direct manipulation**. Rejected: bypasses cache
  invariants and couples consumers to storage internals.

## Consequences
- Consumers are shielded from engine evolution; internals can change without
  breaking integrations.
- The compiler forces exhaustive handling of every typed outcome (sealed
  interface + Java 21 pattern matching).
- Async patterns prevent region-thread stalls from consumer-initiated loads.
- Cost: an extra delegation layer, and discipline about what crosses the
  boundary (only `model` and `api` types, `Optional`, collections, futures).

## Rationale
The API is the long-term contract for third parties and integrations. Keeping
internals out is what makes it stable; typed results make failure modes explicit
instead of guessed. This is the seam that lets the project grow consumers
without hardening the core ([ADR-0002](0002-immutable-playback-session.md)).

## Notes
Accessed via `TofeMusicPlugin.getMusicAPI()`. Where mutation is allowed to live
is documented in [ADR-0010](0010-session-state-internalization.md).
