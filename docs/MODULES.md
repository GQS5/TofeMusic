# TofeMusic Module System

The Phase 2 core turns TofeMusic into a modular plugin: a small core owns
configuration, storage, services, commands and lifecycle, and every feature is
a module registered through it.

## Package layout

```
com.tofemusic.core
  TofeCore                 composition root: owns storage, services, commands, engine facade, modules
  ModuleEnvironment        the shared services handed to every module activation
  config/                  CoreConfig, ModuleConfigurationException
  module/                  ModuleId, ModuleDescriptor, ModuleState, TofeModule, ModuleManager, ...
  service/                 ServiceRegistry (internal service bus)
  storage/                 StorageManager, StorageDomain, YamlStore
  engine/                  MusicEngineService (+ native adapter), GroupSessionService contract
  command/                 CommandRegistry, CommandSpec, CommandSource, CommandInvocation
  mode/                    MusicMode, MusicModeService, ModuleSelection
com.tofemusic.modules
  individual/              Individual mode module
  group/                   Group mode module (Music Disco regions, sessions, Default Music)
```

Everything under `core` is the module API. Nothing under `core` imports a
module implementation, the GUI or the playback engine internals - a
source-level test (`CoreArchitectureTest`) enforces that.

## Module model

```java
public interface TofeModule {
    ModuleDescriptor descriptor();
    void onEnable(ModuleContext context) throws Exception;
    default void onDisable(ModuleContext context) {}
}
```

A `ModuleDescriptor` carries the identity and metadata:

| Field | Meaning |
| --- | --- |
| `id` | namespaced id, e.g. `tofemusic:individual` or `myteam:radio` |
| `name`, `version`, `description` | human-readable metadata |
| `dependencies` | modules that must be enabled first |
| `excludes` | modules that may never run at the same time |

`ModuleId` is always namespaced (`namespace:name`, lower case). Core modules
use the `tofemusic` namespace; third-party modules must use their own.

## Lifecycle

```
          register
             │
             ▼
          LOADED ──enable──▶ ENABLED ──disable──▶ DISABLED
             ▲                  │                  │
             │                  │ failure          │ enable
             │                  ▼                  │
             └── shutdown ──  FAILED ◀─────────────┘
```

| From | Operation | To | Notes |
| --- | --- | --- | --- |
| - | `register` | `LOADED` | metadata + factory only, nothing runs |
| `LOADED` / `DISABLED` / `FAILED` | `enable` | `ENABLED` | dependencies enabled first, fresh instance |
| `ENABLED` | `enable` | `ENABLED` | no-op |
| `ENABLED` | `disable` | `DISABLED` | refused while enabled dependents exist |
| `ENABLED` / `FAILED` | `reload` | `ENABLED` or `FAILED` | disable + fresh enable |
| any | `shutdownAll` | `DISABLED` | reverse dependency order, idempotent |
| any | failure | `FAILED` | partial activation already cleaned up |

Invariants:

- Every activation gets a **new module instance** from its factory; a reload
  never reuses the old objects.
- Every activation gets a **new `ModuleContext`**, closed exactly once.
- Double enable/disable/shutdown are no-ops.
- A module never enables or disables another module directly.

## Registration and enablement

```java
TofeCore core = new TofeCore(coreConfig, dataFolder, platform, musicAPI, fadeManager, logger);
core.register(IndividualModule.DESCRIPTOR, IndividualModule::new);
core.register(GroupModule.DESCRIPTOR, GroupModule::new);
core.start(); // enables the mode selected by the configuration
```

`enable(id)` enables missing dependencies first (dependencies-first order) and
rejects circular or missing dependencies. Exclusivity is checked against the
currently enabled modules: enabling `tofemusic:group` while
`tofemusic:individual` runs throws a `ModuleException` naming both.

## Exclusivity: Individual vs Group

Exactly one music mode must be enabled:

```yaml
modules:
  individual:
    enabled: true
  group:
    enabled: false
```

