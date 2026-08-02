# ADR 0014: Playlist sequencing as a coordinator over the playback owner

## Status
Accepted

## Context
TofeMusic's roadmap Phase 4 adds ordered, repeatable, shuffleable collections of
songs. The engine is deliberately single-song: `PlaybackEngine`/`SessionState`
own exactly one `Song` at a time per player, with no queue semantics
([ADR-0004](0004-single-loop-policy.md), ROADMAP Phase 1). The architectural
constraint is that sequencing must never leak into the engine — the engine must
keep seeing one `Song` at a time, and the single-owner concurrency model must
stay intact.

Two design tensions surfaced:

1. **Where does the cursor live?** A playlist is per-player mutable state
   (current index, repeat, shuffle, effective order) that advances from two
   directions: player commands (region thread) and engine completion events
   (owner thread). It must not join the engine's session state, yet it must be
   safe to mutate from both threads.
2. **How does a playlist advance?** The obvious answer — schedule the next song
   on a timer — breaks the "one scheduler task" invariant
   ([ADR-0012](0012-regression-test-first-hardening.md)). The engine already
   fires `onFinish` on the owner thread; advancement should ride that, not a new
   task.

## Decision
Introduce a **`com.tofemusic.playlist` package** layered strictly above the
engine, built on a new narrow seam:

- **`PlaybackOwner`** — a narrow playback interface (async `playAsync`/
  `pauseAsync`/`resumeAsync`/`stopAsync`, `loadSong`, `getSession`,
  `listSongs`) extracted from `MusicAPI`, which now extends it. The coordinator
  consumes only this seam; it can never see the engine or cache objects.
- **`PlaylistCoordinator`** — implements `PlaylistAPI` and implements
  `PlaybackListener`. It owns the per-player `ActivePlaylist` cursors and drives
  `playAt` chains over `PlaybackOwner`. `onFinish` advances the playlist to the
  next song **on the owner thread**, so no per-song scheduler task exists. It
  also handles foreign-song interruption (`onStart` of a song that is not the
  cursor's current song stops the playlist) and missing-song skipping
  (unplayable songs are skipped forward without modifying the stored playlist).
- **`ActivePlaylist`** — a synchronized runtime cursor per player. It tracks the
  persisted order plus an effective order (shuffle), the current index, repeat
  mode, state, and a fresh-start flag. Every mutation is synchronized because
  it is touched from both the region and owner threads. Shuffle toggles keep the
  current song anchored at its cursor position.
- **Persistence** — `PlaylistStore` (dedicated `TofeMusic-PlaylistIO` daemon
  thread, atomic temp-file writes, case-insensitive names, slugged file names),
  `PlaylistYaml` (deterministic hand-rolled YAML subset), `PlaylistNames`
  (name validation and safe file-name slugging).
- **API/model** — `PlaylistAPI`, sealed `PlaylistResult`, `PlaylistListener`
  (`onStarted`, `onSongChanged`, `onStopped`, `onError`), immutable
  `Playlist`/`PlaylistEntry`/`PlaylistRepeat`/`PlaylistSnapshot` model classes.
- **Commands** — `/music playlist <action>` implemented in the existing
  `command` layer as a pure parser/formatter pair, routed through
  `MusicCommand`, gated by a new `tofemusic.playlist` permission.

Repeat semantics: `NONE` stops at the end (the engine keeps the finished
session; the coordinator reports the STOPPED snapshot for status), `ALL` wraps
to the first song, `ONE` plays the current song with an enabled loop until the
mode changes (changing repeat restarts the current song with the new policy).
Every `playAt` chain re-checks the cursor identity before committing, so a
concurrent `stop`/`next` never plays a stale song.

## Alternatives considered
- **Add sequencing inside `PlaybackEngine`/`SessionState`.** Rejected: violates
  the Phase 1 architecture and ADR-0004; couples the real-time loop to a queue
  it does not need, and makes the engine harder to reason about and test.
- **Drive advancement from the existing repeating task.** Rejected: adds a
  bookkeeping cost to every tick and reintroduces timing jitter; `onFinish`
  already gives the exact handoff moment on the owner thread for free.
- **Expose `MusicAPI`'s full surface (sync methods included) to the
  coordinator.** Rejected: sync methods block on the owner thread and would
  invite owner-thread deadlocks; a narrow async `PlaybackOwner` makes the
  ordering contract explicit and testable.
- **Store playlists in `config.yml` or a single JSON file.** Rejected: one file
  per playlist keeps naming, renaming, and deletion trivial and avoids load-time
  merge conflicts; the YAML subset is hand-rolled to be deterministic and
  dependency-free.

## Consequences
- The engine is untouched by sequencing: it still sees one `Song` at a time and
  keeps exactly one scheduler task. All playlist behavior is a client of
  `PlaybackOwner`.
- Advancement happens on the owner thread via `onFinish`; the coordinator
  re-enters the dispatcher asynchronously (`playAsync`), so no blocking call is
  ever made on the owner thread.
- Playlists are persisted, reload after `/music reload`, and survive restarts.
- Player-facing behavior is cleanly defined: starting a plain song interrupts a
  playlist; starting a playlist interrupts plain playback; removed song files
  are skipped forward at runtime; unknown songs are rejected at add time.
- Cost: a new package plus a small seam (`PlaybackOwner`); discipline required
  to keep the coordinator off the engine and to never call blocking `submit`
  from owner-thread callbacks.
- Covered by deterministic tests: model, YAML round-trip, store I/O (including
  rename-with-file-move), and full coordinator scenarios through the real engine
  stack (repeat modes, shuffle anchor, missing-song skip, foreign-song
  interruption, finish-driven advancement) using `PlaybackDispatcher.advance`,
  a deterministic test seam added for this purpose.

## Notes
See `docs/COMMANDS.md` (playlist commands, permission, messages), the
`com.tofemusic.playlist` section of ARCHITECTURE.md, and
`docs/ROADMAP.md` Phase 4.

### Amendment (v0.5.0, release stabilization)
"Foreign-song interruption" must not fire for the coordinator's **own** restart:
starting a playlist whose first song equals the currently playing song (and
manual `next`/`previous` on a single-song playlist) used to clear the
just-started `ActivePlaylist`, because the engine's internal stop was reported
as an `onStop` whose song id matched the cursor. `start` and `playAt` now mark
the playlist as restarting via the existing `markRestarting()` flag (the same
mechanism repeat-toggle already used), `playAt`'s early return consumes it, and
`onStart` consumes it so a start with no prior session leaves no stale
suppression. The distinction is now explicit: an `onStop` is foreign only when
the coordinator did not trigger the restart. See ADR-0015 for the sibling
non-blocking-read decision.
