# TofeMusic Roadmap

A phased plan for growing TofeMusic from its hardened core engine into one of
the largest Minecraft music engines — **without** undoing the architectural
decisions documented in [ARCHITECTURE.md](ARCHITECTURE.md). Each phase lists
goals, explicit non-goals, dependencies, and acceptance criteria. Phases are
ordered so that each builds on stable foundations; no phase may weaken the
single-owner concurrency model, the format-agnostic `Song` core, or Paper/Folia
parity.

Status legend: ✅ Completed · 🚧 In progress · ⬜ Planned

---

## Phase 1 — Core Engine ✅ *(Completed)*

The hardened, tested playback core described by ARCHITECTURE.md.

### Goals
- Format-agnostic `Song` model with tempo map, layers, notes, instruments.
- Single-owner playback engine (`PlaybackDispatcher` + `PlaybackEngine` +
  package-private `SessionState`) with immutable `PlaybackSession` snapshots.
- Correct looping via the single `LoopPolicy` model (loop start tick, max loop
  count, infinite).
- Bounded, catch-up-capped, batched tick loop with exactly one scheduler task.
- Asynchronous, single-flight song loading on a dedicated loader thread.
- Bounded LRU song cache with statistics.
- Adversarial parser hardening: `ParserLimits` (bytes/notes/layers/ticks),
  `LimitedInputStream`, version rejection, truncated-input handling.
- Public `MusicAPI` with sealed result types and typed `PlaybackListener`.
- Paper **and** Folia support through `PlatformScheduler`.
- Pure JUnit test suite (29 tests) covering engine, library, cache, parser,
  model, and sound-mapping drift.
- Live Folia smoke verification of the built jar.

### Non-goals
- No user-facing commands beyond the `musicdev` dev suite.
- No GUI, no playlists, no integrations.
- No non-NBS formats.

### Dependencies
- None (foundation phase).

### Acceptance criteria
- `./gradlew clean build` green: 29 tests, 0 failures (2 runtime-gated skips).
- Live Folia smoke passes: enable, async load of a 40k-note song without tick
  stalls, `info`/`reload`, clean shutdown.
- All CONTRIBUTING.md invariants hold and are enforced in review.

---

## Phase 2 — User Commands ✅ *(Completed)*

Turn the `musicdev` dev command into a real player-facing command surface.

### Goals
- A stable player command set (`/music play|stop|pause|resume|list|info|reload|
  help`) with permissions, tab completion, and localized/helpful output.
- Per-player song search (by name, partial match), correct async delivery on
  the entity thread.
- Nice-to-have: configurable default loop policy per command call.
- Keep `musicdev` as the privileged diagnostics tool.

### Non-goals
- No GUI yet (Phase 3).
- No playlist or queue semantics (Phase 4).
- No new engine behavior; commands consume `MusicAPI` only.

### Dependencies
- Phase 1 (completed).

### Acceptance criteria
- Every new command is thin: delegates to `MusicAPI`, delivers via
  `platform.runOnEntity`, uses sealed result types. ✅
- Tab completion filters by available songs. ✅
- Unit tests cover command logic factored into pure helpers. ✅
- Paper and Folia both compile; smoke test exercises `/music` end-to-end. ⬜ *(code review + `clean build` green; live smoke pending)*

### Notes
- The player command surface landed in **v0.3.0** and is fully documented in
  [COMMANDS.md](COMMANDS.md). See ADR-0013 for the design rationale.
- Remaining Phase 3+ goal: a configurable default loop policy per `/music play`
  call is a candidate follow-up (currently a non-goal until playlists land).
- Phase 2 is code-complete and tested; a live `/music` smoke test on Folia is the
  remaining verification before the phase is fully closed.

---

## Phase 3 — GUI ✅ *(Completed)*

Provide a visual interface for browsing, loading, and controlling playback.

