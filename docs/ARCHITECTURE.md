# TofeMusic Architecture

**Version:** 0.8.0 · **Language:** Java 21 · **Platforms:** Paper and Folia · **Status:** core engine hardened, tested; live Folia smoke test still required before claiming Folia-ready

TofeMusic is a format-agnostic music engine for Minecraft servers. It loads songs
(such as `.nbs` files), parses them into an internal representation, and streams
them to players as Minecraft note-block sounds, layered, at the correct tempo,
with correct looping behavior — all while remaining safe on both Paper and
Folia's threading models and resilient to untrusted input.

This document is the authoritative description of the architecture. It explains
*what* exists, *why* each decision was made, which alternatives were rejected,
and how the pieces fit together. A new contributor should read this before
reading code.

---

## 1. Design Philosophy

Every structural decision in this codebase follows a small set of principles.
When you read code, you can check it against these.

1. **The engine knows nothing about Minecraft.**
   The playback core manipulates pure data (`Song`, `Note`, `SessionState`) and
   emits through the `NotePlayer` interface. Sound, entities, and Bukkit live
   only in `engine.sound` and `platform`. This is what makes the engine testable
   in pure JUnit and portable to future sound backends.

2. **One owner for every piece of mutable state.**
   Mutable playback state belongs to exactly one object that exactly one thread
   touches. There is no "shared mutable state with careful locking"; there is a
   single owner thread and everything else asks it politely.

3. **Serialize instead of synchronize.**
   Instead of fine-grained locks on maps and counters, all mutations funnel onto
   one thread. Ordering is trivially correct; there is nothing to deadlock.

4. **Immutable data crosses boundaries.**
   Any object handed to code outside its owning layer is immutable (records,
   `PlaybackSession` snapshots). Mutation is encapsulated and can never leak.

5. **Formats are plugins to a format-agnostic core.**
   The engine consumes `Song`. A parser is anything that can produce a `Song`
   from an `InputStream`. Adding MIDI, JSON, or a future format never touches
   the engine.

6. **Fail loudly, typed, and early.**
   Failure modes are modeled with sealed result types (`SongLoadResult`,
   `PlaybackStartResult`) rather than empty `Optional`s and nulls. Untrusted
   input is rejected as soon as a bound is exceeded.

7. **Untrusted input is always bounded.**
   Anything parsed from disk is constrained by `ParserLimits` (bytes, notes,
   layers, ticks). Memory safety is a property of the parser, not an accident.

8. **Threads are named, daemon, and single-purpose.**
   `TofeMusic-Playback`, `TofeMusic-SongLoader`. One job each. Both daemon so a
   crashed plugin cannot prevent JVM shutdown. Names are asserted in tests.

9. **Paper and Folia are first-class.**
   All scheduling goes through `PlatformScheduler`. Code that calls Bukkit
   scheduler APIs directly is a bug. Every new feature must run on both.

10. **Prefer zero scheduling to minimal scheduling.**
    The entire engine runs from **one** platform repeating task. No per-player
    tasks, no per-song tasks. Fewer tasks means fewer places for Folia region
    violations and fewer ticks being dropped.

---

## 2. High-Level Architecture

