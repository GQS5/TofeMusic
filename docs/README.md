# TofeMusic Documentation

This directory is the documentation home for TofeMusic. The top-level project
docs live in the repository root; this index links to everything.

## Architecture

- [ARCHITECTURE.md](../ARCHITECTURE.md) — design philosophy, layer
  responsibilities, the thread-ownership model, and the key decisions that
  shape the codebase.

## ADRs

Architecture Decision Records capture *why* each important decision was made,
what was considered, and what it costs.

- [docs/adr/](adr/) — 12 ADRs, numbered and chronological:
  - [0001-playback-dispatcher.md](adr/0001-playback-dispatcher.md)
  - [0002-immutable-playback-session.md](adr/0002-immutable-playback-session.md)
  - [0003-format-agnostic-song-model.md](adr/0003-format-agnostic-song-model.md)
  - [0004-single-loop-policy.md](adr/0004-single-loop-policy.md)
  - [0005-async-single-flight-song-loading.md](adr/0005-async-single-flight-song-loading.md)
  - [0006-parser-limits-and-input-hardening.md](adr/0006-parser-limits-and-input-hardening.md)
  - [0007-platform-abstraction-paper-folia.md](adr/0007-platform-abstraction-paper-folia.md)
  - [0008-batched-note-dispatch.md](adr/0008-batched-note-dispatch.md)
  - [0009-public-api-boundary.md](adr/0009-public-api-boundary.md)
  - [0010-session-state-internalization.md](adr/0010-session-state-internalization.md)
  - [0011-bounded-caching-strategy.md](adr/0011-bounded-caching-strategy.md)
  - [0012-regression-test-first-hardening.md](adr/0012-regression-test-first-hardening.md)

## Testing

- [TESTING.md](../TESTING.md) — testing strategy, tiers, coverage by area, and
  concurrency-testing approach.

## Development Guide

- [DEVELOPMENT_GUIDE.md](../DEVELOPMENT_GUIDE.md) — lifecycles (startup,
  loading, playback), the thread model, and the folder structure.

## Roadmap

- [ROADMAP.md](../ROADMAP.md) — planned phases and the path to v1.0.0.

## Contributing

- [CONTRIBUTING.md](../CONTRIBUTING.md) — the engineering contract and
  invariants every contributor must follow.