- both enabled → startup fails with a configuration error naming both;
- neither enabled → startup fails with a configuration error;
- the plugin never picks a mode or disables one silently.

The rule is expressed by the mode modules' `excludes` sets, not hard-coded in
the manager, so future helper modules simply declare no exclusions and are
unaffected.

## Failure policy

If a module fails while enabling (factory, `onEnable`, or a dependency):

1. its context is closed: tracked resources, commands and services are
   released;
2. the module becomes `FAILED` with a recorded `ModuleFailure(moduleId, phase, cause)`;
3. a `ModuleException` carrying that failure is thrown;
4. during startup the plugin logs it, shuts the core (and every already enabled
   module) down and disables itself - never a half-enabled server.

Reload failures follow the same path: the old activation is gone, the module
ends `FAILED`, and the error is reported. A `FAILED` module can be enabled
again once the cause is fixed.

## Services

```java
context.provide(MusicModeService.class, () -> MusicMode.INDIVIDUAL);
MusicModeService service = context.require(MusicModeService.class);
```

- A service type is provided by at most one module; a second registration is
  rejected (an external module can never override a core service).
- Disabling the owner removes all of its services, so `require` fails instead
  of returning a service from a disabled module.
- Services are looked up by type only.

## Resources

```java
context.resources().track(myCloseable);
context.resources().trackTask(task);
context.resources().onClose(() -> unregisterSomething());
```

Resources are closed in reverse order on disable/failure, each failure is
logged without hiding the others, and closing is idempotent. Cleanup runs
before the module's services are removed, so a cleanup callback may still use
them.

## Commands

A module registers commands through its scoped `ModuleCommands` surface. It
never sees another module's registrations and there is no owner parameter it
could point elsewhere:

```java
context.commands().register(CommandSpec.builder("radio")
        .description("Open the radio")
        .permission(Permissions.node("radio"))
        .playerOnly()
        .handler(invocation -> invocation.source().sendMessage("Radio opened"))
        .subcommand(new Subcommand("play", "Play a station", Permissions.node("radio", "play"),
                invocation -> { /* play */ }, CommandCompleter.options("jazz", "rock")))
        .build());
```

- Registrations are removed automatically when the module is disabled, fails
  or reloads (`ModuleContext.close`).
- Command names are globally unique; conflicts report both owners and the
  path. The plugin's own names (`music`, `musicdev`, `musicdisco`,
  `tofemusic`) are reserved. `musicdisco` is retired: it stays reserved only
  so no module can take it, and it points players to `/music disco`.
- Dispatch checks the sender rule (`ANY` / `PLAYER_ONLY` / `CONSOLE_ONLY`),
  the command permission and then the subcommand permission before running
  anything.
- `tofemusic.admin` and `tofemusic.*` imply every permission node
  (`Permissions.has`).
- Tab completion is permission- and sender-aware, prefix-filtered,
  de-duplicated and capped at 50; completers never execute the command.
- Help (`context.commands().help(source)`) lists only what the sender may use.
- The Bukkit adapter mirrors the registry into the server command map: module
  commands are registered under the `tofemusic:` namespace (and as plain
  `/name` when free), removed at runtime, and online players get a refreshed
  client command tree.

## Engine contract

Modules never see engine threads, sessions or internal state. They use
`MusicEngineService`:

```java
context.engine().play(playerId, songId, MusicEngineService.PlaybackOptions.looping());
context.engine().stop(playerId);
context.engine().status(playerId);
context.engine().snapshot();
context.engine().fadeOut(playerId);
```

`GroupSessionService` fixes the shape of future shared/independent group
sessions without implementing them yet.

The engine holds **one playback session per player**. Modules must therefore
treat a player's source as an exclusive slot; Group's Default Music
coordinates handoffs between its ambient source and region sessions instead of
layering them (see `GROUP.md` for the crossfade audit).

## Shared storage

`StorageManager` owns every module file under one root (`data/` by default):

