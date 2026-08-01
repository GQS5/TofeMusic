# Development Guide

This is the working guide: how the project starts, how features flow through
the system, and the exact steps for safely adding the five most common things
a contributor will add. Read [ARCHITECTURE.md](ARCHITECTURE.md) for the *why*,
[CONTRIBUTING.md](CONTRIBUTING.md) for the *rules*, and
[TESTING.md](TESTING.md) for the *test strategy*.

---

## 1. Project Startup Flow

```mermaid
flowchart LR
    Boot["gradlew build"] --> Jar["build/libs/TofeMusic-0.1.0.jar"]
    Jar --> Copy["copy to plugins/TofeMusic.jar"]
    Copy --> Server["server start (Paper or Folia)"]
    Server --> Enable["TofeMusicPlugin.onEnable"]
```

Build & run:

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean build --no-daemon
cp build/libs/TofeMusic-0.1.0.jar <server>/plugins/TofeMusic.jar
```

`config.yml` is written to `plugins/TofeMusic/config.yml` on first enable.
Songs are loaded from `plugins/TofeMusic/songs/` — any file whose extension has
a registered parser (currently `.nbs`) becomes a playable song keyed by its
lowercased file name **without** the extension.

---

## 2. Plugin Enable Lifecycle

`TofeMusicPlugin.onEnable` (in `TofeMusicPlugin.java`) is the composition root.
Order matters:

1. **Config** — `saveDefaultConfig()`; load `TofeMusicConfig`.
2. **Songs directory** — create `songs/`; abort (disable plugin) on failure.
3. **Platform** — `Platforms.create(this)` selects Paper or Folia scheduler.
4. **Library** — `SongCache` → `SongLibrary` (starts the loader thread and
   indexes songs immediately).
5. **Engine + dispatcher** — `BukkitNotePlayer` → `PlaybackEngine` →
   `PlaybackDispatcher(engine, platform, periodTicks)` → `dispatcher.start()`
   (starts the single repeating task).
6. **API** — `TofeMusicApi(dispatcher, songLibrary)`.
7. **Listeners/commands** — register `PlayerQuitListener`; wire `/musicdev`
   (dev) and `/music` (user command surface, via `MusicCommand`).

On `onDisable`: `musicAPI.shutdown()` → dispatcher cancels the task, drains
`stopAll()` on the owner thread, then shuts the executor down; the library's
loader executor is shut down.

> If you add a new component, wire it here, in this order, so its dependencies
> exist before it is constructed.

---

## 3. Song Loading Lifecycle

```
SongLibrary (TofeMusic-SongLoader thread unless cached)
        │
        ├─ index: Map<normalizedId, Path>   (built in rescan())
        ├─ parser registry: extension → SongParser
        └─ single-flight: ConcurrentHashMap<id, CompletableFuture<SongLoadResult>>

loadAsync(id)
  ├─ cache hit?              → completedFuture(Loaded(song))
  ├─ else computeIfAbsent    → supplyAsync(loadOnWorker, loaderThread)
  │      loadOnWorker: find file → pick parser → parse under ParserLimits
  │                    → cache.put → Loaded   | missing → NotFound
  │                    → ParseFailed on IOException/ParserException
  └─ whenComplete           → inflight.remove(id, future)   (single-flight releases)
```

- **Name normalization:** `"Bad Apple!!!"` → `"bad apple!!!"` (lowercase,
  extension stripped). Song ids are case-insensitive.
- **Concurrency guarantee:** two simultaneous `play` requests for the same song
  share one parse (`SongLibraryTest.loadAsyncParsesOffThreadWithSingleFlight`).
- **Blocking variant:** `SongLibrary.load(String)` runs `loadOnWorker` on the
  calling thread. Documented as blocking; used only where the caller explicitly
  accepts it.

---

## 4. Playback Lifecycle

```
MusicAPI.play(playerId, songName)
   └─ loadAsync → thenCompose →
        PlaybackDispatcher.playAsync(playerId, song, policy)   [owner thread]
           └─ PlaybackEngine.play → replaces existing session
              SessionState(song, policy) → sessions.put → fire onStart → snapshot
Every tick (single repeating task):
   submitTick() (coalesced) → owner thread → engine.tick()
     └─ advanceAll(deltaSeconds)
          for each ACTIVE session:
            position += min(deltaSeconds × tps, MAX_CATCHUP_TICKS=40)
            collect notes with tick ≤ position into per-player batch
            if position ≥ lengthTicks:
                loop policy? → wrap (reset pointers to loopStart, fire onLoop)
                else        → finish (fire onFinish, session reaped)
   dispatchBatch → NotePlayer.playBatch(playerId, notes)
     └─ BukkitNotePlayer → runOnEntity(player, ...) → playSound per note
User actions (all owner thread):
   pause/resume/stop → engine.pause/resume/stop → fire onPause/onResume/onStop
   stop() → sessions.remove + fire onStop (session reaped)
   PlayerQuitEvent → api.stop(playerId)
