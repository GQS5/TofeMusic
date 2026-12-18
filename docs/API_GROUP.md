# Group API — `GroupMusicService`

Package `com.tofemusic.api.v1.group`. It is available only while the server
runs in **Group mode** (`provider.group()`). A Music Disco region is a named
block cuboid in one world, with a playlist, a playback mode and a repeat
mode. Players inside a region hear its soundtrack.

## 1. Playback modes (contract)

`PlaybackMode` has two values. Their meaning is part of the API contract and
does not change within major version 1.

### `SYNC` — one timeline per region

- The first participant starts the playlist from the beginning.
- New participants join at the current position. Everyone hears the same
  moment.
- When the last participant leaves, the session stops completely.
- The next entry after that starts the playlist from the beginning again.

### `ON_ENTRY` — one timeline per player

- Every entrant starts the region playlist from the beginning.
- Leaving stops only that player's session.
- Re-entry starts a fresh session.

For an `ON_ENTRY` region, `RegionStatus.currentSong()` and
`positionSeconds()` describe one representative session.
`participants()` lists everyone who has a session.

## 2. Silent region versus region without a playlist

| Region | Region music | Default Music inside |
| --- | --- | --- |
| `silent = true` (any playlist) | none | **suppressed**: a deliberately quiet zone |
| `silent = false`, playlist assigned | plays | replaced by the region (sequential fade) |
| `silent = false`, no playlist | none | **keeps playing** |

`Region.hasSoundtrack()` is true only for the middle row.

## 3. Method reference

**Completion threads.** Validation failures complete the stage at once, on
the calling thread. Region definition changes complete on the storage I/O
thread after the write. Queries already see the new state before the stage
completes. A failed write is rolled back and reported as `STORAGE_FAILURE`.
Playback control completes at once, after the change is handed to the
engine.

| Method | Purpose | Success | Typical failures | Persisted |
| --- | --- | --- | --- | --- |
| `createRegion(name, world, bounds, mode, playlist, repeat)` | Define a region | `RegionSaved(region)` | `INVALID_NAME`, `INVALID_WORLD`, `INVALID_BOUNDS`, `REGION_EXISTS`, `OVERLAP`, `LIMIT_REACHED`, `NOT_READY`, `STORAGE_FAILURE` | yes |
| `deleteRegion(name)` | Remove a region and stop its music | `RegionDeleted(name)` | `REGION_NOT_FOUND`, `STORAGE_FAILURE` | yes |
| `assignPlaylist(name, playlist)` | Set or replace the playlist (validated) | `RegionSaved` | `PLAYLIST_NOT_FOUND`, `PLAYLIST_EMPTY`, `REGION_NOT_FOUND` | yes |
| `setMode(name, mode)` | SYNC ↔ ON_ENTRY; active playback restarts | `RegionSaved` | `REGION_NOT_FOUND` | yes |
| `setRepeat(name, repeat)` | Repeat of the region and its live sessions | `RegionSaved` | `REGION_NOT_FOUND` | yes |
| `setSilent(name, silent)` | Quiet zone on/off | `RegionSaved` | `REGION_NOT_FOUND` | yes |
| `start(name)` | Start or restart for everyone inside | `Started(status)` | `REGION_NOT_FOUND`, `PLAYLIST_EMPTY` (no playlist assigned) | no |
| `stop(name)` | Stop the music; players stay members | `Stopped(name)` | `REGION_NOT_FOUND` | no |
| `next(name)` / `previous(name)` | Move the region's timeline(s) | `Advanced(status)` | `NO_SESSION`, `REGION_NOT_FOUND` | no |

All operations also return `INVALID_ARGUMENT` for null or blank arguments,
`UNAVAILABLE` on a stale handle, and `INTERNAL_ERROR` for an unexpected
exception.

`createRegion` stores the playlist name as given, without checking that it
exists. To validate it, create the region without a playlist, then call
`assignPlaylist`. A region started with no participants reports
`sessionActive == false`; it starts on the next entry.

