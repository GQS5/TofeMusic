# Group Module & Music Disco

`tofemusic:group` is the region-based music mode. Players hear music while
standing inside a **Music Disco region**; administrators define regions,
assign playlists and choose how the music is shared. Outside regions an
optional **Default Music** ambient soundtrack can play instead. It excludes
`tofemusic:individual` - exactly one music mode runs per server.

## Configuration

```yaml
modules:
  individual:
    enabled: false
  group:
    enabled: true

group:
  selection-item: BLAZE_ROD   # item used to select region corners
  max-regions: 100           # safety limit
  max-region-volume: 1000000 # max blocks per region
```

Enabling both modes (or neither) stops the plugin at startup with a
configuration error before anything is allocated.

## Region model

A region is:

| Field | Meaning |
| --- | --- |
| `name` | unique id, `a-z0-9_-`, max 32 chars |
| `world` | world UUID |
| `bounds` | normalized inclusive cuboid (`min`/`max` on every axis) |
| `mode` | `SYNC` (shared timeline) or `ON_ENTRY` (per-player timeline) |
| `playlist` | optional assigned playlist |
| `repeat` | `OFF`, `ONE` or `ALL` |
| `silent` | when true the region suppresses both region and default music |

Regions never overlap: a create/update that would overlap any region in the
same world is rejected and names the conflicting region. Adjacent cuboids
(touching faces) are allowed; sharing even one boundary block is an overlap.
Regions in different worlds never conflict. There are no priorities.

Region definitions are stored in the shared `REGIONS` domain
(`data/regions.yml`) through `StorageManager`: atomic writes, asynchronous
I/O, and a file that cannot be parsed is never replaced by an empty region
list. Invalid or overlapping stored entries are reported and skipped at load,
but stay in the file.

## Selecting a region

1. Hold the configured selection item (`BLAZE_ROD` by default).
2. Right-click a block = position 1, left-click = position 2 (or use
   `/music disco pos1|pos2 [x y z]`).
3. Both corners must be in the same world; the box is normalized and checked
   against `max-region-volume`.
4. `/music disco create <name> [sync|on_entry] [playlist]`.

The selection is per administrator and temporary: it becomes region data only
when the region is created. `/music disco clear` forgets it.

## SYNC mode

Exactly one shared timeline per region:

- The first eligible player entering starts the session at the playlist's
  first song.
- Another player entering joins the **same** timeline at its current position
  (the engine seeks into the song; it is not restarted).
- A player leaving stops only their own audio; the timeline continues while
  anyone remains.
- **The last participant leaving stops the session completely**: pending
  notes are cancelled, resources released, the session removed. Nothing plays
  in the background and no position is preserved.
- Re-entering after that starts a fresh session from the playlist beginning.

## ON_ENTRY mode

Every entrant gets an independent timeline that starts the region playlist
from the beginning. One player's progress (or exit) never affects another's.
Exiting stops only that player's session; re-entering starts a fresh one.

## Repeat and playlist behavior

| Repeat | On song completion | Manual next at the end |
| --- | --- | --- |
| `OFF` | next song, session ends after the last | stops |
| `ONE` | the same song replays | moves on normally |
| `ALL` | next song, wrapping around | wraps |

A missing or invalid track is reported (session status + server log) and is
never skipped silently. Assigning a playlist, changing the mode or starting a
region restarts the affected timelines with the new configuration - this is
the defined behavior for playlist changes during playback.

## Default Music (ambient soundtrack)

Group mode can keep an ambient soundtrack playing outside Music Disco
regions. It is owned by the Group module (`DefaultMusicService`), uses the
same playback engine (there is no second engine), and is only active while
Group mode is enabled.

### Assignment precedence

Highest first:

1. **Region** - inside a Music Disco region with an assigned playlist, the
   region soundtrack owns playback. A **silent** region suppresses everything.
2. **World default** - the playlist assigned to the player's world UUID.
3. **Global default** - the server-wide fallback.
4. **Silence** - no assignment.

