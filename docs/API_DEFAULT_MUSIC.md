# Default Music API — `DefaultMusicService`

Package `com.tofemusic.api.v1.defaultmusic`. It is available only while the
server runs in **Group mode** (`provider.defaultMusic()`). Default Music is
the ambient soundtrack players hear when no region soundtrack applies.

## 1. Precedence

What a player hears is decided in this order. The first match wins:

1. **Region soundtrack:** the player is in a region that has a playlist and
   is not silent.
2. **World default:** the playlist assigned to the player's world (by world
   UUID).
3. **Global default:** the server-wide playlist.
4. **Silence.**

A world assignment overrides the global one, even when both name the same
playlist.

### Silent region versus region without a playlist

- A **silent** region suppresses everything. A player inside hears neither
  region music nor Default Music.
- A region **without a playlist** (and not silent) has no soundtrack, so the
  precedence falls through to step 2. Default Music keeps playing inside it.

`resolve(worldId)` answers steps 2 to 4 for a world; regions are not part of
that answer. `currentSource(playerId)` is the player-level answer, with
regions included: what owns the player's music right now.

## 2. Transitions are sequential, not a crossfade

The playback engine plays **one source per player**. When the source changes
(entering or leaving a region, a new assignment, a world change):

1. the outgoing source fades out over `settings().fadeMillis()`;
2. it is stopped;
3. the incoming source starts with a fade-in.

The two sources never sound at the same time, and the API does not offer a
simultaneous crossfade. With a fade of `0` the handoff is immediate. While a
change is in progress, `MusicSource.kind()` is `TRANSITIONING` and
`fading()` tells whether a fade envelope is running.

## 3. Method reference

| Method | Purpose | Success | Typical failures | Completes on |
| --- | --- | --- | --- | --- |
| `setGlobalPlaylist(playlist)` | Set the global default | `Applied(assignments, settings)` | `PLAYLIST_NOT_FOUND`, `PLAYLIST_EMPTY`, `STORAGE_FAILURE` | storage thread |
| `clearGlobalPlaylist()` | Remove the global default | `Applied` (also when none existed) | `STORAGE_FAILURE` | storage thread, or at once if nothing changed |
| `setWorldPlaylist(world, playlist)` | Set one world's default | `Applied` | `INVALID_WORLD` (not loaded), `PLAYLIST_NOT_FOUND`, `PLAYLIST_EMPTY`, `STORAGE_FAILURE` | storage thread |
| `clearWorldPlaylist(world)` | Remove one world's default | `Applied` | `STORAGE_FAILURE` | storage thread, or at once if nothing changed |
| `setFadeMillis(ms)` | Fade duration (0 = immediate; clamped to 30 000) | `Applied` | `INVALID_ARGUMENT` (negative), `STORAGE_FAILURE` | storage thread |
| `setRepeat(mode)` | How default playlists repeat | `Applied` | `INVALID_ARGUMENT` (null), `STORAGE_FAILURE` | storage thread |
| `requestTransition(player)` | Re-evaluate one player's source now | `TransitionRequested(player, source)` | `PLAYER_OFFLINE` | at once; the work runs later on the player's entity thread |

All operations also return `INVALID_ARGUMENT` for null or blank arguments,
`UNAVAILABLE` on a stale handle, and `INTERNAL_ERROR` for an unexpected
exception. The in-memory change lands before the write completes. A failed
write rolls it back and reports `STORAGE_FAILURE`.

`clearWorldPlaylist` accepts a world that is no longer loaded, so a stale
assignment for a deleted world can still be removed.

| Query | Returns |
| --- | --- |
| `assignments()` | `DefaultAssignments`: global playlist plus world map (unmodifiable) |
| `settings()` | `DefaultMusicSettings`: fade duration and repeat |
| `resolve(world)` | `Resolution(playlist, origin)`, where origin is `WORLD`, `GLOBAL` or `NONE` |
| `currentSource(player)` | `MusicSource`: `SILENT`, `DEFAULT`, `REGION` or `TRANSITIONING`; empty when the player is not tracked |

## 4. Events

`addListener(DefaultMusicListener)` returns a `Subscription`.

| Callback | When | Typical thread |
| --- | --- | --- |
| `onAssignmentsChanged(assignments, settings)` | an assignment, the fade or the repeat changed | storage I/O thread |
| `onSourceChanged(MusicSource)` | a transition started, finished or was superseded | the player's entity thread or the playback owner thread |
| `onPlaybackProblem(player, message)` | a playlist or song could not be played; the player was already told | the player's entity thread or the playback owner thread |

## 5. Examples

### Set a world playlist and confirm it

```java
import com.tofemusic.api.v1.defaultmusic.DefaultMusicResult;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;

import java.util.UUID;
import java.util.logging.Logger;

final class WorldMusic {

    static void assign(DefaultMusicService defaults, UUID worldId, String playlist, Logger log) {
        defaults.setWorldPlaylist(worldId, playlist).thenAccept(result -> {
            switch (result) {
                case DefaultMusicResult.Applied applied -> log.info("world " + worldId + " now plays "
                        + applied.assignments().forWorld(worldId).orElse("-"));
                case DefaultMusicResult.Rejected rejected -> log.warning("not assigned: "
                        + rejected.reason() + " " + rejected.detail());
                default -> { }
            }
        });
    }
}
```

### Query what applies and what a player hears

```java
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.defaultmusic.MusicSource;
import com.tofemusic.api.v1.defaultmusic.Resolution;

import java.util.UUID;

final class WhatPlays {

    static String forWorld(DefaultMusicService defaults, UUID worldId) {
        Resolution resolution = defaults.resolve(worldId);
        return resolution.resolvedPlaylist().orElse("silence") + " (" + resolution.origin() + ")";
    }

    static String forPlayer(DefaultMusicService defaults, UUID playerId) {
        return defaults.currentSource(playerId).map(source -> switch (source.kind()) {
            case REGION -> "region " + source.regionName().orElse("?");
            case DEFAULT -> "default playlist " + source.playlistName().orElse("?");
            case TRANSITIONING -> "changing source";
            case SILENT -> "silence";
            default -> source.kind().name();
        }).orElse("not tracked yet");
    }
}
```

### React to source transitions

```java
import com.tofemusic.api.v1.Subscription;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicListener;
import com.tofemusic.api.v1.defaultmusic.DefaultMusicService;
import com.tofemusic.api.v1.defaultmusic.MusicSource;

import java.util.logging.Logger;

final class SourceLog {

    static Subscription watch(DefaultMusicService defaults, Logger log) {
        return defaults.addListener(new DefaultMusicListener() {
            @Override
            public void onSourceChanged(MusicSource source) {
                log.fine(source.playerId() + " -> " + source.kind()
                        + source.currentSong().map(song -> " (" + song + ")").orElse(""));
            }
        });
    }
}
```

After your plugin teleports a player, you can call
`requestTransition(playerId)` so TofeMusic re-evaluates that player at once,
without waiting for the next movement check.
