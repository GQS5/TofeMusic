# ADR 0001: PlaybackDispatcher as the single owner of mutable engine state

## Status
Accepted

## Context
Playback state — the session map, per-session position, layer pointers, and
state transitions — is mutated from many entry points: command handlers, event
listeners, the tick loop, and API consumers. On Folia these run on different
threads; on Paper, commands and events run on the main thread while the plugin's
own tick also runs there. The original design stored sessions in a
`ConcurrentHashMap` and allowed direct mutation. Multi-field transitions such as
"check active → set PAUSED → fire listener" were not atomic, so a concurrent
command and tick advancement could observe or produce torn, inconsistent state.

## Decision
`PlaybackDispatcher` owns a single daemon thread named `TofeMusic-Playback` and
is the **only** public entry point into mutable engine state. Every engine
mutation — `play`, `pause`, `resume`, `stop`, `stopAll` — and the tick loop
itself is serialized onto that thread. The dispatcher exposes:

- `submit(Callable<T>)` — blocking, bounded by a 5-second timeout,
- `submitAsync(Callable<T>)` — returns a `CompletableFuture`,
- `execute(Runnable)` — fire-and-forget (used by tick submission).

`PlaybackEngine`'s mutating methods are package-private; only the dispatcher is
public. Commands, listeners, and API consumers submit work and never call engine
methods directly. Tick submissions are coalesced with a `tickPending` CAS flag so
at most one tick is ever queued.

## Alternatives considered
- **Fine-grained locking** (per-field, per-map). Rejected: multi-field
  transitions still need composite locks, and lock ordering invites deadlocks.
- **Optimistic concurrency / retry**. Rejected: complex, still racy, and the
  mutation rate does not justify it.
- **"Just use `ConcurrentHashMap`"**. Rejected: it makes individual map
  operations atomic but not the multi-field session transitions.

## Consequences
- State transitions are totally ordered; reads executed via `submit` also run on
  the owner thread, so they never observe a half-applied transition.
- One choke point where all correctness and thread-handoff rules are enforced.
- Cost: a bounded queue and a ≤5s worst-case blocking read. In practice the
  owner thread's per-tick work is sub-millisecond.
- Constraint: the owner thread must never call blocking `submit` on itself
  (self-deadlock); it uses `execute`/`submitAsync` or internal methods.

## Rationale
For a music engine the mutation rate is low (one tick per period, a command or
two per player) and each operation is tiny. Serializing onto one thread is
cheaper and far simpler than locking, and it makes race conditions structurally
impossible rather than merely unlikely.

## Notes
`SUBMIT_TIMEOUT_SECONDS = 5` in `PlaybackDispatcher`. The single platform
repeating task only ever calls `submitTick()`. Related: [ADR-0010](0010-session-state-internalization.md).
