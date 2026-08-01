# ADR 0003: Format-agnostic Song model

## Status
Accepted

## Context
TofeMusic reads `.nbs` files today, but the intended lifespan of the project
includes other sources: MIDI, JSON, future NBS versions, generated songs. If the
engine, cache, API, and commands were tied to NBS-specific structures, every new
format would require rewriting the core, and playback logic would be coupled to
one format's quirks.

## Decision
The engine consumes a pure, format-agnostic `Song` record:

- `id`, `metadata` (`SongMetadata`), `tempoMap` (`TempoMap`), `lengthTicks`,
- `layers` (`List<Layer>`), each layer holding `List<Note>`,
- `instruments` (`List<Instrument>`).

Parsing is isolated behind the `SongParser` interface (`format()`,
`extensions()`, `parse(songId, InputStream) → Song`). `NbsSongParser` is one
implementation. Nothing in the model or engine packages references NBS; the
format terminator for a parser is "produce a `Song`".

## Alternatives considered
- **Engine operating directly on NBS objects**. Rejected: couples playback to
  one format and blocks the format roadmap.
- **Parallel engines, one per format**. Rejected: duplicates playback logic and
  lets behavior drift.
- **A format-neutral internal model that still mirrors NBS naming**. Rejected:
  unnecessary; `Song` already expresses tempo, layers, notes, and instruments.

## Consequences
- New formats are additive: implement `SongParser`, register it, done. The
  engine, cache, API, and UI never change per format.
- Parsing is naturally separated from playback — different threads, different
  error model ([ADR-0005](0005-async-single-flight-song-loading.md)).
- Cost: each parser must translate its format's semantics into `Song`'s
  abstractions (e.g., a MIDI tempo track becomes a `TempoMap`).

## Rationale
Formats are the highest-velocity axis of a music engine. Sealing formats behind
`SongParser` keeps the core stable while the ecosystem grows, which is exactly
the property a "largest Minecraft music engine" needs to survive.

## Notes
`Song` defensively copies its list fields. Parser-side discipline (limits,
error types) is documented in [ADR-0006](0006-parser-limits-and-input-hardening.md).