```

Key semantics:

- One session per player; starting a new song stops the old one.
- `positionTicks` is a `double`; notes play when `note.tick <= position`.
- Loop wrap uses `LoopPolicy.loopStartTick` (intro played once) and
  `LoopPolicy.maxLoopCount` (0 = infinite; session finishes after N loops).
- Finished/stopped sessions are reaped in `advanceAll` — no ghost sessions.

---

## 5. Thread Model (working summary)

| Thread | Name | Owns |
| --- | --- | --- |
| Region/main | (server) | entities, commands, events, sound emission via `runOnEntity` |
| Owner | `TofeMusic-Playback` | all engine mutation, tick loop, listener firing |
| Loader | `TofeMusic-SongLoader` | file I/O, parsing, cache population |

Rules you will use daily:

- **To change playback state from any thread:** `dispatcher.submit(...)` (block,
  ≤5 s) or `dispatcher.submitAsync(...)` (future). Never call the engine
  directly.
- **To emit a sound:** return through the engine → `NotePlayer.playBatch` →
  `PlatformScheduler.runOnEntity`. Never call `player.playSound` from a thread
  that isn't the entity's thread.
- **To schedule something later:** `platform.runOnMain` (Paper) /
  `platform.runOnEntity` (Folia-safe). Never `Bukkit.getScheduler()` directly.
- **To read state:** `api.getSession(playerId)` etc. — these block briefly on
  the owner thread (sub-millisecond work per tick) and are safe from any thread.

---

## 6. Testing Strategy (quick reference)

See [TESTING.md](TESTING.md) for depth. Quick rules:

- Pure unit tests using `TestSongs` fakes (`FakePlatform`,
  `CountingNotePlayer`, `NbsSpec`/`writeNbs` for real NBS bytes).
- Engine tests drive `advanceAll(double)` directly for deterministic timing —
  no sleeping, no wall-clock asserts.
- Library tests use a fake `SongParser` (counting parses, recording the thread
  name) to prove off-thread + single-flight behavior.
- Parser tests generate real NBS bytes in-memory and assert rejection of
  every `ParserLimits` bound.
- Anything needing the live `org.bukkit.Sound` enum is guarded by
  `assumeTrue(hasBukkitSounds())`.

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew test --no-daemon
```

---

## 7. Folder Structure

```
src/main/java/com/tofemusic/
  TofeMusicPlugin.java        Composition root (lifecycle + wiring)
  api/                        Public contract: MusicAPI (+ PlaybackOwner),
                              TofeMusicApi, SongLoadResult, PlaybackStartResult,
                              CacheStats, PlaybackListener, PlaylistAPI,
                              PlaylistResult, PlaylistListener, PlaylistInfo
  command/                    /music (user commands: MusicCommand, parser,
                              formatters, tab completer, Permissions,
                              PlaylistCommandParser, PlaylistFormatter) and
                              /musicdev executor + tab completer
  config/                     TofeMusicConfig (typed config view)
  engine/                     PlaybackDispatcher, PlaybackEngine, SessionState,
                              PlaybackScheduler, SongLibrary, SongCache, Metrics
  engine/sound/               NotePlayer, BukkitNotePlayer, SoundMapper
  listener/                   PlayerQuitListener
  messages/                   Messages (messages.yml loading + formatting)
  model/                      Song, SongMetadata, TempoMap, Note, Layer,
                              Instrument, Instruments, PlaybackSession,
                              PlaybackState, LoopPolicy, Playlist, PlaylistEntry,
                              PlaylistRepeat, PlaylistSnapshot
  parser/                     SongParser, ParserLimits, ParserException
  parser/nbs/                 NbsSongParser, NbsBinaryReader, LimitedInputStream
  platform/                   PlatformScheduler, Paper/Folia impls, Platforms
  playlist/                   PlaylistCoordinator, ActivePlaylist, PlaylistStore,
                              PlaylistYaml, PlaylistNames, PlaylistFormatException
src/main/resources/
  plugin.yml                  folia-supported: true, /music and /musicdev registration
  config.yml                  cache.*, scheduler.*, parser.*, commands.* defaults
  messages.yml                all user-facing text (prefix, errors, help, ...)
src/test/java/com/tofemusic/  tests mirroring the main packages
build.gradle                  Java 21 toolchain, folia-api + JUnit 5
```

---

## 8. Naming Conventions

| Concern | Convention | Example |
| --- | --- | --- |
| Public API types | `MusicAPI`, concrete impl `TofeMusicApi` | — |
| Sealed result unions | `<Noun>Result` + records `Loaded/NotFound/ParseFailed` (or `Started`) | `SongLoadResult` |
| Mutable engine cursor | package-private `final class SessionState` | — |
| Immutable snapshots | `PlaybackSession` (no setters) | — |
| Parsers | `<Format>SongParser implements SongParser` | `NbsSongParser` |
| Binary readers | `<Format>BinaryReader` | `NbsBinaryReader` |
| Threads | `TofeMusic-<Purpose>` | `TofeMusic-Playback` |
| Config keys | lowercase kebab, grouped: `cache.max-songs`, `parser.max-notes` | — |
| Test helpers | `Test<Name>` in `test` package | `TestSongs` |
| Metric fields | past tense counters | `sessionsStarted`, `notesPlayed` |
| Test method names | `<behavior>Under<Condition>` sentences | `catchUpIsCappedToPreventBursts` |