```mermaid
flowchart TB
    subgraph Entry["Entry Points (Bukkit-facing)"]
        CMD["command / MusicDevCommand"]
        EVT["listener / PlayerQuitListener"]
        PLG["TofeMusicPlugin (composition root)"]
    end

    subgraph API["Public API (com.tofemusic.api)"]
        MUS["MusicAPI interface"]
        API2["TofeMusicApi (implementation)"]
        RES["Result types: SongLoadResult, PlaybackStartResult, CacheStats"]
        LST["PlaybackListener"]
    end

    subgraph ENG["Playback Core (com.tofemusic.engine)"]
        DIS["PlaybackDispatcher"]
        PENG["PlaybackEngine"]
        SESS["SessionState"]
        SCHED["PlaybackScheduler"]
        LIB["SongLibrary"]
        CACHE["SongCache"]
        MET["Metrics"]
    end

    subgraph SND["Sound Emitter (com.tofemusic.engine.sound)"]
        NP["NotePlayer interface"]
        BNP["BukkitNotePlayer"]
        SM["SoundMapper"]
    end

    subgraph PARS["Parsing (com.tofemusic.parser)"]
        SP["SongParser interface"]
        LIM["ParserLimits"]
        NBS["NbsSongParser + readers"]
    end

    subgraph MOD["Pure Data Model (com.tofemusic.model)"]
        SONG["Song, SongMetadata, TempoMap"]
        N["Note, Layer, Instrument"]
        PS["PlaybackSession, PlaybackState, LoopPolicy"]
    end

    subgraph PLAT["Platform Abstraction (com.tofemusic.platform)"]
        PLS["PlatformScheduler"]
        PAP["PaperPlatformScheduler"]
        FOL["FoliaPlatformScheduler"]
    end

    subgraph CONF["Support (com.tofemusic.config)"]
        CFG["TofeMusicConfig"]
    end

    CMD --> MUS
    EVT --> MUS
    PLG --> MUS
    PLG --> CMD
    PLG --> CFG
    PLG --> PLS

    MUS --> API2
    API2 --> DIS
    API2 --> LIB
    API2 --> RES
    API2 --> LST

    DIS --> PENG
    DIS --> SCHED
    DIS --> MET
    PENG --> SESS
    PENG --> NP
    PENG --> LST
    LIB --> CACHE
    LIB --> SP

    NP --> BNP
    BNP --> PLS
    BNP --> SM

    SP --> NBS
    NBS --> LIM
    SP --> MOD
    NBS --> MOD

    SCHED --> PLS
    PLS --> PAP
    PLS --> FOL
```

### Dependency rules (the arrows that must never reverse)

- `model` depends on **nothing**. It is the leaf. No Bukkit imports, no engine
  imports, no parser imports. Enforced by convention and audited in review.
- `parser` depends only on `model` and `parser` (and `java.*`). Parsers never
  emit sounds, never schedule, never talk to the engine.
- `engine` depends on `model`, `engine.sound`, `platform`, and the **contract
  types** in `api` (`PlaybackListener`, `SongLoadResult`, `CacheStats`). It
  never depends on `command`, `listener`, or `plugin`.
- `api` depends only on `model` (plus `engine` internally for wiring, hidden
  behind `TofeMusicApi`).
- `command` and `listener` depend on `api`, `model`, and `platform`. They can
  never reach the engine directly.
- `platform` depends only on `org.bukkit` and `java.*`.
- `TofeMusicPlugin` is the only composition root. It wires everything.

---

## 3. Layer Responsibilities

### `com.tofemusic.model` — Pure data model

Records that describe a song and a session, with no behavior beyond trivial
derivations.

| Type | Purpose |
| --- | --- |
| `Song` | Format-agnostic song: id, metadata, tempo map, length, layers, instruments. Defensive copies its lists. |
| `SongMetadata` | Title, author, tempo, time signature, loop fields, format version. |
| `TempoMap` | Tick→seconds mapping with tempo changes; `secondsFor(endTick)` integrates tempo changes. |
| `Note` / `Layer` / `Instrument` | Immutable note, layer, and instrument records. |
| `LoopPolicy` | The **single source of truth** for looping (`enabled`, `loopStartTick`, `maxLoopCount`). |
| `PlaybackSession` | Immutable snapshot of a session (see §5.3). |
| `PlaybackState` | `PLAYING`, `PAUSED`, `STOPPED`, `FINISHED`. |
| `Instruments` | Vanilla instrument id → display name table (drift-guarded by tests). |
| `Playlist` / `PlaylistEntry` / `PlaylistRepeat` | Immutable playlist model (ordered song ids, name, repeat, shuffle). Equality compares song ids, not entry ids, so reloaded playlists compare equal. |
| `PlaylistSnapshot` | Immutable snapshot of an active playlist's runtime state (cursor, effective order, current song, repeat, shuffle, state, position). |

### `com.tofemusic.parser` — Song ingestion

- `SongParser` — the contract every format must implement:
  `format()`, `extensions()`, `parse(songId, InputStream) → Song`.
- `ParserLimits` — hard caps (bytes/notes/layers/ticks) applied during parsing.
- `ParserException` — typed parse failure.
- `parser.nbs` — the NBS implementation: `NbsSongParser`, `NbsBinaryReader`
  (little-endian decoding), `LimitedInputStream` (byte cap).

### `com.tofemusic.engine` — Playback core

