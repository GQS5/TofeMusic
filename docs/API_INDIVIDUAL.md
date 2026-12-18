# Individual API — `IndividualMusicService`

Package `com.tofemusic.api.v1.individual`. It is available only while the
server runs in **Individual mode** (`provider.individual()`). Each player
controls their own music: a current song, a queue behind it, a history for
Previous, and preferences for volume, speed and repeat.

Players are identified by UUID. The service never needs a `Player`, so you
can call it from any thread and read the `Player` yourself only where you are
allowed to.

## 1. Kinds of method

| Kind | Methods | Returns | Thread rules |
| --- | --- | --- | --- |
| Asynchronous operation | `play`, `playPlaylist`, `enqueue`, `stop`, `pause`, `resume`, `next`, `previous`, `removeFromQueue`, `clearQueue` | `CompletionStage<IndividualResult>` | Any thread, never blocks. The stage never completes exceptionally. |
| Asynchronous read | `progress` | `CompletionStage<Optional<PlaybackProgress>>` | Any thread, never blocks. |
| Synchronous operation | `setVolume`, `setSpeed`, `setRepeat`, `fadeIn`, `fadeOut`, `addFavorite`, `removeFavorite` | `IndividualResult` | Any thread. The change is applied in memory before the method returns. |
| Query | `status`, `queue`, `volume`, `speed`, `repeat`, `favorites`, `isFavorite`, `statistics` | value | Any thread, in memory, never blocks. |

### Online players only

A player's session, preferences, favorites and statistics are loaded while
they are online. Every operation for an offline player returns
`Rejected(PLAYER_OFFLINE)` at once. Queries for an offline player return
defaults or empty values, and `progress` completes empty.

## 2. Method reference

"Immediate" means the stage is already complete when the method returns, on
the calling thread. "Owner" means the stage completes later on TofeMusic's
playback owner thread. The playback owner is one TofeMusic-owned thread; it
is not a Bukkit or Folia scheduler thread, and not a player's entity thread.

| Method | Purpose | Success | Typical failures | Completes on |
| --- | --- | --- | --- | --- |
| `play(player, songId)` | Replace the session with one song | `Playing(songId)` | `UNKNOWN_SONG`, `PLAYBACK_FAILED`, `REPLACED` | owner |
| `playPlaylist(player, name)` | Play a playlist through the queue | `Playing(first)` | `PLAYLIST_NOT_FOUND`, `PLAYLIST_EMPTY`, `STORAGE_FAILURE` | owner or storage thread |
| `enqueue(player, songId)` | Append to the queue, or start if idle | `Queued(song, position)` / `Playing` | `UNKNOWN_SONG` | owner |
| `stop(player)` | Stop and end the session | `Stopped` | — | owner |
| `pause(player)` / `resume(player)` | Hold / continue | `Paused` / `Resumed` | `NOTHING_PLAYING` | owner |
| `next(player)` | Next queued song (wraps with repeat ALL) | `Playing` | `NO_SESSION`, `EMPTY_QUEUE` | owner |
| `previous(player)` | Previous song; current goes back in the queue | `Playing` | `NO_SESSION`, `EMPTY_QUEUE` | owner |
| `removeFromQueue(player, position)` | Remove a queued song (1-based) | `Removed(song, position)` | `NO_SESSION`, `INVALID_ARGUMENT` (position < 1 or past the end) | immediate (in-memory queue) |
| `clearQueue(player)` | Empty the queue; the current song keeps playing | `Cleared(count)` | `NO_SESSION` | immediate (in-memory queue) |
| `progress(player)` | Live position for progress displays | `Optional<PlaybackProgress>` | empty when nothing plays | owner |
| `setVolume(player, 0-100)` | Volume preference (clamped) | `VolumeSet(applied)` | — | returns directly |
| `setSpeed(player, x)` | Speed preference (snapped to an allowed step) | `SpeedSet(applied)` | `INVALID_ARGUMENT` (NaN, ≤ 0) | returns directly |
| `setRepeat(player, mode)` | Session repeat; stored as the preference | `RepeatSet(mode)` | `INVALID_ARGUMENT` (null) | returns directly |
| `fadeIn` / `fadeOut(player)` | Hand a fade to the engine | `FadeRequested(direction)` | — | returns directly |
| `addFavorite` / `removeFavorite(player, song)` | Change one favorite | `FavoriteSet(song, favorite, changed)` | `STORAGE_FAILURE` when the change did not land | returns directly |

