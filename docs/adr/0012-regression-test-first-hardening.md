# ADR 0012: Regression-test-first hardening

## Status
Accepted

## Context
The early codebase carried silent bugs that were expensive to find in the wild:
concurrent mutation of sessions (races), sessions leaking after stop/quit,
`Song.durationSeconds()` returning wrong values, loop metadata ignored by the
engine, and unbounded parsing of hostile files. For a long-lived commercial
plugin, a bug that corrupts server state or crashes a region is costly and hard
to reproduce after deployment.

## Decision
Every architectural fix ships with a **regression test that fails on the
pre-fix code and passes after it**, and the suite is engineered for
determinism:

- engine behavior is driven by explicit `advanceAll(deltaSeconds)` inputs — no
  wall-clock timing asserts, no sleeps;
- parsing is tested against bytes generated in memory (`TestSongs.writeNbs`);
- threading is validated structurally: the owner-thread name is asserted,
  concurrent loads are proven to share one future, and paused sessions are
  proven to consume no CPU;
- runtime-gated assertions (the live `org.bukkit.Sound` enum) are skipped via
  `assumeTrue` only where a server runtime is absent.

The suite currently covers engine timing and natural finish, pause/resume,
looping (infinite, loop-start, max-count), catch-up caps, session reaping,
CPU-free pausing, snapshot immutability, listener thread ownership, library
single-flight and typed results, cache LRU/stats, every parser limit plus
truncation and version rejection, tempo integration, and instrument-table drift.

## Alternatives considered
- **Manual smoke testing only**. Rejected: doesn't scale and doesn't protect
  against later regressions.
- **Stress testing only in production**. Rejected: too late, non-reproducible,
  and cannot prove ordering guarantees.
- **Tests that assert on real elapsed time**. Rejected: flaky and meaningless on
  loaded CI machines.

## Consequences
- The architecture's invariants are guarded by tests, not by memory — a future
  contributor who breaks the single-owner model or the loop semantics is caught
  in CI.
- Refactors are safe because the behavioral contract is pinned.
- Cost: test-authoring discipline and a modest maintenance surface (currently
  74 tests, 0 failures, 2 runtime-gated skips).

## Rationale
A commercial plugin's value rests on reliability, and the architecture's
choices — single owner, immutable snapshots, typed results, parser limits — are
precisely what makes these behaviors deterministically testable in pure JUnit.
Because the seams exist, the guarantee is cheap to maintain; the tests are the
acceptance criterion for every hardening fix.

## Notes
See CONTRIBUTING.md §2.9 ("every architectural bug requires a regression
test") and TESTING.md for the full strategy.
