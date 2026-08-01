# ADR 0006: Parser limits and input hardening

## Status
Accepted

## Context
`.nbs` files are untrusted: they are downloaded by server admins and users and
can be crafted or corrupt. NBS is a binary format whose header and note stream
carry counts that the reader must trust — note counts, layer counts, tick
counts, string lengths, and overall length. A hostile file can claim huge
counts, causing unbounded allocation (memory exhaustion) or an effectively
infinite parse loop. The parser also runs on its own thread, so it must be
bounded without help from the main process.

## Decision
Parsing is bounded in four dimensions by `ParserLimits`
(`maxFileBytes`, `maxNotes`, `maxLayers`, `maxTicks`; defaults 50 MB, 500k,
512, 1M — configurable via `config.yml` under `parser.*`):

- The raw stream is wrapped in `LimitedInputStream`, which aborts as soon as
  more than `maxFileBytes` has been read.
- Each count is checked the moment it is read: header version and layer count,
  per-tick tick count, per-note note count, and (in `NbsBinaryReader`) string
  lengths, which are capped at 1 MiB and rejected if negative.

Every violation throws `ParserException`, which the loader surfaces as a typed
`SongLoadResult.ParseFailed`. Limits are part of the parser contract: parser
constructors take a `ParserLimits` instance, so every future format enforces the
same discipline.

## Alternatives considered
- **Trust the file**. Rejected: an untrusted parser is a denial-of-service
  vector and a memory-safety hole.
- **Pre-validate the whole file, then parse**. Rejected: double I/O and still
  must bound the validation pass itself.
- **Rely on the JVM heap limit**. Rejected: an OOM kills the server, not a nice
  error, and doesn't bound CPU/parse time.

## Consequences
- Memory safety is a property of the parser's structure, not an accident.
- Oversized or corrupt files are rejected quickly with a typed, actionable
  error instead of crashing the process.
- Constraint: a valid-but-enormous song is rejected — acceptable, since such
  songs are impractical in-game anyway.
- Limits are tunable per server without code changes.

## Rationale
The parser is the security surface and the only place arbitrary bytes are
decoded. Bounding it there protects the whole process (including the loader
thread) regardless of who supplies the file. Putting limits in the parser
contract makes the guarantee apply to all current and future formats.

## Notes
Each bound has a dedicated rejection test: `rejectsOversizedFile`,
`rejectsExcessiveNoteCount`, `rejectsExcessiveLayerCount`,
`rejectsExcessiveTickCount`, plus `rejectsTruncatedFile` and
`rejectsClassicV0`.