| Domain | File |
| --- | --- |
| `SETTINGS` | `settings.yml` |
| `SONGS` | `songs.yml` |
| `PLAYLISTS` | `playlists.yml` |
| `REGIONS` | `regions.yml` |
| `FAVORITES` | `favorites.yml` |
| `STATS` | `statistics.yml` |
| `PLAYERS` | `players.yml` |
| `DEFAULT_MUSIC` | `default-music.yml` |

```java
YamlStore store = context.storage().store(StorageDomain.SETTINGS);
store.loadAsync().thenRun(() -> store.data().set("key", value));
store.saveAsync();
```

Guarantees:

- one daemon I/O thread; the server thread never waits on disk;
- writes are atomic (temp file + move);
- a file that cannot be parsed is **never** overwritten: its bytes stay, the
  last good in-memory data stays, the store reports `isCorrupt()` and saves are
  refused until a later load succeeds;
- load and save failures are explicit results, never silent empty configs.

## Creating a new module

1. Pick a namespaced id: `ModuleId.parse("myteam:radio")`.
2. Implement `TofeModule`:

```java
public final class RadioModule implements TofeModule {

    public static final ModuleDescriptor DESCRIPTOR = new ModuleDescriptor(
            ModuleId.parse("myteam:radio"), "Radio", "1.0.0",
            "Adds radio stations.", List.of(ModuleId.core("individual")), Set.of());

    @Override
    public ModuleDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public void onEnable(ModuleContext context) {
        YamlStore store = context.storage().store(StorageDomain.SONGS);
        context.provide(RadioService.class, new RadioService(context.engine(), store));
        context.commands().register(CommandSpec.builder("radio")
                .description("Open the radio")
                .permission("myteam.radio")
                .handler(invocation -> invocation.source().sendMessage("Radio opened"))
                .build());
        context.resources().track(() -> { /* release anything else */ });
    }
}
```

3. Register it with the core before `start()`:
   `core.register(RadioModule.DESCRIPTOR, RadioModule::new);`
4. Add tests: lifecycle, failure cleanup, command removal, storage.

Third-party rules: use your own namespace, go only through `ModuleContext`,
declare dependencies/exclusions honestly, and never reach into engine
internals, other modules' services or files.

## Configuration

```yaml
modules:
  individual:
    enabled: true
  group:
    enabled: false
storage:
  directory: "data"   # relative to the plugin data folder
```

## Service consumers: the GUI (Phase 7)

The GUI reads module services through the core `ServiceRegistry` on every use
(`GuiServices`):

| Module | Services the GUI uses |
| --- | --- |
| Individual | `IndividualPlaybackService`: playback, queue, repeat, favorites, the new `progress(UUID)` read |
| Group | `GroupPlaybackService`, `DefaultMusicService`, and `GroupRegionSelection` (newly provided) |

The GUI gives no module special access. When a module is disabled, its
services disappear:

- the player menu falls back to the managed or idle view;
- an open admin menu closes on the next tick.

## External consumers: the public API (Phase 8)

Other plugins reach module services only through the public API
(`com.tofemusic.api.v1`, see [API.md](API.md)). The internal registry is
never exposed. The bridge in `com.tofemusic.integration` looks services up in
`ServiceRegistry` on every call and listens for registry changes:

| Module state | Public API |
| --- | --- |
| Enabled | the mode's services are `AVAILABLE`; handles are bound to this activation |
| Disabled or failed | `MODULE_DISABLED`; existing handles are invalid and their listener subscriptions cancelled |
| Reloaded (new instance) | new handles; old handles stay invalid |
| Core shut down | `PLUGIN_DISABLED`; the provider is unregistered from `ServicesManager` |

A module needs nothing extra to take part. Publishing its service with
`context.provide(...)` and losing it on disable is all the bridge relies on.
Phase 8 added only compatible default methods to the module contracts:
`IndividualPlaybackService.addFavorite` and `removeFavorite`, and
`GroupPlaybackService.regionOf` and `membersOf`. It also added
`GroupListener.onMembershipChanged`. The Group module feeds that event
through a fan-out next to the Default Music membership observer, which still
runs first.