Every method also returns `INVALID_ARGUMENT` for a null player id,
`UNAVAILABLE` on a stale handle and `PLAYER_OFFLINE` for an offline player.
`INTERNAL_ERROR` is the fallback for an unexpected exception inside
TofeMusic. Report it.

**Persistence.** Volume, speed, repeat and favorites are written to disk in
the background. A later write failure is logged by TofeMusic and is not
reported to the caller. Only a favorite change that was refused at once is
reported (`STORAGE_FAILURE`).

## 3. Examples

### Play a song and report back to the player

```java
import com.tofemusic.api.v1.TofeMusicProvider;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.UUID;

final class PlayForPlayer {

    static void play(Plugin plugin, TofeMusicProvider tofeMusic, Player player, String songId) {
        IndividualMusicService music = tofeMusic.individual().orElse(null);
        if (music == null) {
            player.sendMessage(Component.text("Personal music is not available on this server."));
            return;
        }
        UUID playerId = player.getUniqueId(); // pass the UUID, not the Player
        music.play(playerId, songId).thenAccept(result -> {
            String text = result instanceof IndividualResult.Rejected rejected
                    ? "Could not play: " + rejected.reason()
                    : "Now playing " + songId;
            // Completion runs on a TofeMusic thread: hop to the player's thread.
            player.getScheduler().run(plugin, task -> player.sendMessage(Component.text(text)), null);
        });
    }
}
```

### Queue, inspect and stop

```java
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.PlaybackStatus;

import java.util.UUID;

final class QueueTools {

    static void queueThree(IndividualMusicService music, UUID playerId) {
        music.enqueue(playerId, "intro")
                .thenCompose(ignored -> music.enqueue(playerId, "theme"))
                .thenCompose(ignored -> music.enqueue(playerId, "outro"));
    }

    static String describe(IndividualMusicService music, UUID playerId) {
        return music.status(playerId)
                .map((PlaybackStatus status) -> status.current().orElse("idle")
                        + " (" + status.state() + "), " + status.queue().size() + " queued")
                .orElse("no session");
    }

    static void stopIfPlaying(IndividualMusicService music, UUID playerId) {
        if (music.status(playerId).map(PlaybackStatus::isActive).orElse(false)) {
            music.stop(playerId);
        }
    }
}
```

### Preferences, favorites and statistics

```java
import com.tofemusic.api.v1.RepeatMode;
import com.tofemusic.api.v1.individual.IndividualMusicService;
import com.tofemusic.api.v1.individual.IndividualResult;
import com.tofemusic.api.v1.individual.ListeningStats;

import java.util.UUID;

final class Preferences {

    static void apply(IndividualMusicService music, UUID playerId) {
        IndividualResult volume = music.setVolume(playerId, 60);
        if (volume instanceof IndividualResult.VolumeSet set) {
            System.out.println("volume is now " + set.volume());
        }
        music.setRepeat(playerId, RepeatMode.ALL);

        IndividualResult favorite = music.addFavorite(playerId, "theme");
        if (favorite instanceof IndividualResult.FavoriteSet set && !set.changed()) {
            System.out.println("theme was already a favorite");
        }

        ListeningStats stats = music.statistics(playerId);
        System.out.println(stats.songsPlayed() + " songs, top: " + stats.topSong().orElse("-"));
    }
}
```

## 4. Notes

- `RepeatMode.OFF / ONE / ALL` is the public name of the internal
  `NONE / ONE / ALL`.
- `next` and `previous` use the queue and history. They are not playlist
  cursors.
- In Group mode this service does not exist. Players then hear region and
  Default Music, which you drive with [API_GROUP.md](API_GROUP.md) and
  [API_DEFAULT_MUSIC.md](API_DEFAULT_MUSIC.md).