A world assignment always overrides the global one, even when both name the
same playlist. Storage is keyed by the world's stable UUID, never its display
name, so renaming a world folder cannot move an assignment. A region
*without* a playlist does not suppress the default; only a region with a
playlist (or one explicitly marked silent) takes the source slot.

### Storage

`data/default-music.yml`, through the shared `StorageManager`:

```yaml
default-music:
  global: calm
  worlds:
    "6f0c8b7a-...": forest      # world UUID -> playlist
  fade-millis: 2000
  repeat: ALL
```

Writes are atomic and asynchronous, invalid world keys or blank playlist
names are reported and kept in the file, and a structurally broken section
disables saving instead of overwriting the administrator's data. A playlist
reference that no longer exists at playback time is reported and falls back to
the global default (or silence).

### Region priority and transitions

- **Entering a region with a playlist:** the default fades out and is stopped
  *before* the region source starts. The region's own rules then apply: SYNC
  joins the shared timeline at its current position, ON_ENTRY starts that
  player's independent session from the beginning.
- **Leaving a region:** the region session stops (Group-owned), then the
  applicable world/global default resumes with a fade-in.
- **Moving between regions:** the default never restarts in between.
- **World change / teleport outside regions:** the destination world's
  assignment resolves (world UUID, then global).
- **Entering a region without a playlist:** the default soundtrack keeps
  playing.
- **Entering a silent region:** the default fades out and stops; leaving it
  resumes the default.
- **A region whose playlist is missing at runtime:** the region cannot start,
  so the default keeps playing.
- **A manually stopped region** (`/music disco stop`) keeps its playlist
  assigned: the region still owns the source slot and the default stays quiet
  until the region restarts or the player leaves.

### Crossfade audit and sequential fading

The native engine keeps exactly **one** `SessionState` per player
(`Map<UUID, SessionState>` in `PlaybackEngine`); `play`/`playAt` call `stop`
first. `NotePlayer` emits one note stream per player, `FadeManager` keeps one
gain envelope per player, and `DispatchGate` invalidates *all* queued note
batches of a player by generation. It therefore supports:

| Capability | Supported |
| --- | --- |
| Simultaneous logical sources for one player | **No** |
| Independent per-source volume/gain | **No** |
| Independent source cancellation | **No** |
| Safe start of a new source while the old one is fading | **No overlap possible** - starting the new source stops the old one |

A true crossfade needs overlapping sources with independent gain envelopes.
That would mean multi-source session state, per-source gain and per-source
cancellation inside the engine - a rewrite of the playback core, which this
phase deliberately does not do (the existing playback contracts and
`DispatchGate` cancellation are preserved).

What ships is an explicit **sequential fade**, not a crossfade:

1. fade the outgoing default out (`fadeOut`),
2. wait the configured fade duration,
3. stop the outgoing source and verify its engine session is gone,
4. start the next source and fade it in (`fadeIn`).

At most one engine source exists per player at any time, so there is never
unintended audio overlap. The region -> default direction is a handoff: the
region session stops immediately under the Group contract, and the default
fades in afterwards. `MusicTransitionCoordinator` tracks the active source per
player, serializes transitions on the entity thread, cancels superseded
transitions and uses a generation guard so a stale callback can never stop a
newer source.

### Playback continuity

The default playlist plays sequentially:

| Repeat | At playlist completion |
| --- | --- |
| `ONE` | the same song restarts |
| `ALL` | the list wraps to the first song |
| `OFF` | the source ends after the last song (silence until the assignment or membership changes) |

Changing an assignment while players listen resolves the new playlist, fades
the old source out, stops it, starts the replacement and fades it in.
Superseded transitions are ignored by generation. Missing tracks are reported
(server log + `DefaultMusicListener.onPlaybackProblem`) and the next track is
tried; when every track failed once the source ends instead of looping.

### Source ownership and session lifecycle

One player's engine source is an exclusive slot:

```
SILENT ──assignment/membership──▶ DEFAULT ──region gate──▶ REGION
   ▲                                │                         │
   └────────region source stopped───┴──────────leave region───┘
```

- `MusicTransitionCoordinator` owns the default source handle; region
  sessions stay owned by `GroupSessionManager`. Nothing else may stop the
  other side's source.
- Every transition has a generation. A callback whose generation is no longer
  current does nothing - it cannot stop the newer source or start an obsolete
  one.
- Disconnect and module shutdown cancel delayed work, stop the owned source and
  complete any pending region gate, so no session outlives its owner.
- At most one engine session exists per player at any time, so no source can
  be double-owned or play on top of another.

## Commands

All under the core-owned `/music` root (branch `disco`, permission
`tofemusic.disco`, default op). The branch exists only while Group is enabled.

| Command | What it does |
| --- | --- |
| `/music disco pos1 [x y z]` | Set corner 1 (target block when omitted). |
| `/music disco pos2 [x y z]` | Set corner 2. |
| `/music disco clear` | Forget the selection. |
| `/music disco create <name> [sync\|on_entry] [playlist]` | Create from the selection. |
| `/music disco delete <name>` | Delete a region and stop its music. |
| `/music disco list` | List regions. |
| `/music disco info <name>` | Show configuration and live session. |
| `/music disco playlist <name> <playlist>` | Assign or replace the playlist. |
| `/music disco mode <name> <sync\|on_entry>` | Change the playback mode. |
| `/music disco repeat <name> <off\|one\|all>` | Change repeat. |
| `/music disco silent <name> <on\|off>` | Mark the region silent (suppresses region and default music). |
| `/music disco start <name>` / `stop <name>` | Start or stop playback. |
| `/music disco next <name>` / `prev <name>` | Skip within the region. |
| `/music disco session [name]` | Inspect live sessions. |

Regular players have no region controls: they only hear the music.

Default Music administration uses the same core-owned root (branch
`default`, permission `tofemusic.default`, default op):

| Command | What it does |
| --- | --- |
| `/music default list` | Show global/world assignments, fade and repeat. |
| `/music default global <playlist>` | Set the global fallback (validated). |
| `/music default global remove` | Remove the global fallback. |
| `/music default world <world> [playlist]` | Show or set a world's playlist (world name or UUID). |
| `/music default world <world> remove` | Remove a world assignment. |
| `/music default fade <seconds>` | Set the transition fade duration. |
| `/music default repeat <off\|one\|all>` | Set how default playlists repeat. |
| `/music default player [player]` | Inspect a player's resolved source. |

Tab completion only offers what the sender may use and mirrors the current
playlists and world assignments.

## Internal service API

> **Other plugins:** use the public developer API instead:
> `GroupMusicService` and `DefaultMusicService` from `TofeMusicProvider`,
> documented in [API_GROUP.md](API_GROUP.md) and
> [API_DEFAULT_MUSIC.md](API_DEFAULT_MUSIC.md). The interfaces below are
> internal to TofeMusic and may change in any release.

`GroupPlaybackService` is published through the core service registry:

```java
GroupPlaybackService disco = core.services().require(GroupPlaybackService.class);

disco.createRegion("arena", worldId, RegionBounds.between(0, 0, 0, 99, 50, 99),
        GroupPlaybackMode.SYNC, "calm", RepeatMode.ALL);
disco.assignPlaylist("arena", "boss");
disco.setRepeat("arena", RepeatMode.ONE);
disco.start("arena");

disco.addListener(new GroupListener() {
    @Override
    public void onSessionChanged(GroupStatus status) {
        // currentSong(), participants(), lastError() ...
    }
});
```

Results are explicit: `GroupResult.RegionSaved`, `Started`, `Advanced`,
`Stopped`, or `Rejected(reason, detail)`.

Thread affinity:

- Queries (`regions`, `region`, `status`, `sessions`) are in-memory and safe
  from any thread.
- Mutations return futures that complete after the storage write; the
  in-memory change lands first.
