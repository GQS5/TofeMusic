# API versioning, compatibility and lifecycle

## 1. Version numbers

The public API has its own version, separate from the plugin version. Read it
at runtime with `TofeMusicProvider.apiVersion()`; the artifact
`com.tofemusic:tofemusic-api` carries the same number.

| Part | Changes when | Example |
| --- | --- | --- |
| **major** | A contract breaks: a method or type removed or changed, a result variant added, or a documented behaviour changed (for example SYNC or ON_ENTRY semantics) | 1 → 2 |
| **minor** | Compatible additions: a new method with a default implementation, a new listener callback, a new failure reason, a new enum constant, a new query | 1.0 → 1.1 |
| **patch** | Documentation and behaviour fixes inside the documented contract | 1.0.0 → 1.0.1 |

The current version is **1.0.0**.

```java
import com.tofemusic.api.v1.ApiVersion;
import com.tofemusic.api.v1.TofeMusicProvider;

final class VersionGate {

    /** True when the server's TofeMusic offers everything written for API 1.0. */
    static boolean supported(TofeMusicProvider tofeMusic) {
        ApiVersion version = tofeMusic.apiVersion();
        return version.isAtLeast(1, 0);
    }
}
```

`isAtLeast(major, minor)` is true only for the **same** major version with an
equal or newer minor version.

## 2. The major version is in the package name

API 1.x lives in `com.tofemusic.api.v1`. A future API 2 would live in
`com.tofemusic.api.v2`. A plugin compiled against v1 then never links against
changed contracts by accident. TofeMusic may keep shipping v1 next to v2 for a
transition period.

The major version is raised only for a genuine breaking change. A larger
plugin release is not a reason to raise it.

## 3. What a minor version may add

Your code keeps compiling and running when TofeMusic adds:

- default methods on service and listener interfaces;
- new queries and new operations (with default implementations);
- new constants in the **reason** enums (`IndividualResult.Reason`,
  `GroupResult.Reason`, `DefaultMusicResult.Reason`), in `Availability`,
  `PlaybackState` and `MusicSource.Kind`;
- new helper methods on records.

For that reason:

- **Keep a `default` branch** when you switch on any enum from the API.
- **Do not implement** `TofeMusicProvider` or the service interfaces
  yourself, except as test doubles. New methods may be added to them.
- Listener interfaces are made to be implemented. Their new callbacks always
  have empty default bodies.

The set of **result variants** (the records permitted by each sealed result
interface) is fixed for a major version. A `switch` over the record types
keeps compiling within 1.x.

## 4. Deprecation and removal

1. A method or type that will go away is marked `@Deprecated` in a minor
   release. Its Javadoc names the replacement and the version it was
   deprecated in.
2. It keeps working for the rest of that major version.
3. It is removed only in the next major version (a new package).
4. Every deprecation and removal is listed in [CHANGELOG.md](CHANGELOG.md).

Nothing in 1.0 is deprecated.

## 5. How the build enforces this

- `api/src/test` and the root test suite check the boundary: API sources
  import only `java.*` and `com.tofemusic.api.v1.*`, and every public
  signature uses only JDK and API types.
- `src/test/resources/api-v1-signatures.txt` pins the whole public surface.
  `PublicApiCompatibilityTest` fails when a pinned signature is removed or
  changed. It also fails when a signature is added without being pinned, so
  the version bump is decided on purpose.
- The `:api:verifyApiBoundary` Gradle task runs before the API compiles and
  rejects any non-JDK, non-API import.

**To add something in a minor release:**

1. Add the method with a default implementation.
2. Append its line from `build/api-v1-signatures.current.txt` to the pinned
   file.
3. Raise `ApiVersion.CURRENT` and the API project version.
4. Document it with `@since 1.x`.
5. Add a CHANGELOG entry.

## 6. Module availability and handle lifecycle

| Event | Effect on your code |
| --- | --- |
| TofeMusic enables | `TofeMusicProvider` is registered with `ServicesManager`; the mode's services are `AVAILABLE` |
| A module is disabled | its handles become invalid **before** `AvailabilityListener`s hear `MODULE_DISABLED`; their subscriptions are cancelled |
| A module is reloaded | `MODULE_DISABLED` then `AVAILABLE`; old handles stay invalid; fetch new ones |
| TofeMusic disables | the provider is unregistered; every service reports `PLUGIN_DISABLED` once; all handles invalid; all subscriptions cancelled; the provider stays closed |
| TofeMusic enables again | a **new** provider is registered; look it up again |

An invalid handle never becomes valid again. An old reference can therefore
never look valid while it points at a module instance that is gone.

## 7. Listener subscription lifecycle

- `addListener(...)` and `addAvailabilityListener(...)` return a
  `Subscription`.
- `unsubscribe()` is idempotent and thread-safe. `Subscription` is
  `AutoCloseable`.
- TofeMusic cancels a subscription itself when its service becomes
  unavailable or TofeMusic disables.
- A cancelled subscription is never re-activated. Subscribe again on a new
  handle.
- Subscribing through an invalid handle returns an inactive subscription and
  registers nothing.
- Unsubscribe in your plugin's `onDisable`. That is required when your plugin
  can be disabled while TofeMusic keeps running.

## 8. The older internal facade

`com.tofemusic.api.MusicAPI` and `PlaylistAPI` (engine level, documented in
[ADR 0009](adr/0009-public-api-boundary.md)) are **internal**. They are not
registered for other plugins, they expose engine types, and they may change
in any release. `com.tofemusic.api.v1` replaces them as the external contract
([ADR 0016](adr/0016-external-developer-api.md)).
