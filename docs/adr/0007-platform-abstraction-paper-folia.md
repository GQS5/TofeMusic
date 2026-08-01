# ADR 0007: Paper/Folia platform abstraction

## Status
Accepted

## Context
TofeMusic targets both Paper and Folia (`folia-supported: true` in
`plugin.yml`). The two servers' threading models are incompatible: Paper
schedules plugin work on the main thread and allows touching entities from it;
Folia forbids cross-region access and requires that entity state only be
modified on the entity's own region thread. Bukkit's scheduler API is a Paper
world assumption and does not translate to Folia. Code written against one
platform breaks on the other, and per-feature branching would be unmaintainable
and easy to get wrong.

## Decision
All scheduling flows through the `PlatformScheduler` interface:

- `runRepeating(Runnable, periodTicks)` — the one playback tick,
- `runOnMain(Runnable)` — main/global work,
- `runOnEntity(Entity, Runnable)` — entity-scoped work, the sanctioned way to
  touch a player,
- `Task` — cancellable handle.

Two implementations exist: `PaperPlatformScheduler` maps to the Bukkit scheduler
(main thread) and `FoliaPlatformScheduler` maps to Folia's global and entity
schedulers. `Platforms.create(plugin)` selects the implementation at runtime by
class presence. The engine and commands depend only on the interface and never
on a server-specific thread model.

## Alternatives considered
- **Target only Paper**. Rejected: drops a first-class platform.
- **Target only Folia**. Rejected: drops the majority server.
- **Branch on platform at every call site**. Rejected: unmaintainable and easy
  to miss a branch.
- **Use `BukkitRunnable` everywhere**. Rejected: it is Paper main-thread-only
  and violates Folia region ownership.

## Consequences
- Paper and Folia are first-class with zero per-feature branching; a new
  feature only needs to schedule through the abstraction.
- Entity state is only touched via `runOnEntity`, which is safe on both.
- The engine has no platform-specific thread assumptions — a requirement for
  the single-owner model to hold on either server.
- Cost: one abstraction layer and one runtime detection call.

## Rationale
Thread-safety on Folia is a correctness requirement, not a performance nicety.
Centralizing platform-specific scheduling in one seam is the only maintainable
way to keep both platforms working, and it confines server-API churn to two
small classes.

## Notes
The single `runRepeating` call (the playback tick) lives in `PlaybackScheduler`
via the abstraction — see [ADR-0001](0001-playback-dispatcher.md).
