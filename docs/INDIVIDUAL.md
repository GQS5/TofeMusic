# Individual Music Module

`tofemusic:individual` is the personal playback module: every player gets an
independent session with its own position, queue, repeat mode, volume and
speed. It is one of the two music modes and excludes `tofemusic:group`.

## Configuration

Exactly one mode must be enabled in `config.yml`:

```yaml
modules:
  individual:
    enabled: true
  group:
    enabled: false
```

- Both enabled, or neither: the plugin refuses to start with a clear
  configuration error (nothing is allocated first).
- The Individual module is enabled by the core at startup; it has no other
  configuration of its own. Player preferences live in the shared settings
  storage (see below).

## Player commands

Every command extends the core-owned `/music` root. The branches exist only
while Individual is enabled, and they are removed with the module.

| Command | What it does |
| --- | --- |
| `/music session play <song>` | Start (or replace) your session with a song. |
| `/music session playlist <name>` | Play a playlist sequentially through your queue. |
| `/music session stop` | Stop playback and clear your session. |
| `/music session pause` | Pause your current song. |
| `/music session resume` | Resume it. |
| `/music session status` | Current song, state, repeat, volume, speed, queue and last error. |
| `/music queue add <song>` | Append a song (starts it if nothing is playing). |
| `/music queue list` | Show the queue in order. |
| `/music queue remove <position>` | Remove the 1-based queue entry. |
| `/music queue clear` | Empty the queue (the current song keeps playing). |
| `/music next` | Skip forward (wraps when repeat is ALL). |
| `/music prev` | Go back; the current song returns to the front of the queue. |
| `/music repeat [off\|one\|all]` | Show or set repeat. |
| `/music volume [0-100]` | Show or set volume. |
| `/music speed [0.5\|0.75\|1\|1.25\|1.5\|2]` | Show or set playback speed. |
| `/music fade <in\|out>` | Fade the current song in or out. |

The legacy root subcommands (`play`, `stop`, `pause`, `resume`, `list`, `info`,
`playlist`, `reload`, `gui`, `toggle`, `help`) are unchanged; module branches
only fill names the root does not already handle.

### Permissions

| Node | Default | Grants |
| --- | --- | --- |
| `tofemusic.individual` | true | The whole module (children below). |
| `tofemusic.individual.session` | true | `session` branch. |
| `tofemusic.individual.queue` | true | `queue` branch. |
| `tofemusic.individual.control` | true | `next` / `prev`. |
| `tofemusic.individual.settings` | true | `repeat` / `volume` / `speed` / `fade`. |

`tofemusic.admin` and `tofemusic.*` imply every node.

## Session lifecycle

```
play(song) ──▶ session(current=song, queue=[], history=[])
                  │
                  ├─ enqueue(x) ──▶ queue=[..., x]
                  ├─ next()      ──▶ current=queue.pop(), current→history
                  ├─ prev()      ──▶ current=history.pop(), current→queue front
                  ├─ finish      ──▶ repeat ONE: replay
                  │                 else: current→history, queue.pop() or wrap (ALL)
                  └─ stop()      ──▶ session removed, engine stopped
```

- One session per player; starting a song replaces the previous session
  (queue and history included).
- `play` also restores the persisted repeat preference into the session.
- Quit stops and forgets the session. **Death does not stop the music** - the
  module has no death or respawn hook at all.
- Every asynchronous start carries a session generation; a callback from a
  replaced session is dropped, so it can never touch the new one.

## Queue and repeat

| Repeat | Song finishes | `/music next` at the end |
| --- | --- | --- |
| `off` | next queued song, else the session ends | stops playback |
| `one` | the same song plays again | moves on normally |
| `all` | next queued song, wrapping to the oldest history entry | wraps |

History is capped at 64 entries. `repeat one` is implemented by the module
(replaying on finish), so a session never relies on the engine loop.

## Storage integration

The module owns no storage of its own; it consumes the shared services:

| Data | Service | Where it lives |
| --- | --- | --- |
| Volume, speed, repeat preference | `SettingsAPI` | `settings/<uuid>.yml` |
| Favorites | `FavoritesAPI` | `favorites/` |
| Statistics (listening time, plays) | `StatsAPI` | `stats/` |
| Playlist songs | `PlaylistAPI` | `playlists/` |

Every write goes through the owning service, which updates memory
synchronously and persists atomically on its daemon I/O thread - the server
thread never waits on disk. A corrupt file keeps its bytes and its last good
in-memory data.

## Internal service API

> **Other plugins:** use the public developer API instead:
> `IndividualMusicService` from `TofeMusicProvider`, documented in
> [API_INDIVIDUAL.md](API_INDIVIDUAL.md). The interface below is internal to
> TofeMusic (modules, GUI, commands) and may change in any release.

The enabled module publishes `IndividualPlaybackService` in the core service
registry:

```java
IndividualPlaybackService individual = core.services().require(IndividualPlaybackService.class);

individual.play(playerId, "bad-apple").thenAccept(result -> {
    if (result instanceof IndividualResult.Playing playing) {
        // playing.songId()
    } else if (result instanceof IndividualResult.Rejected rejected) {
        // rejected.reason(), rejected.detail()
    }
});
individual.enqueue(playerId, "other-song");
individual.setVolume(playerId, 60);
individual.setRepeat(playerId, RepeatMode.ALL);
individual.status(playerId).ifPresent(status -> status.queue());
```

Every method is thread-safe from any thread. In-memory reads return at once;
playback futures complete on the playback owner thread, so a listener must
never block waiting on one. The service never exposes the engine, its threads
or its sessions, and never touches Bukkit `Player` state - it works on ids
only, which is what makes it Folia-safe.

## Thread safety

- Commands run through `PlatformScheduler.runOnEntity` before any `Player`
  access (messages, inventory); storage calls are thread-safe services.
- The session map is a `ConcurrentHashMap`; each session guards its state with
  short synchronized blocks. Engine calls happen outside those locks.
- Playback listener callbacks (finish/stop/pause/resume) run on the playback
  owner thread and only mutate in-memory state plus non-blocking engine calls.
- The quit listener stops the session from the event thread via the
  thread-safe service.

## What the module does not do

- No region triggers, no group sessions, no disco - Group and Music Disco stay
  disabled.
- No playlist authoring: playlists are read through `PlaylistAPI` and managed
  with the existing commands.
- No GUI rebuild: the 0.9.0 GUI keeps working; its transport bar reads the
  same engine repeat state the module uses.
