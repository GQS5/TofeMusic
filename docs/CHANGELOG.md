# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Planned

- Polished end-user README for v1.0.0.

## [0.4.2] - 2026-08-01

### Fixed

- **`/music playlist remove` now works with multi-word and quoted playlist
  names** — the parser treated the second token as the position, so a name
  containing spaces (documented as supported) was rejected with a confusing
  "invalid position" error and the song was never removed. The position is now
  read from the last token and everything before it is joined into the name,
  matching how every other playlist action resolves names.

## [0.4.1] - 2026-08-01

### Changed

- **Duplicate songs are rejected at add time** — `/music playlist add` now
  refuses a song that is already in the playlist, comparing by the same
  normalized song id used everywhere else, so `Bad Apple`, `bad apple` and
  `bad apple.nbs` all count as the same song. The operation fails with the new
  typed `PlaylistResult.DuplicateSong` and the localized
  `playlist.errors.duplicate` message, and the stored playlist is left
  untouched.

## [0.4.0] - 2026-08-01

### Added

- **Playlist system** — `/music playlist` with create, delete, rename, list,
  show, add, remove, clear, play, stop, pause, resume, next, previous, shuffle,
  repeat, and status actions. See ADR-0014.
- **Persisted playlists** — playlists are stored as YAML files under
  `plugins/TofeMusic/playlists/`, written atomically by a dedicated daemon I/O
  thread, and survive restarts and song-library reloads. Names are
  case-insensitive and slugged to safe file names.
- **Automatic advancement** — when the current song finishes, the playlist
  advances to the next song on the engine owner thread (no extra scheduler).
  Repeat modes: `none` (stop at the end), `all` (wrap to the start), `one`
  (loop the current song until changed).
- **Shuffle** — per-playlist shuffle with the current song kept anchored; toggled
  per-playlist on/off.
- **Missing-song tolerance** — playlist entries whose song files were removed
  from disk are skipped forward at runtime; the on-disk playlist is never
  modified. Unknown songs are still rejected when added.
- **`tofemusic.playlist` permission** — defaults to `true`, implied by
  `tofemusic.admin`, with permission-filtered tab completion for playlist
  actions, names, and songs.
- **Playlist API and model** — `PlaylistAPI`, sealed `PlaylistResult`,
  `PlaylistListener` (started/song-changed/stopped/error events),
  `PlaylistInfo`, and the immutable `Playlist`/`PlaylistSnapshot` model. The
  coordinator listens to engine events (onStart/onFinish/onStop/onPause/
  onResume) and owns per-player runtime cursors (`ActivePlaylist`).
- **Async engine seam** — `PlaybackOwner` (a narrow playback interface with
  async methods) extracted from `MusicAPI`; `PlaybackDispatcher` gains
  `playAsync`/`pauseAsync`/`resumeAsync`/`stopAsync` plus a deterministic
  `advance(double)` test seam.
- **Tests** — 66 new headless JUnit tests for the model, YAML persistence,
  store I/O (including atomic writes and rename-with-file-move), the full
  coordinator stack (playback through the real engine, repeat/shuffle/skip/
  interruption/finish paths), and the playlist command parser/formatter/tab
  completion. 164 tests total, 0 failures, 2 runtime-gated skips.

### Changed

- `MusicAPI` now extends `PlaybackOwner`; async playback variants are the
  engine-facing surface, and the coordinator consumes only that narrow seam.
- `PlaybackDispatcher` adds deterministic `advance(double)` for tests.

### Fixed

- Renaming a playlist now also renames its file on disk (previously only the
  in-memory mapping moved).
- YAML values containing `#` inside double quotes are preserved (comment
  stripping now respects quotes).

## [0.3.2] - 2026-08-01

### Changed

- **Polished `/music reload` output** — reload now reports a short, structured
  summary instead of a single line: the song count before and after the scan
  (with how many were added/removed, or "(unchanged)"), confirmation that the
  parsed-song cache was refreshed, and whether any playback sessions are active
  (and unaffected).
- **Cache refresh on reload** — `/music reload` now clears the parsed-song cache
  so the `songs` folder is authoritative again: edited `.nbs` files are
  re-parsed on the next load instead of resolving from a stale cache entry.
  Active playback sessions are never interrupted; they keep the songs they are
  playing.