- `PlaybackDispatcher` — the **only** entry point into playback state; owns the
  single owner thread and exposes `submit`/`submitAsync`/`execute`.
- `PlaybackEngine` — the actual state machine: sessions map, per-session
  advance, looping, catch-up cap, batching, reaping, listener firing.
- `SessionState` — package-private mutable cursor (position, layer pointers,
  state, loops fired). Invisible outside the engine.
- `PlaybackScheduler` — wraps the **one** platform repeating task.
- `SongLibrary` — song directory index, parser registry, async single-flight
  loading on the dedicated loader thread.
- `SongCache` — synchronized LRU cache of parsed songs with stats.
- `Metrics` — atomic counters (sessions, notes, ticks, loops).

### `com.tofemusic.engine.sound` — Sound emission

- `NotePlayer` — interface the engine emits into: `playBatch(playerId, notes)`.
- `BukkitNotePlayer` — the only Bukkit-facing implementation; hands each batch
  to the region/entity thread via `PlatformScheduler.runOnEntity`.
- `SoundMapper` — maps `Note` (instrument id, key, pitch, volume) → Bukkit
  `Sound`, pitch, volume. One shared constant table; drift-guarded by tests.

### `com.tofemusic.api` — Public contract

- `MusicAPI` — the interface third parties and commands use. Never exposes the
  engine or cache objects. Extends `PlaybackOwner`.
- `PlaybackOwner` — narrow playback surface (`loadSong`, async
  `playAsync`/`pauseAsync`/`resumeAsync`/`stopAsync`, `getSession`,
  `listSongs`) consumed by higher layers such as the playlist coordinator.
- `TofeMusicApi` — the implementation; thin delegation to dispatcher + library.
- `MusicAPI.getSessionAsync` — **non-blocking** session read via
  `PlaybackDispatcher.submitAsync`. GUI/overlay rendering must use this;
  the blocking `getSession` is only for command-thread reads. See
  [GUI_ARCHITECTURE.md](GUI_ARCHITECTURE.md).
- `SongLoadResult` / `PlaybackStartResult` — sealed, typed outcomes.
- `CacheStats` — cache metrics value object.
- `PlaybackListener` — observer callbacks (`onStart`, `onPause`, `onResume`,
  `onStop`, `onFinish`, `onLoop`), fired on the owner thread.
- `PlaylistAPI` / `PlaylistResult` (sealed) / `PlaylistListener`
  (`onStarted`, `onSongChanged`, `onStopped`, `onError`) / `PlaylistInfo` — the
  playlist surface commands and integrations use. See ADR-0014.

### `com.tofemusic.playlist` — Playlist runtime (see ADR-0014)

- `PlaylistCoordinator` — implements `PlaylistAPI` and listens to engine events.
  Owns the per-player `ActivePlaylist` cursors and drives `playAt` chains (with
  forward-skip for missing songs) over the `PlaybackOwner` seam. This is the
  only layer that links playlist state to engine playback.
- `ActivePlaylist` — one player's synchronized runtime cursor (effective order
  vs. persisted order, current index, repeat, shuffle, fresh-start flag,
  anchored shuffle toggle).
- `PlaylistStore` / `PlaylistYaml` / `PlaylistNames` — persistence. Deterministic
  hand-rolled YAML subset, atomic temp-file writes on a dedicated
  `TofeMusic-PlaylistIO` daemon thread, slugged case-insensitive file names.

### `com.tofemusic.command` / `com.tofemusic.listener` / `com.tofemusic.messages` — Bukkit entry points

- `MusicCommand` — the `/music` user command surface: executor + tab completer,
  the only Bukkit-glue class. Parsing (`MusicCommandParser`), completion
  (`MusicTabCompleter`), and rendering (`MusicHelpFormatter`,
  `SongListFormatter`, `SongInfoFormatter`) are pure and unit-tested. Delegates
  playback to `MusicAPI`; never touches the engine. See ADR-0013.
- `MusicDevCommand` — `/musicdev` executor + tab completer. Async, uses sealed
  results, delivers messages on the entity thread.
- `Messages` — loads `messages.yml`, applies `{placeholder}` substitution and
  `&` color codes, with code-side fallbacks.
- `PlayerQuitListener` — stops a player's session on disconnect.

### `com.tofemusic.platform` — Server abstraction