### Goals
- Inventory a GUI option (web dashboard vs. in-game inventory/scoreboard UI),
  choose one, and implement it as a **client of `MusicAPI`**.
- Real-time now-playing, progress, and library browsing.
- Admin controls: play/stop/pause for any player, cache stats view.

### Non-goals
- No engine changes — the GUI must not require new engine internals.
- No playlist management (that belongs to Phase 4's data model).

### Dependencies
- Phase 2 (stable public command/UX patterns, permissions).
- Confirmed GUI technology compatible with Paper + Folia.

### Acceptance criteria
- The GUI is a pure consumer: no `engine.*` imports, only `api` + `model`
  snapshots.
- Uses async API + `PlaybackListener` (re-dispatching callbacks off the owner
  thread).
- Works on Paper and Folia; smoke-tested.
- Docs updated with the GUI's integration contract.

### Notes
- Landed across **v0.5.0** in a dedicated `gui` package following the
  GUI_ARCHITECTURE.md contract: pure menu model, thin Bukkit render adapter,
  `GuiManager`/`GuiController` composition root, and a live `/music gui`.
  The GUI was built through design + 9 implementation phases (framework,
  main menu, songs, search, favorites, playlist, statistics, settings, and a
  polish/UX/performance pass).
- **Non-blocking integration** (v0.5.0 release blocker): every GUI and overlay
  session read now uses `MusicAPI.getSessionAsync` → `submitAsync`, so no
  render path ever blocks the main/global thread on the playback owner thread.
  See [GUI_ARCHITECTURE.md](GUI_ARCHITECTURE.md).

---

## Phase 4 — Playlists ✅ *(Completed in v0.4.0)*

Add ordered, repeatable, and shuffleable collections of songs.

### Goals
- Playlist model (ordered list of song ids, repeat/shuffle modes) layered
  **above** the session engine — the engine continues to see one `Song` at a
  time.
- Queued next-song playback with gap-free handoff and listener events
  (`onSongChanged`/playlist progress).
- Per-playlist persistence (files) and `/music` playlist commands.

### Non-goals
- No mid-song seeking (a future Phase 7 feature).
- No cross-fading in this phase.

### Dependencies
- Phase 2 (player command surface to attach playlist commands to).
- Playlist sequencing must be a coordinator over `MusicAPI`, never inside
  `PlaybackEngine`/`SessionState`.

### Acceptance criteria
- Starting/stopping a playlist leaves the engine session map consistent
  (tested: `activeSessionCount` returns to 0 on stop).
- Playlist advance reuses the single scheduler; no new per-song tasks.
- Persisted playlists reload after `reloadSongs`.
- Deterministic unit tests for sequencing, repeat, and shuffle (seeded).

---

## Phase 5 — Integrations ⬜

Expose and consume TofeMusic from outside the plugin.

### Goals
- Public integration surface: stable `MusicAPI` (already in place) documented
  as the sole integration contract.
- Reference integrations to validate the contract: e.g. a Discord bot, a
  websocket/REST control surface, or another plugin calling `MusicAPI`.
- Integration auth/permission model (who may control whose playback).

### Non-goals
- No direct access to engine/cache internals for integrations.
- No new engine behavior beyond what integrations expose.

### Dependencies
- Phase 2 (stable public semantics).
- Phase 4 if integrations should control playlists.

### Acceptance criteria
- At least one reference integration works against `MusicAPI` + `PlaybackListener`.
- The integration never imports `engine.*` (enforced in its code review).
- API changes from integration experience are additive and documented.

---

## Phase 6 — Developer API ⬜

Turn the current `MusicAPI` into a polished, versioned developer API.

### Goals
- Stabilize and document the API contract (`MusicAPI`, result types, listener).
- API versioning story (`TofeMusicApi` exposed to plugins with a stable
  binary/interface version).
- Completeness: query (sessions, cache, songs), control (play/pause/resume/
  stop), events (all `PlaybackListener` transitions), and async patterns
  documented.
- Developer guides and examples (mirror DEVELOPMENT_GUIDE §9.5).

### Non-goals
- No engine internals in the public API.
- No new runtime features beyond what the API surface requires.

### Dependencies
- Phases 2 and 4 (API surface reflects real feature set).
- API stability review before declaring version 1.0.

### Acceptance criteria
- `MusicAPI` is the single documented way to interact; `TofeMusicPlugin
  .getMusicAPI()` is stable across the version.
- Every API method has JavaDoc stating threading semantics and return meaning.
- Sample plugin (against the API) in-repo, built and tested in CI.
- A breaking-change policy is written into CONTRIBUTING.md.

---

## Phase 7 — Performance Improvements ⬜

Systematically measure and then tune the hot paths.

### Goals
- JMH micro-benchmarks: engine tick throughput vs. note density, `SoundMapper`
  map, `TempoMap` lookups, `SongCache` hit-rate curves.
- Scenario benchmarks: N concurrent sessions; measure tick-latency percentiles
  and batch sizes.
- Load/memory benchmarks: parse-time and peak RSS across `ParserLimits` and
  `cache.max-songs`; leak check across repeated play/stop cycles.
- Targeted optimizations **without changing the architecture**: e.g. layered
  note batching, cache tuning, copy elision, SIMD-amenable note dispatch.

### Non-goals
- No micro-optimizations that obscure the single-owner model.
- No thread-count increases; the owner/loader thread model stays.

### Dependencies
- Phase 1 stability (baseline must be measured first).
- A committed benchmark baseline before any tuning is accepted.

### Acceptance criteria
- Benchmarks are reproducible in CI (`bench` gradle task, fails on >10%
  regression vs baseline, excluded from default build).
- At least one documented optimization yields a measured win with zero
  semantic change, guarded by the existing regression suite.

---

## Phase 8 — Future Formats ⬜
*(MIDI, JSON, and others)*

Prove the format-agnostic core by adding more ingest formats.

### Goals
- **MIDI parser**: convert MIDI (tempo map, tracks, note on/off, velocity) into
  `Song` — reusing `TempoMap.withChanges` for tempo tracks and instrument
  approximation into note-block sounds.
- **JSON parser**: a human-editable song format, also useful for generated
  songs and tests.
- Any future NBS version: extend `NbsSongParser` without touching the engine.
- CLI/bulk import tooling for the song directory.

### Non-goals
- No engine changes per format — the engine only ever sees `Song`.
- No format becomes a special case in the core.

### Dependencies
- Phase 1 (the `SongParser` seam — already the mechanism).
- Phase 7 if parsing large MIDI needs throughput work.

### Acceptance criteria
- Each new parser implements `SongParser`, enforces its own `ParserLimits`
  bounds, and ships adversarial tests (bounds, malformed input, truncation).
- Each produces a `Song` verified by engine tests (playback + loop).
- Live smoke test loads a MIDI/JSON song on Folia without stalls.
- Documentation updated: parser registration, format notes, known limitations.

---

## Phase 9 — Release Stabilization ✅ *(Completed in v0.5.0)*

The audit-and-fix pass that removes the last blockers to declaring a stable
release. Every blocker is first reproduced as a failing regression test, then
fixed without changing the architecture or the public API.

### Goals
- **Playlist start race** — same-song playlist starts and single-song manual
  next/previous must not clear the just-started `ActivePlaylist`. Fixed by
  reusing the existing restart-flag mechanism in `start`/`playAt`.
- **Non-blocking GUI reads** — overlay ticker and GUI action/ticker paths must
  never block on the playback owner thread. Added `getSessionAsync`
  (`submitAsync`) and routed every GUI/overlay read through it.
- **Fade vs playlist race** — `/music stop` with fade must clear the active
  playlist even when the song ends inside the fade window. The delayed fade
  action now also routes through `PlaylistAPI.stop`.

### Non-goals
- No architectural redesign — fixes reuse existing mechanisms (restart flag,
  `submitAsync`, coordinator stop semantics).
- No new features; the focus is proving the existing surface is stable.

### Acceptance criteria
- Full suite green: **733 tests, 0 failures, 0 errors, 9 skipped**. ✅
- Each of the three blockers reproduced red before the fix and green after
  (9 regression tests total). ✅
- No public-API or engine breakage; all existing behavior tests still pass. ✅
- This phase is the gate that makes **v1.0.0 Stable** approvable. ✅

---

## Phase 10 — GUI/UX Redesign Foundation ✅ *(Completed in v0.6.0-alpha)*

The first complete user-experience redesign, tracked as **Phase 15 & 15.1** in
[PHASE15_GUI_REDESIGN.md](PHASE15_GUI_REDESIGN.md).

### Goals
- Unified **6-row (54-slot)** layout: header row, fixed 21-slot content grid,
  dynamic context row, and a **permanent player bar** (45–52) on every screen.
- **Live transport state** — bar refreshed in real time from playback/playlist
  events plus a 1 Hz global ticker (status shows song + live progress).
- **Zero-flicker partial rendering** — `MenuPageDiff` rewrites only changed
  slots; live updates never rebuild the screen.
- Unified theme: shared accent, neutral frame materials, `IconRegistry`.
- Reworked Songs / Playlists / Playlist / Editor / Stats / Settings / Confirm
  views; page-size row removed (fixed 21-slot grid).
- **Phase 15.1 verification** — 13-test `LiveTransportRefreshTest` proving the
  refresh pipeline (per-state diff slots, no inventory reopen, sub-100 µs
  budget, no library-size scaling).

### Non-goals
- No playback engine changes, no API breaking changes, no new features.

### Dependencies
- Phase 9 (release stabilization) and the Phase 15 design doc.

### Acceptance criteria
- Full suite green: **757 tests, 0 failures, 0 errors, 9 skipped**. ✅
- Live transport verified across all states and multiple open GUIs. ✅
- Published as **v0.6.0-alpha**. ✅

---

## Phase 11 — Playback Experience: Queue & Now Playing ⬜ *(designed)*

The next-generation playback experience, designed in
[PHASE16_PLAYBACK_EXPERIENCE.md](PHASE16_PLAYBACK_EXPERIENCE.md) — design only,
not yet implemented.

### Goals (designed)
- A per-player **queue** (`QueueAPI`) as the single runtime sequencing model;
  playlists become templates that seed the queue.
- **Click grammar** — left / right / shift+left (play next) / shift+right (add
  to queue) consistent on every song-bearing row.
- Live **Now Playing** screen with the queue ("Up Next") rendered inside it.
- Better playlist workflow: add-to-playlist picker, save queue as playlist,
  in-place reorder in the Playlist view.
- Queue intentionally non-persistent; no engine or `MusicAPI`/`PlaylistAPI`
  breaking changes.

### Dependencies
- Phase 10 (the redesigned GUI this builds on) and the Phase 16 design doc.

### Acceptance criteria
- `QueueAPI` additive; `MusicAPI`/`PlaylistAPI`/`PlaylistListener` unchanged.
- Full suite green at every migration step.

---

## Cross-Phase Commitments

No phase may regress these invariants (from CONTRIBUTING.md §2):

1. Single owner for playback state; never bypass `PlaybackDispatcher`.
2. Immutable data across boundaries (`PlaybackSession` snapshots).
3. Format-agnostic core; formats are `SongParser` plugins producing `Song`.
4. Exactly one scheduler task; no per-player/per-song tasks.
5. Paper **and** Folia parity on every feature.
6. Every architectural bug ships with a regression test.
7. The public API never exposes engine internals.

Each phase's acceptance criteria are the gate before the next phase starts.