General rules: methods that block on the owner thread are named without "Async"
(except `submitAsync`/`loadAsync` which are async); methods returning
immutable/collections are copy-safe; extension points are interfaces, not
abstract classes.

---

## 9. How to Safely Add ...

### 9.1 A new command

1. Create `command/<Name>Command.java` implementing `CommandExecutor`
   (and `TabCompleter` if needed). Its only collaborators: `MusicAPI` and
   `PlatformScheduler`.
2. Use async API calls + `thenCompose`/`whenComplete` with the sealed result
   types; deliver messages to players via `platform.runOnEntity`.
3. Register in `TofeMusicPlugin.onEnable`: create with `musicAPI` + `platform`,
   `getCommand("name").setExecutor(...)`, `setTabCompleter(...)`.
4. Add the command + permission to `plugin.yml` (and `folia-supported` stays
   true — you used the platform abstraction, so nothing else needed).
5. Tests: keep command logic thin; anything testable (message text, result
   mapping) is factored into a pure helper with a unit test.

### 9.2 A new parser (new file format)

1. Implement `SongParser` (`format()`, `extensions()`, `parse(songId,
   InputStream)`). Throw `ParserException` on any invalid/oversized input.
2. Enforce `ParserLimits` — the parser receives it via constructor like
   `NbsSongParser(ParserLimits)`; reject counts and bytes the moment they are
   read. Wrap the stream with a `LimitedInputStream` (or equivalent) for the
   byte cap.
3. Output must be a `Song` (see invariant 2.11).
4. Register it in `TofeMusicPlugin.onEnable`: add to the `List.of(...)` passed
   to `SongLibrary`. The library indexes it automatically by extension.
5. Tests: generate in-memory bytes for your format (see
   `TestSongs.writeNbs` as the model) and cover: valid parse, metadata/loop
   fields, version rejection, each limit rejection, truncated input.

### 9.3 A new playback feature (e.g. volume per player, cross-fade, seek)

1. Decide where the state lives: **per-session mutable** → add fields to
   `SessionState` (package-private) and thread them through `PlaybackEngine`;
   **observable** → extend `PlaybackListener` with a new `default` method and
   fire it on the owner thread.
2. Keep the model immutable: if you need a new view, extend `PlaybackSession`
   with a new field (constructor is in `SessionState.snapshot()`), not with
   setters.
3. Route every new mutation through `PlaybackDispatcher`. No new scheduler
   tasks (invariants 2.7/2.8).
4. If it changes timing (e.g. catch-up behavior), update
   `MAX_CATCHUP_TICKS`-style constants with a regression test.
5. Tests: extend `PlaybackEngineTest` using `advanceAll(delta)` for
   determinism; assert both the state change and the reaping/listener behavior.

### 9.4 A new integration (GUI, Discord, another plugin)

1. Consume only `MusicAPI` and `PlaybackListener`. You should never import
   `engine.*` or `model` mutable types beyond `PlaybackSession`/`Song` snapshots.
2. Use the async API (futures) so your thread never blocks on the owner thread
   for longer than the 5 s timeout, and never block the owner thread.
3. Listen to `PlaybackListener` for state transitions; remember callbacks fire
   on the **owner thread** — do not do slow work inline; re-dispatch to your
   own thread if needed.
4. Ship your own tests against the API (fake via `TofeMusicApi` over a fake
   platform, or just unit-test your adapter given snapshots/result objects).

### 9.5 A new API endpoint

1. Add the method to `MusicAPI` and implement it in `TofeMusicApi` by
   delegating to `dispatcher` (playback state) or `library` (songs/cache).
   Never reach the engine or cache objects directly (invariant 2.3).
2. Choose the shape:
   - Reads of engine state → `Optional<PlaybackSession>` /
     `Collection`/`Set` (via `dispatcher.submit`).
   - Loads / async work → `CompletableFuture<SongLoadResult>`.
   - Mutations → `boolean` (did it happen) or `CompletableFuture` of the
     relevant result type.
3. JavaDoc the threading contract (async vs blocking ≤5 s) on the interface.
4. Add tests: for delegation logic (a fake dispatcher/library) and, where the
   behavior is nontrivial, an engine-level test.

---

## 10. Common Traps

- **Calling `submit` from the owner thread** (self-deadlock). The owner thread
  must only call `execute`/`submitAsync` or internal methods. Prefer composing
  futures instead of nesting blocking calls.
- **Holding a `PlaybackSession` across engine ticks and expecting it to move.**
  Snapshots are immutable; re-fetch via `api.getSession` to see progress.
- **Adding a listener that does slow work.** It blocks the owner thread and
  jitters every session. Re-dispatch to your own thread.
- **Creating scheduler tasks dynamically.** Always use the one repeating task.
- **Reading the songs index while `rescan` is running.** The index is a
  volatile immutable map; read once and iterate your copy.
- **Parsing on a region thread.** Never call `SongLibrary.load` (blocking) from
  a command/event handler; use `loadAsync`.