- `PlatformScheduler` — `runRepeating`, `runOnMain`, `runOnEntity` (+ `Task`).
- `PaperPlatformScheduler` — maps to the Bukkit scheduler (main thread).
- `FoliaPlatformScheduler` — maps to the Folia global/entity schedulers.
- `Platforms` — runtime detection of Folia via class presence.

### `com.tofemusic.config` — Configuration

- `TofeMusicConfig` — typed view over `config.yml` (`cache.*`, `scheduler.*`,
  `parser.*`, `commands.*`), producing a `ParserLimits` instance.

### `com.tofemusic.TofeMusicPlugin` — Composition root

Constructs config → platform → cache → library → engine → dispatcher → API →
store → playlist coordinator → listeners → command. Registers the coordinator as
a playback listener and the command as a playlist listener. Owns lifecycle
(`onEnable`/`onDisable`, flushing the playlist store on shutdown).

---

## 4. Thread Ownership Model

```mermaid
flowchart LR
    subgraph RegionThreads["Server region / main threads (Paper main or Folia entity/region)"]
        CMD["/music and /musicdev commands"]
        EVT["PlayerQuitEvent"]
        PLY["sound emission (runOnEntity)"]
        REP["one repeating task → submitTick()"]
    end

    subgraph Owner["TofeMusic-Playback (daemon, single thread)"]
        DIS["PlaybackDispatcher executor"]
        ENG["PlaybackEngine mutations"]
        TICK["tick loop"]
        FIR["listener callbacks"]
    end

    subgraph Loader["TofeMusic-SongLoader (daemon, single thread)"]
        PARSE["file read + parse"]
    end

    subgraph PlaylistIO["TofeMusic-PlaylistIO (daemon, single thread)"]
        PWRITE["atomic playlist file writes"]
    end

    CMD -->|"submitAsync / submit"| DIS
    EVT -->|"submit (stop)"| DIS
    REP -->|"submitTick()"| DIS
    DIS -->|"engine.tick() every 50ms"| ENG
    ENG -->|"playBatch → runOnEntity"| PLY
    LIB -->|"loadAsync → supplyAsync"| PARSE
    COORD["PlaylistCoordinator (listens to engine events)"] -.->|"playAt chains over PlaybackOwner"| DIS
    PWRITE -->|"scheduleSave / rename"| STORE["PlaylistStore"]
```

| Thread / context | Owns | Must never do |
| --- | --- | --- |
| Region/main thread | Bukkit entities, commands, events, sound emission | Parse big files, mutate engine state directly |
| `TofeMusic-Playback` (owner) | All `PlaybackEngine`/`SessionState` mutation, tick loop, listener firing | Block on `runOnEntity` result, call blocking `submit` on itself |
| `TofeMusic-SongLoader` (loader) | Disk I/O, parsing, cache population | Touch engine state, schedule, emit sounds |
| `TofeMusic-PlaylistIO` | Playlist file reads/writes/renames | Touch engine state, mutate in-memory cursors |
| Global-region repeating task | Fires `submitTick()` only | Anything else |

The `PlaylistCoordinator` itself owns no thread: its cursors are synchronized
and mutated from the command (region) thread and the owner-thread listener
callbacks, while persistence runs on `TofeMusic-PlaylistIO`. Advancement
reuses the owner thread — when a song finishes, the coordinator's `onFinish`
callback chains the next song directly, so no per-song scheduler task exists.

The **only** cross-thread boundary the engine crosses is the sound-emission
boundary: `PlaybackEngine` (owner thread) → `BukkitNotePlayer.playBatch` →
`PlatformScheduler.runOnEntity` → region thread. The boundary is one
directional method call; nothing comes back.

---

## 5. Key Architectural Decisions

Each decision is presented as: **problem → rejected alternatives → decision →
why it wins.** These are the decisions that future work must not accidentally
undo.

### 5.1 The engine is separated from the parser

- **Problem:** Parsing is I/O-heavy, CPU-heavy, and (for arbitrary file formats)
  a security surface. Playback is a real-time loop with strict latency
  requirements. Coupling them means a slow or malicious file can jitter or
  freeze playback.
- **Rejected:** Parsing inline during play; parsing eagerly at startup; parsing
  on the region thread.
- **Decision:** Parsers live behind `SongParser`, run on a dedicated loader
  thread, and produce `Song`. The engine consumes only `Song`.