- Listener callbacks run on the thread that changed the state and must not
  block.
- The API never touches Bukkit `Player` state - region sessions use the
  engine's thread-safe contract, so it is Folia-safe.

The Default Music surface is a separate service in the same registry:

```java
DefaultMusicService ambient = core.services().require(DefaultMusicService.class);

ambient.setGlobalPlaylist("calm");
ambient.setWorldPlaylist(worldId, "forest");   // world UUID, not its name
ambient.setFadeMillis(1500);
ambient.setRepeat(RepeatMode.ALL);

DefaultMusicResolver.Resolution resolved = ambient.resolve(worldId); // WORLD/GLOBAL/NONE
ambient.currentSource(playerId);   // Optional<PlayerMusicSourceState>
ambient.requestTransition(playerId);

ambient.addListener(new DefaultMusicListener() {
    @Override
    public void onAssignmentsChanged(DefaultMusicAssignment assignment, DefaultMusicConfig config) {
    }

    @Override
    public void onSourceChanged(PlayerMusicSourceState state) {
    }

    @Override
    public void onPlaybackProblem(UUID playerId, String message) {
    }
});
```

Results are explicit: `DefaultMusicResult.Applied`, `TransitionRequested` or
`Rejected(reason, detail)`. Mutations validate playlist references, persist
asynchronously and roll their in-memory change back if the write fails.
Queries are in-memory and safe from any thread; listener callbacks run on the
thread that changed the state (entity thread, playback owner or storage I/O)
and must stay short.

## Detection and transitions

`RegionMovementListener` reacts to moves (block change only), teleports,
joins and quits. Lookups use the region manager's chunk index, so movement
cost does not grow with the number of regions. A player belongs to at most one
region: on a transition the old region is exited completely before the new one
starts, and duplicate enter events are impossible.

Threading: the listener only touches in-memory state and submits
non-blocking engine work; every `Player` access happens on the player's own
thread (Folia region thread). Session state transitions are serialized per
session; playlist resolution is asynchronous and a resolution that completes
after the player left is discarded (per-player token).

## Startup and shutdown

- Regions and Default Music assignments load (asynchronously) before
  detection starts; then online players are evaluated.
- Invalid stored regions or assignments are rejected/reported and kept in the
  file.
- Shutdown stops every Group-owned region session and every Default-owned
  source, cancels pending transitions and clears membership; no playback
  position survives a restart.

## Class map

| Class | Responsibility |
| --- | --- |
| `GroupModule` | lifecycle wiring through `ModuleContext` |
| `GroupRegion` / `RegionBounds` | immutable region model and geometry |
| `GroupRegionManager` | validation, overlap, chunk index, persistence |
| `GroupRegionSelection` | per-admin temporary selection |
| `GroupSessionManager` | membership, sessions, async resolution tokens |
| `SyncRegionSession` | the shared SYNC timeline |
| `OnEntryPlayerSession` | one player's ON_ENTRY timeline |
| `GroupQueue` | pure playlist cursor with repeat rules |
| `GroupPlaybackApi` | the `GroupPlaybackService` facade |
| `GroupCommands` | the `/music disco` branch |
| `RegionMovementListener` | enter/exit detection |
| `RegionSelectionListener` | corner selection with the configured item |
| `DefaultMusicManager` | Default Music service: resolution, sessions, persistence, membership integration |
| `DefaultMusicResolver` / `DefaultMusicAssignment` | pure precedence and immutable assignment data |
| `DefaultMusicConfig` | persisted fade duration and repeat mode |
| `DefaultPlaybackSession` | one player's sequential default playlist |
| `MusicTransitionCoordinator` | per-player source ownership, sequential fades, generation guards |
| `TransitionScheduler` / `EntityTransitionScheduler` | per-player work on the entity thread (Folia) |
| `PlayerMusicSourceState` | immutable source snapshot for commands and the API |
| `DefaultMusicCommands` | the `/music default` branch |
