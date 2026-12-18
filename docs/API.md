# TofeMusic Developer API (v1)

TofeMusic publishes a stable API that other plugins can use to drive its
music. This page covers what the API is, how to find it, and what it
guarantees. The detail is in these pages:

| Page | Covers |
| --- | --- |
| [API_INDIVIDUAL.md](API_INDIVIDUAL.md) | Personal playback per player (Individual mode) |
| [API_GROUP.md](API_GROUP.md) | Music Disco regions, SYNC and ON_ENTRY (Group mode) |
| [API_DEFAULT_MUSIC.md](API_DEFAULT_MUSIC.md) | Default Music outside regions (Group mode) |
| [API_THREAD_SAFETY.md](API_THREAD_SAFETY.md) | Threads, completion, callbacks, Folia rules |
| [API_VERSIONING.md](API_VERSIONING.md) | Versions, compatibility, deprecation, lifecycle |
| [EXTERNAL_PLUGIN_SETUP.md](EXTERNAL_PLUGIN_SETUP.md) | Gradle dependency, `plugin.yml`, hard and soft dependency |

A complete working plugin is in
[`examples/example-plugin`](../examples/example-plugin). The build compiles it
on every run, so it always matches the API.

## 1. What the API is

- **One package tree:** `com.tofemusic.api.v1` and its sub-packages
  `individual`, `group` and `defaultmusic`. Nothing else in TofeMusic is part
  of the contract.
- **JDK only:** the API classes depend on the JDK alone. They do not
  reference Bukkit, Paper, the playback engine or any internal TofeMusic
  class. A build check enforces this.
- **UUIDs, not live objects:** players and worlds are identified by UUID. No
  method takes or returns a `Player`, `World` or `Location`.
- **Immutable data:** every data type is a record or an enum, and every
  collection returned is unmodifiable.
- **Explicit results:** operations return sealed result types with a
  machine-readable reason for every failure. There are no ambiguous booleans,
  and no failure is reported as a success.
- **Non-blocking:** asynchronous operations return a `CompletionStage` that
  never completes exceptionally. Queries read memory and return at once.

```
 Your plugin ──► Bukkit ServicesManager ──► TofeMusicProvider
                                                │
                     ┌──────────────────────────┼──────────────────────────┐
                     ▼                          ▼                          ▼
          IndividualMusicService       GroupMusicService         DefaultMusicService
           (Individual mode)            (Group mode)               (Group mode)
                     │                          │                          │
     ════════════════╪══════════ API boundary (com.tofemusic.api.v1) ══════╪════
                     ▼                          ▼                          ▼
          Individual module            Group module (regions, SYNC / ON_ENTRY,
          (internal service)           Default Music) - internal services
                     └───────────── Playback engine (never exposed) ───────┘
```

Inside TofeMusic, an internal bridge (`com.tofemusic.integration`) implements
these interfaces on top of the module services. It adds argument checks,
online-player checks, result mapping and handle lifecycle. Playback behaviour
stays in the modules.

## 2. Discovering TofeMusic

TofeMusic registers one `TofeMusicProvider` with Bukkit's `ServicesManager`
while it is enabled, and unregisters it when it disables.

```java
import com.tofemusic.api.v1.Availability;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.TofeMusicProvider;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;

public final class TofeMusicHook {

    public static TofeMusicProvider find() {
        RegisteredServiceProvider<TofeMusicProvider> registration =
                Bukkit.getServicesManager().getRegistration(TofeMusicProvider.class);
        return registration == null ? null : registration.getProvider();
    }

    public static void describe(TofeMusicProvider tofeMusic) {
        System.out.println("API " + tofeMusic.apiVersion()
                + ", mode " + tofeMusic.activeMode().map(Enum::name).orElse("none"));
        for (ServiceType type : ServiceType.values()) {
            Availability availability = tofeMusic.availability(type);
            System.out.println(type + ": " + availability);
        }
    }
}
```

The provider tells you:

| Question | Method |
| --- | --- |
| Is TofeMusic enabled? | `isEnabled()` |
| Which mode is active? | `activeMode()` → `INDIVIDUAL` or `GROUP` |
| Which API version? | `apiVersion()` → `ApiVersion(1, 0, 0)` |
| Can I use service X, and if not, why? | `availability(ServiceType)` |
| Give me service X | `individual()`, `group()`, `defaultMusic()` → `Optional` |
| Tell me when services change | `addAvailabilityListener(...)` |

### Mode-specific services

Individual and Group are mutually exclusive. The operator picks one in
`config.yml`, and it stays fixed until the next restart.

| `availability(...)` | Individual mode | Group mode |
| --- | --- | --- |
| `INDIVIDUAL` | `AVAILABLE` | `INACTIVE_MODE` |
| `GROUP` | `INACTIVE_MODE` | `AVAILABLE` |
| `DEFAULT_MUSIC` | `INACTIVE_MODE` | `AVAILABLE` |

`MODULE_DISABLED` means the service belongs to the active mode, but its
module is disabled, failed to start or is reloading. `PLUGIN_DISABLED` means
TofeMusic is shutting down. A service that is not `AVAILABLE` is
`Optional.empty()`. The API never hands out a dummy implementation.

The internal `ServiceRegistry` and its class keys are not exposed. The
`ServicesManager` registration of `TofeMusicProvider` is the only supported
entry point.

## 3. Handles, lifecycle and stale references

A service handle is bound to one activation of its module.

- It stays valid until that module is disabled or reloaded, or TofeMusic
  shuts down. After that, `isAvailable()` returns `false` for good, even if
  the module comes back.
- On an invalid handle, operations complete with an `UNAVAILABLE` rejection,
  and queries throw `ServiceUnavailableException`. Nothing reaches a module
  that is gone.
- Listener subscriptions made through a handle are cancelled when the handle
  becomes invalid.
- When the module comes back, the provider returns a **new** handle. Fetch it
  again (it is cheap), or react to `AvailabilityListener` events.

```java
import com.tofemusic.api.v1.AvailabilityChange;
import com.tofemusic.api.v1.ServiceType;
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.TofeMusicProvider;

final class GroupWatcher {

    private Subscription availability;

    void start(TofeMusicProvider tofeMusic) {
        availability = tofeMusic.addAvailabilityListener((AvailabilityChange change) -> {
            if (change.service() == ServiceType.GROUP && change.becameAvailable()) {
                // The old handle is invalid; subscribe again on the new one.
                tofeMusic.group().ifPresent(group -> { /* re-register listeners */ });
            }
        });
    }

    void stop() {
        if (availability != null) {
            availability.unsubscribe();
        }
    }
}
```

## 4. Results and errors

| Situation | What you get |
| --- | --- |
| Invalid argument (null, blank, out of range) | `Rejected(INVALID_ARGUMENT)`, completed at once |
| Unknown world UUID | `Rejected(INVALID_WORLD)`, completed at once |
| Offline player | `Rejected(PLAYER_OFFLINE)`, completed at once |
| Module disabled, handle stale, plugin shut down | `Rejected(UNAVAILABLE)` from operations; `ServiceUnavailableException` from queries |
| Missing song, playlist or region | `UNKNOWN_SONG`, `PLAYLIST_NOT_FOUND`, `PLAYLIST_EMPTY`, `REGION_NOT_FOUND` |
| Bad region | `INVALID_NAME`, `INVALID_BOUNDS`, `OVERLAP`, `REGION_EXISTS`, `LIMIT_REACHED` |
| Disk write failed (change rolled back) | `STORAGE_FAILURE`, reported when the write fails |
| Unexpected internal exception | `Rejected(INTERNAL_ERROR)` with the message; the stage never fails |
| Stopped / paused / started / saved | A dedicated success record (`Stopped`, `Paused`, `Started`, `RegionSaved`, ...) |

**Immediate versus later failure.** Argument, availability, online-player and
world checks run before any work starts. Their rejections complete the stage
at once, on the calling thread. Failures found while the work runs (song not
in the library, a failed storage write, an engine refusal) complete the stage
later, on the TofeMusic thread that found them. See
[API_THREAD_SAFETY.md](API_THREAD_SAFETY.md).