- **Why it wins:** Load latency never affects tick latency. A broken parser
  cannot corrupt playback state. The loader thread is the natural place to
  enforce `ParserLimits` without starving the engine.

### 5.2 `Song` is format-agnostic

- **Problem:** If the core understood NBS specifically, every new format (MIDI,
  JSON, future versions) would require rewriting the engine.
- **Rejected:** A `Song` model coupled to NBS field names; parallel engines per
  format.
- **Decision:** `Song` is a pure, tempo-parameterized abstraction: length in
  ticks, a `TempoMap`, layers of `Note`s, instruments, metadata.
- **Why it wins:** Formats are additive. NBS v6, MIDI, or a web upload all end
  the same way: `Song`. The engine, cache, API, and UI never change.

### 5.3 `PlaybackSession` is immutable (a snapshot)

- **Problem:** Commands, listeners, and third-party API consumers need to read
  session state. If the object handed out were the live mutable state, any
  caller could corrupt a running session by calling a setter.
- **Rejected:** Defensive copies on every read (torn reads between copies, easy
  to forget); exposing the mutable cursor.
- **Decision:** `PlaybackSession` is a fully immutable record-like snapshot with
  no setters. The engine hands out fresh snapshots whenever state is read.
- **Why it wins:** Safety by construction — callers cannot corrupt state. Tests
  assert this directly (`snapshotIsImmutable`). It also makes listeners safe:
  they observe a consistent point-in-time view.

### 5.4 `SessionState` is internal to the engine

- **Problem:** The mutable cursor (position, per-layer pointers, loops fired)
  is the exact thing that must never escape, or concurrent read/write bugs
  reappear.
- **Rejected:** Making it public "for convenience".
- **Decision:** `SessionState` is package-private, and its mutators are only
  invoked by `PlaybackEngine` on the owner thread. The only view exported is
  `snapshot()`.
- **Why it wins:** Encapsulation of the cursor is the entire concurrency story.
  If `SessionState` is ever public, the single-owner invariant is void.

### 5.5 `PlaybackDispatcher` exists to guarantee single ownership

- **Problem:** Playback state is mutated from many entry points (command
  threads, event threads, the tick loop, API callers). The original code raced:
  concurrent `pause()`/`resume()`/`stop()` and tick advancement corrupted
  sessions.
- **Rejected:** Fine-grained locking (deadlock-prone, ordering ambiguity);
  optimistic/retry concurrency (complex, still racy); "just use
  `ConcurrentHashMap`" (does not make multi-field transitions atomic).
- **Decision:** `PlaybackDispatcher` owns a single daemon thread
  (`TofeMusic-Playback`). Every engine mutation and the tick loop itself are
  serialized onto it. Callers use `submit` (blocking, ≤5s) or `submitAsync`
  (future). The engine's mutators are package-private; only the dispatcher is
  public.
- **Why it wins:** Ordering is total and trivially correct. There is nothing to
  lock. Reads are serialized through the same thread, so they never observe a
  half-applied transition. The cost — a bounded queue and ≤5s worst-case
  blocking reads — is negligible for a music engine.

### 5.6 There is only one scheduler

- **Problem:** Early designs considered one repeating task per player, per
  song, or per session. On Folia each scheduled region task must be
  per-entity; a per-session/per-player task storm is a performance and
  ordering hazard.
- **Rejected:** Per-player tasks, per-session tasks, spawning tasks dynamically.
- **Decision:** `PlaybackScheduler` registers **one** platform repeating task
  (config `scheduler.period-ticks`, default 1 tick). It calls
  `dispatcher.submitTick()`, which coalesces overlapping submissions via a
  `tickPending` CAS flag so only one pending tick is ever queued.
- **Why it wins:** Constant scheduling cost regardless of player/song count.
  Tick coalescing guarantees the engine never falls behind itself under load.
  The single task is also the single place Folia region safety must be
  maintained.

### 5.7 Song loading is asynchronous and single-flight

- **Problem:** Parsing a 40k-note song takes hundreds of milliseconds. On the
  region thread that freezes a region; synchronously per request, concurrent
  `/musicdev play` calls for the same song would parse it repeatedly.
- **Rejected:** Parsing on the calling thread; eager startup parsing; parsing
  on the owner thread (would stall playback).
