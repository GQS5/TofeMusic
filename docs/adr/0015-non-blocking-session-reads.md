# ADR 0015: Non-blocking session reads for GUI and overlay rendering

## Status
Accepted

## Context
The in-game GUI ([ADR-0013](0013-user-command-surface.md),
[GUI_ARCHITECTURE.md](../GUI_ARCHITECTURE.md)) and the now-playing overlay
render live playback state. They are driven from the scheduler: the overlay
ticker runs on the Paper main thread or the Folia global thread, and GUI
actions/tickers run on the entity thread. To draw a progress bar, a highlight,
or a now-playing line they need the current `PlaybackSession` snapshot.

The only public read was `MusicAPI.getSession()`, which submits a task to the
playback owner thread and **blocks up to 5 s** waiting for it
([ADR-0001](0001-playback-dispatcher.md)). Every GUI/overlay read therefore
blocked a region/main/global thread on the owner thread — the exact coupling the
architecture forbids. It was latent (the owner thread never stalled in
practice), but any future owner-thread delay would freeze the server's main
thread for the full timeout.

## Decision
Add a non-blocking read and make it the only read used by rendering paths:

- **`PlaybackDispatcher.getSessionAsync(UUID)`** — returns a
  `CompletableFuture<PlaybackSession>` via the existing `submitAsync` mechanism;
  the caller never waits.
- **`MusicAPI.getSessionAsync(UUID)`** — a new **default** method on the public
  interface, overridden in `TofeMusicApi` to delegate to the dispatcher. Making
  it a default keeps every existing implementer (and all test fakes) compiling.
- **Policy:** GUI and overlay code *must* read sessions through `getSessionAsync`.
  The blocking `getSession` remains available for command-thread reads
  (user-initiated `/music` commands), which are not hot paths. Continuations
  re-dispatch Bukkit work via `PlatformScheduler.runOnEntity` and are guarded by
  the existing render token / view checks so a late snapshot cannot render a
  stale page.

## Alternatives considered
- **Keep using blocking `getSession` in rendering paths.** Rejected: up to a 5 s
  main-thread stall whenever the owner thread is busy, violating the single-owner
  isolation contract of ADR-0001.
- **Event-sourced view model (cache `PlaybackListener` callbacks into a render
  state).** Rejected for this round: adds a second source of truth and staleness
  reasoning; `getSessionAsync` returns the same immutable snapshot with no extra
  state. Revisit only if rendering needs to scale far beyond one overlay + one
  open GUI per player.
- **Expose engine internals for direct reads.** Rejected: violates the
  [ADR-0009](0009-public-api-boundary.md) public-API boundary.

## Consequences
- No GUI/overlay path ever blocks on the playback owner thread; rendering
  latency no longer depends on owner-thread scheduling.
- The public API grows by one default method — **additive and non-breaking** for
  third-party implementers and test fakes.
- Continuations must be careful to re-dispatch to the correct thread and respect
  the stale-render token; a future read added without these guards would regress
  the design.
- The blocking `getSession` remains for command threads and is documented as such
  in ARCHITECTURE.md and [GUI_ARCHITECTURE.md](../GUI_ARCHITECTURE.md).
- Covered by regression tests: the dispatcher read is proven non-blocking while
  the owner thread is busy, and the overlay/stats tickers do not block on
  session reads.

## Notes
Recorded as part of the v0.5.0 release stabilization (the "blocking GUI session
reads" blocker). See ROADMAP Phase 9 and the `com.tofemusic.api` section of
ARCHITECTURE.md.
