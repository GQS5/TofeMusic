# ADR 0004: Single LoopPolicy source of truth

## Status
Accepted

## Context
Loop behavior previously existed in two places: boolean flags passed to play
calls, and loop fields in `SongMetadata` (`loop`, `maxLoopCount`,
`loopStartTick`). The engine honored only the boolean flag and ignored the
metadata. The result was that a file declaring a loop start tick replayed the
intro on every repeat, and the two models could drift. Two representations of
one concept are inherently unstable.

## Decision
`LoopPolicy` is the single model object for looping: `(enabled, loopStartTick,
maxLoopCount)` with factories:

- `fromMetadata(SongMetadata)` — the song's own loop definition,
- `fromFlag(boolean)` — command-line intent (loop whole song or not),
- `disabled()` — explicit no-loop.

`loopsForever()` is `enabled && maxLoopCount <= 0`. The engine is the only
consumer and honors both metadata fields:

- `loopStartTick`: layer pointers reset to the first note ≥ start tick, so the
  intro (tick < start) plays once, not on every repeat.
- `maxLoopCount`: the session finishes after exactly N loops; 0 means infinite.

## Alternatives considered
- **Keep boolean flags and reconcile with metadata at call sites**. Rejected:
  two sources of truth that drift; the call-site reconciliation is easy to skip.
- **Loop state only in metadata**. Rejected: command intent (e.g., force loop)
  has no home.
- **Loop state only in flags**. Rejected: discards file-authored loop data.

## Consequences
- One object, one set of semantics, everywhere.
- Metadata-driven looping actually works (a file that defines a loop start tick
  is honored).
- Cost: play calls take a `LoopPolicy` instead of a boolean — a small API
  surface change that buys coherence.

## Rationale
Loop start and loop count are intrinsic properties of a song's definition, so
they belong in the model. A single source of truth removes the drift bug class
entirely rather than patching its current instance.

## Notes
Regression tests: `loopHonoursLoopStartTickWithoutReplayingIntro`,
`loopHonoursMaxLoopCountThenFinishes`, `loopWrapsWholeSongInfinitely`, plus the
parser's `parsesLoopMetadata` for round-tripping file-authored loop fields.