Every result type has `isSuccess()`. Switch on the record type for details:

```java
import com.tofemusic.api.v1.individual.IndividualResult;

final class Describe {

    static String describe(IndividualResult result) {
        return switch (result) {
            case IndividualResult.Playing playing -> "playing " + playing.songId();
            case IndividualResult.Queued queued -> "queued at " + queued.position();
            case IndividualResult.Rejected rejected -> switch (rejected.reason()) {
                case UNKNOWN_SONG -> "no such song: " + rejected.detail();
                case PLAYER_OFFLINE -> "player is offline";
                case UNAVAILABLE -> "music service is restarting";
                default -> "failed: " + rejected.reason();
            };
            default -> result.toString();
        };
    }
}
```

Reason enums can gain constants in a minor version, so always keep a
`default` branch when switching on them.

## 5. What is not in the API

These stay internal, so they can change in any release:

- the playback engine, `PlaybackDispatcher`, `DispatchGate`, sessions
  (`IndividualSession`, `SyncRegionSession`, `OnEntryPlayerSession`);
- schedulers, `StorageManager`, the internal `ServiceRegistry` and
  `ModuleContext`;
- GUI classes;
- the older engine-level facade `com.tofemusic.api.MusicAPI` /
  `PlaylistAPI`. They expose internal engine types (`Song`,
  `PlaybackSession`, `LoopPolicy`) and were never registered for other
  plugins. They are now documented as internal. See
  [ADR 0016](adr/0016-external-developer-api.md).

## 6. Audit of the internal surface (Phase 8)

Before Phase 8, the module services were published only on the internal
`ServiceRegistry`. They were well shaped, but not safe to expose as they were:

| Internal type | Finding | Public counterpart |
| --- | --- | --- |
| `IndividualPlaybackService` | Good async results. But `setVolume`, `setSpeed`, `fadeIn` and `fadeOut` returned `void`, and `toggleFavorite` returned an ambiguous boolean. It exposed internal `RepeatMode` (`NONE`) and `PlayerStats` (with the frozen engine `CurrentPlayback`). No offline check. | `IndividualMusicService` with explicit results for every operation (`VolumeSet`, `FavoriteSet`, ...), public `RepeatMode.OFF`, `ListeningStats`, and `PLAYER_OFFLINE` |
| `IndividualResult` | Explicit, but had no `UNAVAILABLE` and no internal-error variant | public `IndividualResult` with both |
| `GroupPlaybackService` | Good results. But `regions()` returned `GroupRegion`, whose `with*` copy methods and name normalizer are internal. No membership queries, and no participant events. | `GroupMusicService` with `Region`, `RegionStatus`, `regionOf`, `participants`, `regionAt` and `MembershipChange` events |
| `GroupListener` | No participant events; registration could not be cancelled as a handle | public `GroupListener` plus `Subscription` |
| `DefaultMusicService` | `resolve` returned the nested internal `DefaultMusicResolver.Resolution`. `currentSource` exposed the internal transition generation. `config()` exposed the parser helpers. | `Resolution`, `MusicSource`, `DefaultMusicSettings` |
| `ServiceRegistry` | `Class`-keyed lookup of internal interfaces, with no lifecycle notification | not exposed; replaced by `TofeMusicProvider` on `ServicesManager` |
| `ModuleContext` | Module-internal | not exposed |
| `MusicAPI` / `TofeMusicApi` | Returns engine objects (`Song`, `PlaybackSession`) | not exposed; documented as internal |

The internal contracts were extended, never changed. Phase 8 added these
default methods, which existing callers do not need to know about:

- `IndividualPlaybackService.addFavorite` and `removeFavorite`;
- `GroupPlaybackService.regionOf` and `membersOf`;
- `GroupListener.onMembershipChanged`;
- `ServiceRegistry` change listeners.

## 7. Runtime verification status

The API contract is covered by unit and module-integration tests: discovery,
modes, module disable and re-enable, shutdown, stale handles, results,
listeners and callback threads. See [TESTING.md](TESTING.md).

Testing on a real Paper or Folia server, and against a separately built
external plugin, is part of final release verification. It has not been done
yet.