- **Decision:** `SongLibrary.loadAsync` parses on `TofeMusic-SongLoader` and
  deduplicates concurrent requests for the same song through a
  `ConcurrentHashMap<String, CompletableFuture<SongLoadResult>>` single-flight
  map. The synchronous `load()` remains for internal callers who explicitly
  accept blocking.
- **Why it wins:** No region stalls, no duplicate parses, typed results that
  distinguish `NotFound` from `ParseFailed`. Callers compose with
  `thenCompose` so the whole command path is async end-to-end.

### 5.8 The cache is a bounded, synchronized LRU

- **Problem:** Parsed songs are large; unbounded retention leaks memory. Naive
  eviction surprises admins.
- **Rejected:** Unbounded map; per-load reloading.
- **Decision:** `SongCache` is an access-order `LinkedHashMap` with
  `removeEldestEntry` (LRU), bounded by `cache.max-songs` (default 64),
  synchronized for safe cross-thread use, tracking hits/misses/evictions in
  `CacheStats`.
- **Why it wins:** Predictable memory, hot songs stay hot, and `CacheStats`
  gives operators visibility. Synchronization is trivial because the critical
  sections are single-map operations.

### 5.9 The parser pipeline is layered and bounded

- **Problem:** Crafted NBS files can claim huge counts (notes, layers, ticks)
  or enormous length fields, exhausting memory or hanging the loader.
- **Rejected:** Trusting the file.
- **Decision:** `InputStream → LimitedInputStream (byte cap) →
  NbsBinaryReader (little-endian, bounded strings) → header → notes (limits) →
  layer metadata → custom instruments → buildSong`. Every bounded quantity is
  checked the moment it is read: version, layer count, tick count, note count,
  string length, and total bytes. Violations throw `ParserException`.
- **Why it wins:** Memory safety is guaranteed by the parser's structure, not
  by hope. Limits are config-driven (`parser.*`) and each is regression-tested.

### 5.10 Loop behavior has a single source of truth

- **Problem:** Loop data lived in metadata *and* in per-call flags, and the
  engine ignored the metadata — so a file that declared a loop start tick
  played the intro on every repeat.
- **Rejected:** Keeping two loop models.
- **Decision:** `LoopPolicy` is the one model (`enabled`, `loopStartTick`,
  `maxLoopCount`). `fromMetadata` derives it from the song, `fromFlag` from
  command intent. The engine honors `loopStartTick` (resets layer pointers to
  the first note ≥ start tick, so the intro plays once) and `maxLoopCount`
  (0 = infinite; the session finishes after N loops).
- **Why it wins:** One object, one set of semantics, fully tested
  (`loopHonoursLoopStartTickWithoutReplayingIntro`,
  `loopHonoursMaxLoopCountThenFinishes`).

### 5.11 Failure is modeled with sealed result types

- **Problem:** `Optional<Song>` cannot distinguish "song not found" from "song
  failed to parse". Callers guessed.
- **Rejected:** Nulls; thrown exceptions across the API boundary.
- **Decision:** `SongLoadResult` (`Loaded`/`NotFound`/`ParseFailed`) and
  `PlaybackStartResult` (`Started`/`NotFound`/`ParseFailed`) are sealed
  interfaces with records. Consumers must switch exhaustively (Java 21 pattern
  matching).
- **Why it wins:** Callers handle every case; the compiler enforces it; no
  ambiguous empty optionals.

### 5.12 The platform abstraction is the only path to Bukkit scheduling

- **Problem:** Bukkit's scheduler on Paper (main-thread only) and Folia
  (region/entity-thread only) are semantically incompatible. Code written for
  one breaks on the other.
- **Rejected:** Targeting one platform; `BukkitRunnable` everywhere.
- **Decision:** All scheduling flows through `PlatformScheduler`, with a
  `PaperPlatformScheduler` and `FoliaPlatformScheduler` selected at runtime by
  `Platforms.create`. `runOnEntity` is the sanctioned way to touch an entity's
  state.
- **Why it wins:** Paper and Folia remain first-class with zero per-feature
  branching. `folia-supported: true` in `plugin.yml` is a promise the code
  honors.

---

## 6. Playback Flow

