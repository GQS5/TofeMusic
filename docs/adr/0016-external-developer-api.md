# ADR 0016: External developer API (v1)

## Status
Accepted (Phase 8). Supersedes the "external integrations" part of
[ADR 0009](0009-public-api-boundary.md). ADR 0009 still describes the
internal engine facade.

## Context
Third-party plugins need to drive TofeMusic. ADR 0009 made `MusicAPI` "the
public contract", but:

- it lives next to the implementation and exposes engine types (`Song`,
  `PlaybackSession`, `LoopPolicy`);
- it was never registered for other plugins;
- it predates the Individual/Group modules, which own the playback policy.

The module services (`IndividualPlaybackService`, `GroupPlaybackService`,
`DefaultMusicService`) are well shaped, but they live in implementation
packages, use internal types, and are found through the internal
`ServiceRegistry`. A module reload replaces them, and nothing would warn an
external holder of the old instance.

## Decision
- A separate Gradle project `:api` holds the contracts in
  `com.tofemusic.api.v1` (`individual`, `group`, `defaultmusic`). It depends
  on the JDK only and is published as `com.tofemusic:tofemusic-api`. The
  plugin jar bundles the same classes.
- Discovery goes through Bukkit's `ServicesManager`: one `TofeMusicProvider`
  is registered on enable and unregistered on disable. The internal
  `ServiceRegistry` stays private.
- An internal bridge (`com.tofemusic.integration`) implements the contracts
  over the module services. Each handle is bound to one module activation.
  The registry notifies the bridge of changes; a handle whose module goes
  away is invalidated (its subscriptions cancelled) before availability
  listeners run, and it never becomes valid again.
- Results are sealed records with explicit reasons, including `UNAVAILABLE`,
  `PLAYER_OFFLINE`, `INVALID_WORLD` and `INTERNAL_ERROR`. Stages never
  complete exceptionally. Queries on a stale handle throw
  `ServiceUnavailableException`.
- Players and worlds are UUIDs. Online and loaded-world checks read
  concurrent sets maintained by events, so the API is safe from any thread on
  Folia.
- The major version is in the package name. The public surface is pinned by
  a test.

## Alternatives considered
- **Expose the module services directly.** Rejected: internal types leak,
  there is no stale-instance protection, and implementation packages would
  become a contract.
- **Expose `ServiceRegistry`.** Rejected: its `Class` keys are internal
  interfaces, and it has no availability model.
- **Bundle the API only inside the plugin jar.** Rejected as the only
  option: developers would compile against the implementation and could
  import internals by accident.
- **Put the contracts in the existing `com.tofemusic.api` package.**
  Rejected: that package already holds the engine-level facade, and moving
  it would rename internal interfaces for no gain.

## Consequences
- External plugins compile against a small, JDK-only jar, and stay correct
  across module reloads.
- The internal contracts gained only default methods (favorite add/remove,
  membership queries and events) and a registry change hook. No playback
  behaviour changed.
- Every new public method needs a pinned signature and a minor version bump.
