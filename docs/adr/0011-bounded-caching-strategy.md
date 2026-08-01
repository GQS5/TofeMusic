# ADR 0011: Bounded caching strategy

## Status
Accepted

## Context
Parsed songs are expensive to obtain (disk I/O plus parsing) and large in memory
(40,000+ notes is normal). Re-parsing on every play is wasteful and adds
latency to a common action. But retaining parsed songs indefinitely leaks
memory as the song library grows, and on a server hosting hundreds of songs an
unbounded cache would hold them all.

## Decision
`SongLibrary` caches parsed `Song`s in `SongCache`:

- an access-order `LinkedHashMap` with `removeEldestEntry`, so it is an LRU;
- bounded by `cache.max-songs` (default 64), configurable in `config.yml`;
- synchronized, because the cache is read from the loader thread and queried
  from API/command threads;
- tracking hits, misses, and evictions, exposed as `CacheStats` through
  `MusicAPI.getCacheStats()`.

`loadAsync` checks the cache first (a hit short-circuits parsing entirely), and
successful parses populate it. The blocking `load` variant checks the cache the
same way.

## Alternatives considered
- **No cache** (re-parse on every play). Rejected: repeated latency and I/O for
  the most common operation.
- **Unbounded map**. Rejected: memory grows without limit as the library grows.
- **Bounded map without LRU** (e.g., FIFO or first-in). Rejected: evicts songs
  players are actively using.

## Consequences
- Hot songs play with zero parse cost on repeat requests.
- Memory is bounded and predictable regardless of library size.
- Operators get visibility into eviction pressure via `CacheStats`.
- Cost: a synchronized critical section per cache operation (trivial — single
  map operations), and a config knob admins must set sensibly.
- Constraint: an evicted song is re-parsed on next use (correct, just slower).

## Rationale
The cache complements async loading ([ADR-0005](0005-async-single-flight-song-loading.md)):
async loading prevents stalls *while* parsing happens; the cache prevents
parsing from happening at all for hot songs. Bounded LRU gives the hit-rate
benefit of caching without unbounded retention, and the stats make the trade-off
visible to operators.

## Notes
Regression tests: `evictsOldestEntry` (LRU eviction) and `tracksHitsAndMisses`
(hit/miss/hit-rate accounting).