```mermaid
sequenceDiagram
    autonumber
    actor P as Player
    participant CMD as MusicDevCommand<br/>(region/main thread)
    participant API as TofeMusicApi
    participant LIB as SongLibrary
    participant LDR as TofeMusic-SongLoader
    participant DIS as PlaybackDispatcher
    participant ENG as PlaybackEngine<br/>(owner thread)
    participant NP as BukkitNotePlayer
    participant ENT as Entity thread

    P->>CMD: /musicdev play badapple
    CMD->>API: play(playerId, "badapple")
    API->>LIB: loadAsync("badapple")
    LDR->>LIB: parses file → SongLoadResult.Loaded(song)
    LIB-->>API: CompletedFuture<Loaded>
    API->>API: LoopPolicy.fromMetadata(song.metadata())
    API->>DIS: playAsync(playerId, song, policy)
    DIS->>ENG: submitAsync → engine.play(...)
    ENG->>ENG: new SessionState, sessions.put, onStart(listener)
    ENG-->>DIS: snapshot
    DIS-->>API: CompletableFuture<PlaybackSession>
    API-->>CMD: PlaybackStartResult.Started(session)
    CMD-->>P: "Now playing 'badapple' ..." (via runOnEntity)

    loop every scheduler.period-ticks (default 1 tick = 50 ms)
        RegionTask->>DIS: submitTick()
        DIS->>ENG: engine.tick() (owner thread)
        ENG->>ENG: advanceAll(elapsedSeconds)
        ENG->>ENG: per active session: advance → collectNotes → batch
        ENG->>NP: playBatch(playerId, [notes...])
        NP->>ENT: runOnEntity(player, ...)
        ENT-->>P: player.playSound(...) per note
    end
```

Key properties of the flow:

- The command thread only ever submits; it never blocks on parsing, and its
  response is delivered back on the entity thread.
- All engine state transitions (`play`/`pause`/`resume`/`stop`, position
  advance, finish) happen on the owner thread, in strict FIFO order.
- Sound emission is the only place the owner thread hands work to another
  thread, and it is one batched call per player per tick.

---

## 7. Concurrency Model

The model is: **single-writer, serialized readers, one sound handoff.**

```mermaid
flowchart TD
    subgraph Owner["TofeMusic-Playback"]
        A["engine.tick() / play / pause / resume / stop"]
        B["SessionState mutations"]
        C["listener firing"]
        D["batch → NotePlayer.playBatch"]
    end

    Owner -->|"runOnEntity"| SND["region/entity thread plays sounds"]

    subgraph Readers["Callers (region threads, API consumers)"]
        E["submit(): blocking ≤5s"]
        F["submitAsync(): CompletableFuture"]
    end

    Readers -->|"serialized through owner thread"| Owner
```

1. **Writes:** all go through the owner thread. The `sessions` map is a
   `ConcurrentHashMap` defensively, but it is only ever accessed on the owner
   thread via the dispatcher.
2. **Reads:** `getSession`, `activePlayers`, `activeSessionCount`,
   `totalNotesPlayed` run `submit` and execute on the owner thread too, so they
   see a consistent, ordered view. Blocking reads wait at most
   `SUBMIT_TIMEOUT_SECONDS` (5 s); in practice the owner's per-tick work is
   sub-millisecond.
3. **Cross-thread handoff:** only `runOnEntity`/`runOnMain` inside the
   `NotePlayer` implementation. One-way, no return channel.
4. **Metrics** use atomics because they are read by API calls on other threads.
5. **Library/cache:** the loader thread is single-threaded; the cache is
   synchronized; the index is an immutable volatile map swapped on `rescan`.

---

## 8. Lifecycles

### 8.1 Plugin enable

1. `onEnable` → `saveDefaultConfig()` → load `TofeMusicConfig`.
2. Ensure `plugins/TofeMusic/songs/` exists (disable the plugin if not).
3. `Platforms.create(this)` picks Paper or Folia scheduler.
4. Build `SongCache` → `SongLibrary` (scans + indexes songs; loader thread
   starts) → `BukkitNotePlayer` → `PlaybackEngine` → `PlaybackDispatcher`.
5. `dispatcher.start()` — starts the single repeating task.
6. Build `TofeMusicApi`, register `PlayerQuitListener`, register `/musicdev`.

### 8.2 Song loading

