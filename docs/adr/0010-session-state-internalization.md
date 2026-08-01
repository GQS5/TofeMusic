# ADR 0010: SessionState internalization

## Status
Accepted

## Context
The mutable playback cursor — position in ticks, per-layer note pointers,
playback state, loops fired — is precisely the state that must never be touched
by more than one thread. If it were public, listeners, commands, or third-party
plugins could mutate it, silently breaking the single-owner invariant
([ADR-0001](0001-playback-dispatcher.md)) and reintroducing the races the design
eliminates.

## Decision
`SessionState` is package-private in `com.tofemusic.engine`. Its mutators
(`setPositionTicks`, `setLayerPointer`, `pause`, `resume`, `stop`, `finish`,
`loopFired`, `notePlayed`, ...) are invoked only by `PlaybackEngine` on the
owner thread. The only view exported to the rest of the system is the immutable
`snapshot()` method returning a `PlaybackSession`
([ADR-0002](0002-immutable-playback-session.md)).

## Alternatives considered
- **Public `SessionState` "for convenience"**. Rejected: exposes the exact
  mutation surface that must stay confined to one thread.
- **Expose the cursor through `MusicAPI`**. Rejected: makes the public API
  depend on mutable internals.
- **Defensive copies of the cursor on every read**. Rejected: diverging copies
  and easy-to-forget copies; the guarantee belongs in the visibility model, not
  in repeated care.

## Consequences
- The single-owner invariant is guaranteed by the type system: `SessionState`
  cannot even be referenced outside its package.
- Safe for listeners and API consumers by construction — they can never mutate
  playback internals.
- Engine internals are free to evolve without public API churn.
- Cost: code outside the engine reads state only via the dispatcher (a brief
  blocking `submit`), never by reaching into the cursor.

## Rationale
Encapsulation of mutation *is* the concurrency story. Making the cursor
package-private-by-construction is stronger than relying on review discipline,
and it directly protects the decisions in [ADR-0001](0001-playback-dispatcher.md)
and [ADR-0002](0002-immutable-playback-session.md).

## Notes
Distinct from ADR-0002: that ADR is about the immutable **view** consumers
receive; this one is about where mutation is allowed to live (inside the engine,
on the owner thread, invisible to the world).
