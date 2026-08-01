# ADR 0005: Async single-flight song loading

## Status
Accepted

## Context
Parsing a large `.nbs` file (e.g., 40,000+ notes) takes hundreds of
milliseconds. Done synchronously on a region or main thread, that freezes the
region for the duration — an unacceptable stall. Done per request without
deduplication, two players requesting the same song simultaneously cause two
full parses. The command flow also needs to remain responsive while a load is in
flight.

## Decision
`SongLibrary.loadAsync(songName)` parses on a dedicated daemon loader thread
named `TofeMusic-SongLoader`, via `CompletableFuture.supplyAsync`. Concurrent
requests for the same normalized song id share **one** in-flight future through
a `ConcurrentHashMap<String, CompletableFuture<SongLoadResult>>` single-flight
map; the entry is removed on completion. Results are typed
`SongLoadResult` (`Loaded`/`NotFound`/`ParseFailed`), and successful loads
populate the cache so later requests short-circuit. A blocking
`load(String)` variant remains for callers that explicitly accept blocking.

## Alternatives considered
- **Parse on the calling (region/main) thread**. Rejected: freezes the region.
- **Parse on the playback owner thread**. Rejected: stalls every session while
  one song loads — couples loading latency to tick latency.
- **Eager parse of all songs at startup**. Rejected: slow startup, wasted work
  for songs never played.
- **One future per request, no dedup**. Rejected: duplicate parses under
  concurrent load.

## Consequences
- No region/main-thread stalls from loading; tick latency is untouched.
- Concurrent requests for the same song cost one parse, not N.
- The command path is async end-to-end via `thenCompose` on the typed result.
- Cost: one extra daemon thread and the discipline of composing futures rather
  than blocking.

## Rationale
Loading is I/O- and CPU-heavy; playback is latency-sensitive. Placing them on
separate, single-purpose threads matches the project's thread-ownership rules
([ADR-0001](0001-playback-dispatcher.md)) and makes load latency independent of
playback latency. Single-flight makes concurrent access cheap, which is
expected behavior on a busy server.

## Notes
Regression tests: `loadAsyncParsesOffThreadWithSingleFlight` (asserts the *same*
future is returned for concurrent requests, exactly one parse, and the parse ran
off the caller thread), `loadAsyncDistinguishesNotFoundFromParseFailure`, and
`loadSynchronousBlockingVariantStillWorks`.