| Query | Returns |
| --- | --- |
| `regions()` | every region, as an unmodifiable list of `Region` |
| `region(name)` | one region (name is case-insensitive) |
| `regionAt(world, x, y, z)` | the region containing a block |
| `status(name)` | `RegionStatus`: the region plus its live session |
| `activeSessions()` | every region with a running session |
| `regionOf(player)` | the region the player is a member of |
| `participants(name)` | the players inside a region (unmodifiable) |

## 4. Events

`addListener(GroupListener)` returns a `Subscription`. Override only the
callbacks you need:

| Callback | When | Typical thread |
| --- | --- | --- |
| `onRegionSaved(Region)` | created or changed, after the write | storage I/O thread |
| `onRegionDeleted(String)` | deleted, after the write | storage I/O thread |
| `onSessionChanged(RegionStatus)` | started, advanced, failed or stopped | main or global thread (commands), playback owner thread (song advanced) |
| `onMembershipChanged(MembershipChange)` | a player entered, left or changed region, or quit inside one | the player's entity thread |

Callbacks must be short and must not block. Read the
[thread rules](API_THREAD_SAFETY.md) before you touch a `Player` from one.

## 5. Examples

### Create a region, assign a playlist and start it

```java
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.GroupResult;
import com.tofemusic.api.v1.group.PlaybackMode;
import com.tofemusic.api.v1.group.RegionBounds;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

final class ArenaSetup {

    static CompletionStage<GroupResult> createArena(GroupMusicService group, UUID worldId) {
        return group.createRegion("arena", worldId, RegionBounds.between(-20, 60, -20, 20, 90, 20),
                        PlaybackMode.SYNC, null, RepeatMode.ALL)
                .thenCompose(created -> created.isSuccess()
                        ? group.assignPlaylist("arena", "battle")
                        : CompletableFuture.completedFuture(created))
                .thenCompose(assigned -> assigned.isSuccess()
                        ? group.start("arena")
                        : CompletableFuture.completedFuture(assigned))
                .whenComplete((result, never) -> {
                    if (result instanceof GroupResult.Rejected rejected) {
                        System.out.println("arena setup: " + rejected.reason() + " " + rejected.detail());
                    }
                });
    }
}
```

### Inspect a region and its participants

```java
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.Region;
import com.tofemusic.api.v1.group.RegionStatus;

final class ArenaInfo {

    static String describe(GroupMusicService group, String name) {
        Region region = group.region(name).orElse(null);
        if (region == null) {
            return "no region " + name;
        }
        RegionStatus status = group.status(name).orElseThrow();
        return region.name() + " [" + region.mode() + "] playlist="
                + region.assignedPlaylist().orElse("-")
                + (region.silent() ? " (silent)" : "")
                + " playing=" + status.song().orElse("-")
                + " listeners=" + group.participants(name).size();
    }
}
```

### Listen for sessions and participants

```java
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.group.GroupListener;
import com.tofemusic.api.v1.group.GroupMusicService;
import com.tofemusic.api.v1.group.MembershipChange;
import com.tofemusic.api.v1.group.RegionStatus;

import java.util.logging.Logger;

final class ArenaLog {

    static Subscription watch(GroupMusicService group, Logger log) {
        return group.addListener(new GroupListener() {
            @Override
            public void onSessionChanged(RegionStatus status) {
                log.info(status.region() + " active=" + status.sessionActive()
                        + " song=" + status.song().orElse("-"));
            }

            @Override
            public void onMembershipChanged(MembershipChange change) {
                if (change.entered("arena")) {
                    log.info(change.playerId() + " entered the arena");
                } else if (change.left("arena")) {
                    log.info(change.playerId() + " left the arena" + (change.quit() ? " (quit)" : ""));
                }
            }
        });
    }
}
```

Cancel the subscription in your `onDisable`. If the Group module is disabled
or reloaded, TofeMusic cancels it for you. Subscribe again on the new handle
when an `AvailabilityListener` reports `GROUP` as available.
