# Using the TofeMusic API from your plugin

This page shows how to add the API to a plugin's build, declare the
dependency in `plugin.yml`, and find TofeMusic at runtime. It covers a hard
dependency and a soft (optional) one. A complete plugin is in
[`examples/example-plugin`](../examples/example-plugin).

## 1. The API artifact

| Artifact | Contents | Dependencies |
| --- | --- | --- |
| `com.tofemusic:tofemusic-api:1.0.0` (`TofeMusic-API-1.0.0.jar`) | `com.tofemusic.api.v1.*` only: interfaces, records, enums | the JDK only (no Paper, no TofeMusic internals) |
| `TofeMusic-0.9.1-rc.1.jar` (the plugin) | the implementation **and** the same `com.tofemusic.api.v1` classes | Paper or Folia at runtime |

Your plugin **compiles against the API jar** and **runs against the classes
inside the TofeMusic plugin**. Never shade or relocate the API into your own
jar. Two copies of the classes would make `ServicesManager` lookups fail.

### Getting the artifact

The API is not published to a public repository yet. Build it locally from
the TofeMusic sources:

```
./gradlew :api:publishToMavenLocal     # installs com.tofemusic:tofemusic-api:1.0.0 in ~/.m2
# or
./gradlew :api:jar                     # api/build/libs/TofeMusic-API-1.0.0.jar (+ -sources, -javadoc)
```

No remote repository or credentials are configured in the build. Publishing
to a shared repository is a separate, explicitly authorized release step.

## 2. Gradle

```groovy
repositories {
    mavenCentral()
    mavenLocal()                                             // where publishToMavenLocal put the API
    maven { url = 'https://repo.papermc.io/repository/maven-public/' }
}

dependencies {
    compileOnly 'io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT' // or dev.folia:folia-api
    compileOnly 'com.tofemusic:tofemusic-api:1.0.0'               // compileOnly: never shade it
}
```

Or, without Maven Local:

```groovy
dependencies {
    compileOnly files('libs/TofeMusic-API-1.0.0.jar')
}
```

The API needs Java 21 or newer, which is the same requirement as TofeMusic.

## 3. `plugin.yml`

**Hard dependency.** Your plugin cannot work without TofeMusic:

```yaml
name: MyPlugin
main: com.example.myplugin.MyPlugin
api-version: '1.21'
folia-supported: true        # only if your plugin is Folia-safe
depend: [TofeMusic]
```

Bukkit enables TofeMusic first, so the provider is registered before your
`onEnable` runs.

**Soft dependency.** Music is an optional extra:

```yaml
softdepend: [TofeMusic]
```

TofeMusic is enabled before you when it is installed. Your plugin must still
start without it, and must not load any API class unless TofeMusic is
present (see §4.2).

## 4. Finding the API

### 4.1 Hard dependency

```java
import com.tofemusic.api.v1.TofeMusicProvider;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public final class MyPlugin extends JavaPlugin {

    private TofeMusicProvider tofeMusic;

    @Override
    public void onEnable() {
        RegisteredServiceProvider<TofeMusicProvider> registration =
                getServer().getServicesManager().getRegistration(TofeMusicProvider.class);
        if (registration == null || !registration.getProvider().apiVersion().isAtLeast(1, 0)) {
            getLogger().severe("TofeMusic with API 1.0+ is required.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        tofeMusic = registration.getProvider();
    }

    @Override
    public void onDisable() {
        tofeMusic = null; // and unsubscribe your listeners
    }
}
```

### 4.2 Soft dependency

Keep every API type behind one class that you load only after you have
checked that TofeMusic is present. Then your plugin never touches a missing
class.

```java
import org.bukkit.plugin.java.JavaPlugin;

public final class MyOptionalPlugin extends JavaPlugin {

    private Object musicHook; // typed as Object: no API class is loaded here

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().isPluginEnabled("TofeMusic")) {
            musicHook = MusicHook.create(this); // MusicHook is the only class that imports the API
        }
        if (musicHook == null) {
            getLogger().info("TofeMusic not found; music features are off.");
        }
    }
}
```

```java
import com.tofemusic.api.v1.TofeMusicProvider;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

final class MusicHook {

    private final TofeMusicProvider tofeMusic;

    private MusicHook(TofeMusicProvider tofeMusic) {
        this.tofeMusic = tofeMusic;
    }

    /** Returns null when TofeMusic is installed but has no compatible API. */
    static MusicHook create(Plugin plugin) {
        RegisteredServiceProvider<TofeMusicProvider> registration =
                plugin.getServer().getServicesManager().getRegistration(TofeMusicProvider.class);
        if (registration == null || !registration.getProvider().apiVersion().isAtLeast(1, 0)) {
            return null;
        }
        return new MusicHook(registration.getProvider());
    }

    boolean individualAvailable() {
        return tofeMusic.isEnabled() && tofeMusic.individual().isPresent();
    }
}
```

If TofeMusic can be enabled after you (a late plugin load), also listen for
Bukkit's `ServiceRegisterEvent` and `ServiceUnregisterEvent` for
`TofeMusicProvider`.

## 5. Checklist

- [ ] `compileOnly` the API; never shade it.
- [ ] `depend` or `softdepend` on `TofeMusic` in `plugin.yml`.
- [ ] Look the provider up through `ServicesManager`; check
      `apiVersion().isAtLeast(1, 0)`.
- [ ] Ask for the service you need (`individual()`, `group()`,
      `defaultMusic()`), and handle `Optional.empty()`: the other mode is
      active, or the module is disabled.
- [ ] Pass player UUIDs. Do not read a `Player` inside callbacks; hop with
      `player.getScheduler()`.
- [ ] Never `join()` or `get()` a returned stage on a server, region or
      entity thread.
- [ ] Keep a `default` branch when switching on API enums.
- [ ] Unsubscribe listeners in `onDisable`; re-subscribe when an
      `AvailabilityListener` reports the service back.
- [ ] Import only `com.tofemusic.api.v1.*`. Everything else in TofeMusic is
      internal.

## 6. The example plugin

`examples/example-plugin` (`TofeMusicExample`) demonstrates:

| Area | What it does |
| --- | --- |
| Discovery | finds the provider, checks the API version, logs the mode |
| Individual | `/tmexample play <song>`: plays for the sender and reports the result on the player's thread; `/tmexample stop` |
| Group | `/tmexample region <name> [playlist]`: inspects or creates a region around the sender, assigns the playlist, starts it; logs session and participant events |
| Default Music | `/tmexample world <playlist>` sets the sender's world playlist; `/tmexample source` shows the resolved playlist and what the sender hears |
| Lifecycle | re-subscribes when the Group service comes back; unsubscribes on disable |

It depends on the `:api` project and the Folia API only. The TofeMusic build
compiles it on every run, and a test checks that it imports nothing internal.
Build its jar with `./gradlew :example-plugin:jar`.