1. `loadAsync(name)` normalizes the name (lowercase, strips extension).
2. Cache hit → completed `Loaded` future.
3. Otherwise single-flight: first request creates
   `supplyAsync(loadOnWorker, loaderThread)`; concurrent requests share it.
4. `loadOnWorker`: resolve index → pick parser by extension → parse under
   `ParserLimits` → put in cache → `Loaded`; missing → `NotFound`; failure →
   `ParseFailed`.

### 8.3 Playback

1. `play(playerId, song, policy)` — replaces any existing session for the
   player, creates a `SessionState`, fires `onStart`.
2. Every tick, `advanceAll` advances each **active** session by
   `elapsedSeconds × tps` (tempo-aware), capped at `MAX_CATCHUP_TICKS = 40`
   per tick. Notes with `tick <= position` are collected per player.
3. On reaching `lengthTicks`: if looping, wrap (per `LoopPolicy`) and fire
   `onLoop`; else finish, fire `onFinish`, and the session is reaped.
4. `dispatchBatch` sends one batch per player to `NotePlayer`.

### 8.4 Shutdown

1. `onDisable` → `playlistCoordinator.shutdown()` (flush pending playlist
   writes, then `TofeMusic-PlaylistIO` `shutdownNow()`).
2. `musicAPI.shutdown()`.
3. Dispatcher: cancel the repeating task, run `engine.stopAll()` on the owner
   thread (draining pending work, firing `onStop`), then `shutdownNow()`.
4. Library: `loaderExecutor.shutdownNow()`.

---

## 9. Future Extension Points

The architecture deliberately leaves seams open. None of these require an
engine rewrite:

| Extension | Seam | What is required |
| --- | --- | --- |
| New file format (MIDI, JSON, ...) | `SongParser` | Implement `SongParser`, register in the plugin's parser list. |
| New NBS version | `NbsSongParser` | Extend header/note decoding; keep `Song` output. |
| Queueing / next-up beyond playlists | `PlaybackOwner` + `PlaylistCoordinator` | Sequencing lives above the session; extend the coordinator's cursor model. |
| GUI | `MusicAPI` | The command layer is one consumer; a GUI is another. |
| Integrations (discord, websites, plugins) | `MusicAPI` + `PlaybackListener` | Pure client of the API; never touches the engine. |
| New sound backend | `NotePlayer` | New implementation; engine unchanged. |
| Regional/per-entity playback | `PlatformScheduler` + `NotePlayer` | Already expressed through the abstraction. |
| Instrument packs / custom sounds | `SoundMapper` | Replace/extend the mapping table. |
| Performance tuning | `SongCache`, `Metrics`, `MAX_CATCHUP_TICKS` | Config-driven knobs + counters. |

---

## 10. Why This Architecture Avoids Future Rewrites

1. **The format is the only thing that changes per song source.** `Song` is
   stable, so new formats are pure additions (`SongParser`). This is the
   highest-velocity axis of a music engine, and it is sealed off.
2. **Concurrency is solved once.** The single-owner design means new features
   never need to "add a lock". Features that touch playback state simply route
   through the dispatcher. A rewrite to fix races is therefore never needed
   again.
3. **Bukkit is quarantined.** `NotePlayer` and `PlatformScheduler` are the only
   seams where Minecraft specifics enter. Server API churn (Paper/Folia/1.x)
   is absorbed in two small classes.
4. **Mutation is encapsulated.** Immutable snapshots mean external code —
   commands, GUI, integrations — can grow without ever being able to corrupt
   engine state, so scaling the ecosystem does not require hardening the core.
5. **Failure modes are explicit.** Sealed result types mean new failure
   categories are added in one place and the compiler forces every consumer to
   handle them; there is no ambient "return null and hope" to refactor later.
6. **Testing is aligned to the seams.** Every layer boundary has a pure
   testable surface (engine with a fake `NotePlayer`, library with a fake
   `SongParser`, parser with byte arrays). This keeps the code base safe to
   change even as it grows to "one of the largest Minecraft music engines".

---

*See also: [DEVELOPMENT_GUIDE.md](DEVELOPMENT_GUIDE.md) for workflows,
[CONTRIBUTING.md](CONTRIBUTING.md) for engineering rules,
[TESTING.md](TESTING.md) for the test strategy, and
[ROADMAP.md](ROADMAP.md) for the phased plan.*