- **Explicit reload scopes** — `/music reload` keeps its default behavior and now
  also accepts an explicit `songs` or `all` scope (`/music reload songs`,
  `/music reload all`); any other scope shows a friendly usage error. Only the
  song library is reloadable at runtime — `config.yml` and `messages.yml` are
  read at startup and require a restart.
- **Tab completion** — `/music reload <Tab>` now suggests the `songs` and `all`
  scopes (permission-filtered, like every other subcommand).
- **Help** — `/music help` now shows `reload [songs]` as the reload syntax.

### Fixed

- A song removed from the `songs` folder could still be played from the cache
  after `/music reload`; reload now drops stale cache entries so removed songs
  correctly report as unknown.

### Added

- Regression tests for reload parsing (`songs`/`all`/unknown scopes), reload
  scope tab completion, the new reload summary formatter (unchanged vs. diff,
  cache line, active-session line), reload message keys, and `SongLibrary`
  rescan behavior (cache cleared; removed songs no longer resolve). 15 new
  tests (98 total, 0 failures, 2 runtime-gated skips).

## [0.3.1] - 2026-08-01

### Fixed

- **Song names with spaces** — `/music play` (and `/music info`) now treat
  everything after the subcommand as the song name, so `Bad Apple` plays
  `bad apple` instead of failing on the first word. Optional surrounding double
  quotes are stripped (`/music play "Bad Apple"`).
- **Matching already normalized** — case, surrounding whitespace, and the `.nbs`
  extension are ignored by the library's normalization; now covered by a
  regression test.
- **Tab completion** — song names containing spaces are inserted in full, and a
  leading quote typed by the player is tolerated when completing.

## [0.3.0] - 2026-08-01

### Added

- **User-facing command surface** — `/music play|stop|pause|resume|list|info|
  reload|help` built as a thin consumer of `MusicAPI` (see ADR-0013). The engine
  is untouched.
- **Permissions** — `tofemusic.use` plus per-subcommand nodes
  (`tofemusic.play`, `tofemusic.stop`, `tofemusic.pause`, `tofemusic.resume`,
  `tofemusic.list`, `tofemusic.info`, `tofemusic.reload`) and an all-inclusive
  `tofemusic.admin`. Player-facing nodes default to `true`; `reload` and `admin`
  default to operators only. `tofemusic.dev` still gates `/musicdev`.
- **Localizable messages** — `messages.yml` with `{placeholder}` substitution,
  code-side fallbacks, and `&` color codes, so all user-facing text is editable
  without recompiling.
- **Tab completion** — permission-filtered subcommand completion plus song-name
  completion for `play`/`info`.
- **Paginated song list** — `/music list [page]`, page size configurable via
  `commands.list-page-size` (default 10).
- **Per-song info** — `/music info <song>` shows title, author, length, tempo,
  note count, loop metadata, format, and cache status.
- **Help system** — `/music help` and `/music help <command>` with a footer.
- **Friendly error handling** — invalid subcommands, unknown songs, parse
  failures, and permission denials all produce localized messages; runtime
  failures are caught and logged, never thrown to players.
- **Command test suite** — 45 new headless JUnit tests for the parser, tab
  completion, formatters, and message localization (74 total, 0 failures, 2
  runtime-gated skips).
- **Documentation** — `docs/COMMANDS.md` (command/permission/message reference)
  and ADR-0013 (user-facing command surface); README updated for v0.3.0.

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
[Unreleased]: https://github.com/GQS5/TofeMusic/compare/v0.4.0...HEAD
[0.4.0]: https://github.com/GQS5/TofeMusic/compare/v0.3.2...v0.4.0
[0.3.2]: https://github.com/GQS5/TofeMusic/compare/v0.3.1...v0.3.2
[0.3.1]: https://github.com/GQS5/TofeMusic/compare/v0.3.0...v0.3.1
[0.3.0]: https://github.com/GQS5/TofeMusic/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/GQS5/TofeMusic/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/GQS5/TofeMusic/releases/tag/v0.1.0
