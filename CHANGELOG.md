# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Planned

- End-user command surface (play/stop/pause/resume from chat).
- Polished end-user README for v1.0.0.

## [0.2.0] - 2026-08-01

### Added

- **Core playback engine** — tempo-accurate song playback with pause, resume,
  stop, looping, and natural finish, driven by wall-clock elapsed time with a
  bounded catch-up cap.
- **Dispatcher architecture** — all mutable playback state is owned by a single
  owner thread; commands, listeners, and API consumers interact through
  `submit`/`submitAsync`, eliminating race conditions.
- **Async loading** — songs parse on a dedicated `TofeMusic-SongLoader` daemon
  thread with single-flight deduplication, so parsing never stalls a region
  thread.
- **Parser hardening** — bounded `ParserLimits` (file size, note count, layer
  count, tick count) protect against crafted or corrupt NBS files exhausting
  memory.
- **Paper/Folia platform abstraction** — scheduling goes through a
  `PlatformScheduler` seam, selected at runtime, keeping both platforms
  first-class.
- **Public API** — `MusicAPI` with sealed result types (`SongLoadResult`,
  `PlaybackStartResult`), immutable `PlaybackSession` snapshots, and
  `PlaybackListener` callbacks.
- **Regression tests** — deterministic, headless JUnit 5 suite (29 tests)
  covering engine timing, concurrency invariants, lifecycle cleanup, parser
  limits, cache behavior, and model integrity.
- **Documentation** — architecture, contributing, development guide, testing,
  roadmap, and 12 Architecture Decision Records.

### Changed

- Playback state is now exposed only as immutable snapshots; the mutable
  `SessionState` cursor is confined to the engine package.
- Notes are dispatched in per-player batches instead of per-note scheduler
  tasks.
- Song caching is bounded by an LRU strategy with observable stats.

### Fixed

- Concurrent mutation of playback sessions (race conditions) eliminated by the
  single-owner dispatcher model.
- Sessions leaking after stop/quit are reaped and removed.
- Loop metadata (loop start tick, max loop count) is now honored by the engine.
- `Song.durationSeconds()` and tempo integration correctness.
- Unbounded parsing of hostile files is now rejected via parser limits.

## [0.1.0] - 2026-06-15

### Added

- Initial plugin skeleton.
- NBS parser and song model.

<!-- Update these URLs once the remote repository URL is known. -->
[Unreleased]: https://example.com/TofeMusic/compare/v0.2.0...HEAD
[0.2.0]: https://example.com/TofeMusic/compare/v0.1.0...v0.2.0
[0.1.0]: https://example.com/TofeMusic/releases/tag/v0.1.0
