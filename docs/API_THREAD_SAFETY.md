# API thread safety and asynchronous contract

This page is the binding contract for threads, completion and callbacks in
the public API (`com.tofemusic.api.v1`). It applies on Paper and on Folia.

## 1. The rules in one table

| Method kind | Sync / async | May be called from | Completion / callback runs on | Touches Player or Bukkit objects? | Safe from a Folia entity thread? |
| --- | --- | --- | --- | --- | --- |
| `TofeMusicProvider` methods | sync, non-blocking | any thread | — | no | yes |
| `MusicService.isAvailable()` | sync, non-blocking | any thread | — | no | yes |
| Operations returning `CompletionStage<...Result>` | async | any thread | the calling thread for immediate refusals; otherwise an internal TofeMusic thread (see §2) | no | yes |
| `IndividualMusicService.progress` | async | any thread | internal TofeMusic thread, or the caller if already known | no | yes |
| Individual synchronous operations (`setVolume`, `setSpeed`, `setRepeat`, `fadeIn`, `fadeOut`, `addFavorite`, `removeFavorite`) | sync, in memory | any thread | returns directly | no | yes |
| Queries (`status`, `queue`, `regions`, `regionAt`, `participants`, `assignments`, `resolve`, `currentSource`, ...) | sync, in memory | any thread | returns directly | no | yes |
| `addListener`, `addAvailabilityListener`, `Subscription.unsubscribe` | sync | any thread | — | no | yes |
| `GroupListener`, `DefaultMusicListener` callbacks | — | — | the thread that made the change (§3) | no (UUIDs and immutable data only) | they may run on one |
| `AvailabilityListener` callbacks | — | — | the thread that enabled or disabled the module: main thread (Paper), global region thread (Folia) | no | not an entity thread |

No API method blocks, waits for a future, or schedules work for you on a
Bukkit scheduler. No API method reads or changes a `Player`, `World`,
`Entity` or `Location`.

## 2. Completion

- **Never exceptional.** A returned stage always completes normally with a
  result. Failures are `Rejected(reason, detail)`. An unexpected internal
  exception becomes `Rejected(INTERNAL_ERROR, ...)`. You do not need
  `exceptionally(...)` for TofeMusic failures. Your own callback code can
  still throw, as with any `CompletionStage`.
- **Immediate refusals:** argument, availability, online-player and world
  checks run before any work. Their result is already complete when the
  method returns. A dependent stage (`thenAccept`, ...) then runs on the
  calling thread.
- **Real work completes where it finished:**
  - playback changes on TofeMusic's playback owner thread;
  - storage-backed changes (regions, Default Music assignments and settings,
    playlist reads) on the storage I/O thread;
  - in-memory queue edits and Group playback control at once.

  None of these is a player's entity thread. Treat the completion thread as
  **unspecified**.
- **Read-only stages:** returned stages are minimal: calling
  `toCompletableFuture().complete(...)` on one does not change what other
  dependents see.

## 3. Listener callbacks

Listeners run synchronously on the thread that made the change:

| Event | Thread |
| --- | --- |
| Region saved or deleted, Default Music assignment changed | storage I/O thread |
| Region session started or stopped by a command or the API | the caller (main or global thread for commands) |
| Region song advanced or failed | playback owner thread |
| Membership changed (enter, leave, quit) | the player's entity thread (Folia) / main thread (Paper) |
| Default Music source changed, playback problem | the player's entity thread or the playback owner thread |
| Availability changed | the main thread (Paper) / global region thread (Folia) |

Rules for your callbacks:

- **Keep them short.** Do not block, sleep, do I/O or wait on futures.
- **Do not touch** `Player`, entity or world state, even when you seem to be
  on a player's thread. On Folia it may be a different player's region.
- **Event data is immutable** and identifies players by UUID. Look the
  player up and schedule work yourself (see §4).
- An exception thrown by your callback is caught and logged by TofeMusic. It
  does not affect TofeMusic or other listeners.
- A cancelled subscription receives no further events, even when a callback
  was already queued internally.

## 4. Scheduling your own follow-up work

Use Paper's entity scheduler. It runs on the player's own thread on Folia and
on the main thread on Paper, so one code path works on both.

```java
import com.tofemusic.api.v1.individual.IndividualMusicService;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class FollowUp {

    /** Called on the player's own thread, for example from a command. */
    static void playThenTitle(Plugin plugin, IndividualMusicService music, Player player, String song) {
        music.play(player.getUniqueId(), song).thenAccept(result -> {
            if (!result.isSuccess()) {
                return;
            }
            // Do not read or change the Player here. Its entity scheduler is
            // the one Player method made to be called from any thread.
            player.getScheduler().run(plugin,
                    task -> player.sendActionBar(Component.text("Now playing " + song)),
                    null /* the player left before the task ran */);
        });
    }
}
```

For server-wide work (not tied to a player), use
`Bukkit.getGlobalRegionScheduler()` on Folia, or the main-thread scheduler on
Paper.

## 5. Things you must not do

- Do not call `join()` or `get()` on a returned stage, or on
  `toCompletableFuture()`, from the main thread, a region thread or an entity
  thread. Use the callback methods.
- Do not read or change a `Player` in asynchronous code. Capture
  `player.getUniqueId()` and plain values on the player's thread, and pass
  the UUID to the API. Holding the `Player` reference only to call
  `player.getScheduler()` is fine, and is how you get back to its thread.
- Do not call Bukkit lookups such as `Bukkit.getPlayer(...)` from a
  completion callback; they are not guaranteed thread-safe on Folia.
- Do not cache a service handle across a module reload and assume it still
  works. Check `isAvailable()` or listen for availability changes.
- Do not rely on the exact completion thread. It is an implementation
  detail, and the contract only says it is not yours.

## 6. Why this is safe on Folia

- The API holds no reference to Bukkit objects, so it never crosses region
  ownership.
- Online-player and loaded-world checks read concurrent sets that join, quit,
  world-load and world-unload events maintain. The API never iterates Bukkit
  collections off their owning thread.
- TofeMusic does its own per-player work (Default Music transitions, region
  joins) on each player's entity scheduler internally.
