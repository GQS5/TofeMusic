# TofeMusic Documentation

This directory is the documentation home for TofeMusic. It holds the full
documentation set: architecture, engineering rules, testing, the roadmap, and
the Architecture Decision Records.

## Project overview

- [README.md](../README.md) — project overview and quick start (at the repository root).

## Usage

- [COMMANDS.md](COMMANDS.md) — full command, permission, and message reference for `/music`.

## Developer API (Phase 8)

- [API.md](API.md) - overview: discovery, availability, handles, results, and the audit of the internal surface.
- [API_INDIVIDUAL.md](API_INDIVIDUAL.md) - `IndividualMusicService`.
- [API_GROUP.md](API_GROUP.md) - `GroupMusicService`: regions, SYNC and ON_ENTRY.
- [API_DEFAULT_MUSIC.md](API_DEFAULT_MUSIC.md) - `DefaultMusicService`: precedence and sequential fades.
- [API_THREAD_SAFETY.md](API_THREAD_SAFETY.md) - threads, completion and callbacks (Paper and Folia).
- [API_VERSIONING.md](API_VERSIONING.md) - versions, compatibility, deprecation, lifecycle.
- [EXTERNAL_PLUGIN_SETUP.md](EXTERNAL_PLUGIN_SETUP.md) - Gradle, `plugin.yml`, hard and soft dependency.
- [GUI_PLAYER_GUIDE.md](GUI_PLAYER_GUIDE.md) - the player music menu (`/music gui`).
- [GUI_ADMIN_GUIDE.md](GUI_ADMIN_GUIDE.md) - the Music Disco and Default Music
  admin menu (`/music admin`).

## Architecture

- [ARCHITECTURE.md](ARCHITECTURE.md) — design philosophy, layer
  responsibilities, the thread-ownership model, and the key decisions that
  shape the codebase.
- [MODULES.md](MODULES.md) — the modular core: module lifecycle, failure
  policy, services, commands, shared storage and how to write a module.
- [INDIVIDUAL.md](INDIVIDUAL.md) — the Individual music module: player
  commands, permissions, queue/repeat semantics, storage integration and the
  developer API.
- [GROUP.md](GROUP.md) — the Group module and Music Disco: regions, SYNC and
  ON_ENTRY playback, repeat, Default Music (assignments, region priority,
  sequential fades), commands and the developer API.
- [GUI_ARCHITECTURE.md](GUI_ARCHITECTURE.md) — the in-game GUI design, its
  presentation-layer contract, and the non-blocking integration rules every
  view follows.
- [PHASE7_GUI.md](PHASE7_GUI.md) - Phase 7 GUI framework: sessions, holders,
  the action and lifecycle contract, refresh, and the Folia/Paper thread rules.
- [PHASE15_GUI_REDESIGN.md](PHASE15_GUI_REDESIGN.md) — the v0.6.0 6-row layout
  / permanent transport bar design (Phase 15 & 15.1).
- [PHASE16_PLAYBACK_EXPERIENCE.md](PHASE16_PLAYBACK_EXPERIENCE.md) — the planned
  queue + Now Playing design (Phase 16, not yet implemented).

## ADRs

Architecture Decision Records capture *why* each important decision was made,
what was considered, and what it costs.

- [adr/](adr/) — 16 ADRs, numbered and chronological:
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
  - [0013-user-command-surface.md](adr/0013-user-command-surface.md)
  - [0014-playlist-coordinator.md](adr/0014-playlist-coordinator.md)
  - [0015-non-blocking-session-reads.md](adr/0015-non-blocking-session-reads.md)
  - [0016-external-developer-api.md](adr/0016-external-developer-api.md)

## Testing

- [TESTING.md](TESTING.md) — testing strategy, tiers, coverage by area, and
  concurrency-testing approach.

## Development Guide

- [DEVELOPMENT_GUIDE.md](DEVELOPMENT_GUIDE.md) — lifecycles (startup,
  loading, playback), the thread model, and the folder structure.

## Roadmap

- [ROADMAP.md](ROADMAP.md) — planned phases and the path to v1.0.0.

## Contributing

- [CONTRIBUTING.md](CONTRIBUTING.md) — the engineering contract and
  invariants every contributor must follow.

## Project policies

- [CHANGELOG.md](CHANGELOG.md) — version history (Keep a Changelog).
- [SECURITY.md](SECURITY.md) — supported versions and security reporting.
- [SUPPORT.md](SUPPORT.md) — where to ask questions and report bugs.
- [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) — community standards.
