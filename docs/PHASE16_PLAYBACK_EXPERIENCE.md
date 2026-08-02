# Phase 16 — TofeMusic 0.7.0 · Playback Experience: Queue, Now Playing & the Click Grammar

**Scope:** the playback *experience* layer. A per-player **queue** becomes the single
runtime sequencing state; **playlists become templates that seed the queue**; the GUI
gains a live **Now Playing** screen, a **consistent click grammar** (left / right /
shift+left / shift+right), and a **better playlist workflow**. The playback engine,
schedulers, threading, storage, parsers, `Song`/snapshot model, and `PlaybackListener`
are frozen. `MusicAPI` and `PlaylistAPI` are unchanged (additive only); the engine still
sees exactly one `Song` at a time (the roadmap sequencing rule).

**Status:** Design only — no code, no commits, no refactoring. This document is the
blueprint for implementation (each migration step in §14 lands independently with the
suite green).

---

## 1. Vision & priorities

Today the player has two mental models that do not compose: a **playlist session** (a
cursor over a persisted order) and a **direct session** (one song). The bar treats them
differently (playlist prev/next live, direct prev/next inert), and "interrupting" a
playlist with a direct song is a special case. There is no "up next" anywhere.

Phase 16's answer: **one sequencing model — the queue — and it is always visible.**

> **UX philosophy in one sentence:** *whatever you hear is the head of a queue, and the
> queue is one click away.*

Priorities, highest to lowest:

1. **Up next is always visible.** A Now Playing screen renders the live song and the
   queue; the bar status shows position ("3 of 12 · from Playlist X").
2. **Add music from anywhere, choose *when*.** Two gestures: **play next** (shift+left)
   and **add to queue** (shift+right) — *near* vs *later*.
3. **One sequencing model.** A queue session (which may have been seeded by a playlist,
   a favorites list, or a single song) drives prev/next/repeat/shuffle/advance. No more
   dual-mode bar logic, no special "interruption" rule.
4. **Playlists are recipes, the queue is the kitchen.** A playlist is a persisted
   template; starting it bakes its order into your queue. Editing the recipe never
   edits the running queue.
5. **Consistency of gestures.** The same four-click grammar works on every song-bearing
   row in every screen.

### 1.1 Non-goals

- No engine, parser, scheduler, storage, or threading changes.
- No seeking and no cross-fading (unchanged non-goals from Phase 4).
- **Queue persistence on disk** — deliberately non-persistent (§5.4).
- No true keyboard shortcuts / hotkeys beyond what vanilla chest GUIs expose (§9).
- No multi-format or metadata-tag features (future phases).

---

## 2. Goals

1. A `QueueAPI` with `enqueue` (append), `playNext` (after current), `remove`,
   `move`, `clear`, `playNow`, `getQueue`, and typed `QueueResult`s (§6.1).
2. A `PlaybackQueue` runtime model generalizing `ActivePlaylist`, plus an immutable
   `QueueSnapshot` for listeners, commands, and the GUI (§5).
3. A `QueueListener` so the GUI refreshes the bar and Now Playing on structural
   queue changes — additive, non-breaking (§6.2).
4. A **click grammar** implemented once in dispatch: shift+left = play next,
   shift+right = add to queue, right = context action, left = primary (§9).
5. A live, interactive **Now Playing** screen with the queue ("Up Next") rendered
   inside it (§10).
6. A better playlist workflow: add-to-playlist picker, **save queue as playlist**,
   and in-place reorder inside the Playlist view (§11).
7. Queue/playlist integration under the seed model, honoring the Repeat-ALL
   seam reserved in GUI_ARCHITECTURE §15.1 (§12).
8. Every decision documented with *why it beats the current design* (§4–§13).
9. Full suite green at every migration step; `QueueAPI` additive; no public API
   breakage (§14, §15).

---

## 3. UX philosophy

1. **The queue is the truth.** What plays next is data, not a consequence. Any screen
   can answer "what's up next" without telepathy.
2. **Every song is a control.** The four-gesture grammar (§9) is printed once on Main
   and is identical on every song-bearing row.
3. **Near vs later.** One gesture says "after this song", the other says "at the end".
   No menus, no confirmations, no pickers for the common case.
4. **Playlists are reusable recipes.** Creating/editing a playlist never touches what
   you're hearing; starting one bakes a fresh queue.
5. **State is visual, lore is minimal.** The playing row glows with `▶`/`⏸`, queue rows
   show their position number, the bar shows position count — no lore required.
6. **Chrome never moves.** Header rules, context-row rules, and the player bar are
   unchanged from Phase 15; the new Now Playing screen uses the same chrome.

**Why this is better than the current design:** today "what plays next" is implicit (the
playlist cursor) or nonexistent (direct play), and the two session types have *different*
bar behavior, which the player must learn. A single visible queue makes the model
uniform, self-documenting, and operable from any screen.

---

## 4. Architecture

### 4.1 Layering

```
Songs / Favorites / Playlists / single song   ──produce──▶   PlaybackQueue (per player, runtime, mutable)
                                                               │
PlaybackQueue ──feeds ONE Song at a time──▶ PlaybackEngine   (frozen: single owner, LoopPolicy, onFinish)
                                                               │
                                    PlaylistCoordinator (implements PlaybackListener, PlaylistAPI, QueueAPI)
```

- **`PlaybackQueue`** (new, package-private in `com.tofemusic.playlist`) is the runtime
  sequencing state — a generalization of today's `ActivePlaylist` (§5.2).
- **`PlaylistCoordinator`** stays the *single* owner of runtime sequencing: it now
  implements `PlaylistAPI` **and** `QueueAPI` and continues to react to engine events as
  a `PlaybackListener`. One class, one map of per-player queues, one advance path.
- **`PlaybackEngine`** is untouched. It still owns one `Song` per player; the coordinator
  decides what that `Song` is. Advancement stays **event-driven** (`onFinish`), so the
  "exactly one scheduler task" invariant is untouched and no new thread is created.
- **Persistence** stays on the existing `PlaylistStore` I/O thread and is used **only for
  playlists**. Queues never touch disk (§5.4).

### 4.2 The seed model

Every playback *starts* from a producer:

| Producer | What seeds the queue |
| --- | --- |
| `PlaylistAPI.start(player, X)` | Queue = X's effective order (shuffle honored), `sourceName = "X"`, repeat = X's `PlaylistRepeat` |
| `QueueAPI.playNow(player, song)` | Queue = `[song]`, `sourceName = null` |
| `QueueAPI.enqueue(player, song)` on idle | Queue = `[song]` and it **starts playing** |
| `QueueAPI.playNext(player, song)` on idle | same as enqueue on idle |

Once a queue exists, **the playlist is no longer consulted for sequencing**. Manual
`enqueue`/`playNext` inserts extend the running queue (they never rewrite the stored
playlist). Starting a *different* playlist replaces the queue. Playing a single song
replaces the queue with a one-entry queue.

**Why this is better than the current design:**

- Today `ActivePlaylist` *is* the runtime order, but only for playlists; direct songs
  have no runtime list, so the bar's prev/next must go inert and "interruption" must be
  special-cased in `onStart`. With one queue, prev/next/repeat/shuffle/advance work the
  same for a 1-song direct play and a 200-song playlist. Direct play is just a
  one-entry queue; "interruption" is just "the queue was replaced".
- The stored playlist stops being confused with the live cursor. Today `setRepeat`/
  `setShuffle` on the *stored* playlist hot-edits the *running* cursor and even
  restarts the current song (the `restartCurrent` path). Under the seed model, editing
  a recipe is a pure, safe, restart-free operation; the next `start` bakes it in.
- The GUI's two-mode resolution (`playlistActive` vs direct in `buildTransport`,
  `playPause`, `previousTrack`…) collapses to one mode: *is there a queue?*

### 4.3 Threading

Identical contract to today: per-player `PlaybackQueue` is mutated from the command
(region) thread and the owner-thread listener callbacks; every mutation is
`synchronized` on the queue. Advancement uses the non-blocking `PlaybackOwner` surface
(`playAsync`/`stopAsync`/`getSessionAsync`), so the coordinator never blocks the owner
thread and no GUI/overlay path ever blocks on it (ADR-0015 stays intact). Queue writes
are in-memory only.

---

## 5. Data models

### 5.1 `QueueEntry` (immutable record)

```java
public record QueueEntry(String songId, QueueOrigin origin, boolean manual) {}
```

- `songId` — normalized library id (the existing string identity used everywhere).
- `origin` — where this entry came from: `SEED` (baked from a producer) or `MANUAL`
  (added by enqueue/playNext). Used only for display markers and "save queue" labelling,
  never for sequencing logic.
- `manual` — convenience flag (`origin == MANUAL`); kept out of future formats.

**Why:** a plain ordered list of song ids is the same identity the library, cache,
playlists, favorites, and commands already use; queue entries carry *no* playback data
(that lives in `Song`), so the queue stays cheap, format-agnostic, and future-proof for
new parser formats.

### 5.2 `PlaybackQueue` (mutable, package-private — generalizes `ActivePlaylist`)

| Field | Meaning |
| --- | --- |
| `List<QueueEntry> entries` | ordered runtime list (this is the queue) |
| `int currentIndex` | -1 when nothing is playing |
| `PlaybackState state` | PLAYING / PAUSED / STOPPED |
| `RepeatMode repeat` | the runtime repeat — **unified** (§5.5) |
| `boolean shuffle` | runtime shuffle flag |
| `List<String> history` | bounded back-stack (song ids already played in this queue) for `previous` |
| `String sourceName` | the playlist that seeded this queue, or null |
| `long version` | monotonic mutation counter (stale-callback guard, §7.3) |
| `boolean freshStart`, `boolean restarting` | kept from `ActivePlaylist` (start/restart flag mechanism, unchanged) |
| `Random random` | seeded shuffle |

Cursor math (reused and extended from `ActivePlaylist`):

- `nextIndex()` — `currentIndex + 1`; wraps to 0 on `RepeatMode.ALL`, else -1 at the end.
- `manualNextIndex()` / `previousIndex()` — wrap around the whole queue (existing behavior).
- `previousIndex()` prefers popping `history` before the queue-wrapped index when history
  exists, so back-tracking retraces what you actually heard.

**Why:** `ActivePlaylist` already encodes 80% of this (ordered list, cursor, shuffle
anchor, repeat, restart flag). Generalizing it — rather than bolting a queue *beside*
playlists — is the difference between two overlapping systems and one coherent one.

### 5.3 `QueueSnapshot` (immutable — same pattern as `PlaylistSnapshot`)

```java
public final class QueueSnapshot {
    UUID playerId;              String sourceName;
    int currentIndex;           List<QueueEntry> entries;   // ordered copy
    String currentSongId;       RepeatMode repeat;          boolean shuffle;
    PlaybackState state;        double positionTicks;
    List<QueueEntry> nextUp;    // bounded preview (currentIndex+1 … +N)
}
```

- `nextUp` is a **bounded preview** (e.g. next 6), so rendering the Now Playing screen
  never copies the whole queue on a 1 Hz tick.
- `PlaylistSnapshot` is **retained unchanged** for stored-playlist views and command
  formatters (§12.2).

**Why:** immutable snapshots crossing boundaries is the proven invariant (ARCHITECTURE
§5.3, ADR-0002); the GUI and commands already consume `PlaylistSnapshot` the same way.
`nextUp` keeps the hot tick path O(preview) instead of O(queue).

### 5.4 Queue persistence — **intentionally non-persistent**

The queue is **never written to disk**. On quit, close, or server stop it is discarded;
the player rejoins silent (the same as a direct session today).

**Why this is better than persisting:**

- Queues are *session* state by definition ("up next"). Spotify, YouTube, and Apple
  Music do not restore ad-hoc queues across sessions.
- Persistence would add a new file format, a load-on-join path, versioning, a new I/O
  thread or heavy reuse of `PlaylistIO`, reload semantics, and rollback tests — real
  cost for a feature whose value is "what I queued five minutes ago."
- The *durable* form already exists: **playlists**. We bridge the gap with a first-class
  **"Save queue as playlist"** action (§11.2), so anything worth keeping becomes a
  recipe with zero new storage.
- A reserved config seam (`queue.persist`, default false) documents the future option
  without committing to it (§17).

### 5.5 Repeat unification

Today there are **two** repeat types: session `RepeatMode` (NONE/ONE/ALL) and playlist
`PlaylistRepeat` (NONE/ONE/ALL). The bar and the playlist coordinator pick between them
by context, and `RepeatMode.ALL` even means "restart single song" for direct sessions.

**Phase 16:** the runtime queue uses `RepeatMode` only. `PlaylistRepeat` remains **only**
as the stored attribute of a playlist, mapped to the queue's `RepeatMode` at seed time.

- `ONE` = replay the current entry on finish (engine `LoopPolicy.fromFlag(true)`).
- `ALL` = **wrap the queue** — this is exactly the seam reserved in
  GUI_ARCHITECTURE §15.1 ("ALL repeats the queued set"). Manual adds extend the repeat
  set, with zero change to the control.

**Why:** one runtime repeat type removes the context-switching in the bar and the
coordinator and gives `ALL` a single, honest meaning everywhere.

### 5.6 `TransportContext` evolution (GUI model)

Replace the playlist-flavored fields with queue-flavored ones:

```java
public record TransportContext(
    PlaybackState state, String currentSongId,
    boolean queueActive,        // any queue session (was: playlistActive)
    RepeatMode repeat,          // was: PlaylistRepeat playlistRepeat
    boolean shuffle,            // was: playlistShuffle
    String sourceName,          // NEW: playlist name or null
    int currentPosition,        // NEW: 1-based position in queue
    int queueSize,              // NEW: total queue length
    boolean currentSongFavorite,
    double positionSeconds, double lengthSeconds) {}
```

Prev/Next are **always active when `queueActive`** (a 1-entry queue still shows them but
wrapping is a no-op visual, dimmed only when empty). Status lore becomes
`"3 of 12 · from Playlist X"`.

**Why:** this is the single change that removes the dual-mode bar. `buildTransport`,
`playPause`, `previousTrack`, `nextTrack`, and the bar's "Playlists only" dimming all
simplify to one branch.

---

## 6. API additions

### 6.1 `QueueAPI` (new, additive — sits beside `PlaylistAPI`)

```java
public interface QueueAPI {
    CompletableFuture<QueueResult> playNow(UUID playerId, String songId);        // replace queue + play
    CompletableFuture<QueueResult> enqueue(UUID playerId, String songId);        // append to tail
    CompletableFuture<QueueResult> playNext(UUID playerId, String songId);       // insert after current
    CompletableFuture<QueueResult> remove(UUID playerId, int position);          // 1-based position in queue
    CompletableFuture<QueueResult> move(UUID playerId, int from, int to);        // 1-based reorder
    CompletableFuture<QueueResult> clear(UUID playerId);                         // empty queue + stop
    CompletableFuture<QueueResult> getQueue(UUID playerId);                      // QueueSnapshot
    void addListener(QueueListener listener);
    void removeListener(QueueListener listener);
}
```

Sealed `QueueResult`: `Queued(snapshot)`, `PlayNext(snapshot)`, `Removed(snapshot, position)`,
`Moved(snapshot)`, `Cleared(snapshot)`, `Started(snapshot)` (first play on idle),
`NoQueue()`, `MissingSong(id)`. Mirroring `PlaylistResult`'s explicit-failure style
(never swallowed empty values).

### 6.2 `QueueListener` (new)

```java
public interface QueueListener {
    default void onQueueStarted(QueueSnapshot s) {}     // a queue began (incl. first enqueue on idle)
    default void onSongChanged(QueueSnapshot s) {}      // the queue advanced / jumped
    default void onQueueChanged(QueueSnapshot s) {}     // structural: enqueue / playNext / remove / move / clear
    default void onQueueStopped(QueueSnapshot s) {}     // ended / cleared / interrupted
    default void onError(QueueSnapshot s, String reasonKey) {}
}
```

`PlaybackListener` and `PlaylistListener` are **unchanged**. The coordinator continues to
fire `PlaylistListener` events (derived from the seeded queue) for backward compatibility;
the GUI additionally subscribes to `QueueListener` for structural refreshes.

### 6.3 `MenuAction` additions

```java
record QueueNext(String songName) {}       // shift+left on a song row
record Enqueue(String songName) {}         // shift+right on a song row
record JumpToQueue(int position) {}        // left on an Up Next row (play now)
record RemoveFromQueue(int position) {}    // right on an Up Next row
record MoveQueueEntry(int from, boolean up) {} // shift+left/right on an Up Next row
record OpenNowPlaying() {}                 // Main Menu card / bar status action
record OpenPlaylistPicker(String songId) {}  // context-row "Add to playlist"
record SaveQueue(String name) {}           // Now Playing primary → anvil → create playlist
```

Existing actions (`PlaySong`, `ToggleFavorite`, `PlayPause`, `PreviousTrack`, `NextTrack`,
…) are kept — their *meaning* is generalized by the seed model, not replaced.

### 6.4 Commands (thin, additive)

Add `/music queue` with subcommands `show`, `add <song>`, `next <song>`, `remove <n>`,
`move <from> <to>`, `clear`, `save <name>`. All delegate to `QueueAPI`/`PlaylistAPI` and
deliver via `platform.runOnEntity`, matching the existing command conventions; song args
get tab completion. `/music play <song>` semantics become `playNow` (replace queue) —
already true in behavior — documented as such.

**Why:** commands and GUI share one API, so `/music queue add X` and shift+right behave
identically and are testable through the same coordinator.

---

## 7. Event flow

### 7.1 Producers → events → consumers

| Producer | Event | GUI reaction |
| --- | --- | --- |
| `enqueue` / `playNext` | `QueueListener.onQueueChanged` (+ `PlaybackListener.onStart` when idle) | bar + Up Next refresh (diff) |
| `playNow` / `playlist start` | `onQueueStarted` | bar + Now Playing refresh |
| engine `onFinish` → coordinator advance | `onSongChanged` (queue) + `PlaylistListener.onSongChanged` | bar status/position + glowing row |
| bar / command prev · next | `onSongChanged` | same |
| `remove` / `move` | `onQueueChanged` | Up Next refresh, cursor math in model |
| `clear` / end-of-queue / quit | `onQueueStopped` (+ `PlaybackListener.onStop`) | bar → idle |
| repeat `ONE` finish | engine `onFinish` → replay current (`onLoop`) | status "repeating" |

### 7.2 The advance path (unchanged shape, generalized)

```
engine onFinish(player)  →  coordinator finds player's PlaybackQueue
        → nextIndex() < 0 ? stop+fire onQueueStopped
        : playAt(version-guarded) → engine.playAsync(song, LoopPolicy by repeat)
        → onStart re-anchors to queue.currentIndex
```

### 7.3 Stale-callback guard (versioning)

Every async chain (`playAt`, `restartCurrent`, preload) captures the `PlaybackQueue`
reference **and** its `version`. On completion it aborts unless the player's current
queue is that same object **and** the version matches. This replaces the current
song-id comparison (`isCurrent`) with an exact identity check, so a `clear` + `enqueue`
during a load can never start a song that no longer belongs to the queue.

**Why:** the current `isCurrent(songId)` guard is vulnerable to the same song id appearing
twice in a queue (a legitimate case under repeat-ALL + manual adds). Version + identity
is unambiguous.

---

## 8. GUI flow & menu navigation

### 8.1 Menu tree

```
Main Menu
├── Songs .................................. library browser (grammar §9)
├── Favorites .............................. favorites browser (same grammar)
├── Playlists .............................. playlist browser
│   ├── <Playlist> ......................... single-playlist view (+ reorder rows, §11.3)
│   │   └── (Edit / Rename / Delete / Clear / Confirm)
│   └── Create ............................. create wizard (unchanged)
├── Now Playing ............................ NEW screen: live song + Up Next queue (§10)
│   └── (Save Queue → anvil → Playlists)
├── Statistics ............................. unchanged
├── Settings ............................... unchanged (left=next / right=previous kept)
└── Playlist Picker ........................ transient chooser ("Add to playlist", §11.1)
```

The queue is **inside** Now Playing (its Up Next content), not a separate destination —
one new screen, shallow navigation, bar always present.

### 8.2 Click grammar (the single source of truth)

| Row type | Left | Right | Shift+Left | Shift+Right |
| --- | --- | --- | --- | --- |
| Song (Songs / Favorites / Playlist) | play now | toggle favorite | **play next** | **add to queue** |
| Playlist (browser) | open | play now | **queue all after current** | **queue all at end** |
| Up Next (Now Playing) | play now (jump) | remove | **move up** | **move down** |
| Settings row | next value | previous value | — | — |
| Player bar | as today (§8.3) | — | — | — |

Rationale: **left = primary** (make it play / open it), **right = context** (favorite /
remove / previous value / quick play), **shift targets the queue**: left = "near"
(play-next), right = "far" (append). This is the only table the player ever learns.

### 8.3 Player bar (unified, still slots 45–52)

| Slot | Action |
| --- | --- |
| 45 Close | unchanged |
| 46 Repeat | cycles the queue `RepeatMode` (ONE/ALL/NONE) |
| 47 Prev | queue previous (always active when queue exists) |
| 48 Play/Pause | queue session first, else start first visible song (unchanged behavior) |
| 49 Next | queue next (always active when queue exists) |
| 50 Favorite | unchanged |
| 51 Shuffle | toggle queue shuffle / random visible song when idle |
| 52 Status | `"song · 3 of 12 · from Playlist X"` + progress; **left-click opens Now Playing** |

**Why:** removing the "Playlists only" dimming and the two-mode resolution is the
biggest simplification of the bar since Phase 15; Prev/Next now work for *any* playback,
which is the most-requested gap in the current design.

---

## 9. Keyboard & input consistency

What vanilla chest GUIs actually allow, and what we standardize:

1. **One modifier grammar everywhere** (§8.2). Shift and right-click mean the same thing
   on every row in every screen; only the target (song / playlist / queue row) changes.
   Implemented once in `GuiManager.dispatch(player, gui, slot, rightClick, shiftClick)`.
2. **Anvil contract is an invariant** (already true, documented): Enter submits, Esc
   cancels, and submit/cancel **re-open the same screen** (search, create-playlist,
   rename, and the new save-queue + playlist-picker name prompts). One helper, no
   exceptions.
3. **Esc always closes** the inventory (server default; our click handler never cancels
   close). Never a back-step — Esc closes, Back (slot 0) navigates.
4. **Number keys / hotbar** are explicitly **out of scope**: `InventoryClickEvent` gives
   no usable "key pressed" signal for a cancelled click, so binding 1–9 to bar actions is
   not reliable across Paper/Folia. We say so rather than half-support it.

**Why this is better than today:** modifiers are currently *ad hoc* and inconsistent
(right-click means favorite on a song but *play* on a playlist; shift does nothing). One
table, one dispatch, one anvil contract make the whole GUI predictable and
self-teaching.

---

## 10. Now Playing screen

New view `now-playing` (parent `main`), same chrome:

```
 0 ← Back   1 · 2 · 3 ·   4 ⬒ Now Playing   5 ·   6 ⇪ Save Queue   7 · 8 ·
 9   ♫ artwork (glowing disc of current song; dimmed when idle)
10   Song title (or "Nothing playing")
11   Artist · m:ss / m:ss
12   ▓▓▓▓░░░░░░ progress bar (live, ticker-refreshed 1 Hz)
13   Queue position "3 of 12" · source "from Playlist X"
14   Volume · Speed · Loop readout (from PlayerSettings)
17–35  Up Next — queue rows (paged card grid, queue-grammar §8.2)
36–44  live status summary + the four-gesture hints
45–52  player bar
```

- **States:** idle (artwork dim, "Nothing playing", empty Up Next), live (full render),
  paused (⏸ on artwork + `⏸` marker), error (queue/load failure with Retry).
- **Up Next rows** show position number, disc icon, name; current glows; manual entries
  get a small `+` marker. Row gestures per §8.2 (left jump / right remove / shift move).
- **Primary Save Queue** (slot 6) is present only when the queue is non-empty and opens
  the anvil name prompt → `PlaylistAPI.create` + `setSongs(queue ids)` → toast to browser.
- **Live refresh:** `GuiManager.tickLiveGui` already refreshes the bar at 1 Hz for every
  open GUI; extend the same tick to re-render this screen's live rows via the existing
  `renderDiff` path (proven in Phase 15.1). Structural queue events trigger
  `onQueueChanged` → bar + Up Next diff.
- **Queue cap note:** paging reuses `Paging`; a queue longer than one page pages
  normally.

**Why this is better than the Phase 15 plan:** Phase 15 specified Now Playing as
*read-only* (§11.7) with queue management relegated to a future view. Making it the
interactive home for the queue means there is exactly one place to see *and* change what
plays next — no second queue screen, no dead read-only panel.

---

## 11. Better playlist workflow

### 11.1 Add to playlist from any song (playlist picker)

A context-row control **"Add to playlist"** on the Songs/Favorites screens opens a small
**Playlist Picker** view (rows = existing playlists + a "New playlist…" row). Left-click
a playlist → that song is appended to it (`addSong`), toast + pop back. "New…" → anvil
name → `create` + `addSong`.

**Why:** today, adding one song to a playlist means: open Playlists → open the playlist →
open Editor → scroll to the song → select → Save → Confirm. The picker makes it
two clicks from any song. (Shift+right remains reserved for the *queue*, keeping the
"send this somewhere" gesture singular and predictable.)

### 11.2 Save queue as playlist

The durable escape hatch for the non-persistent queue (§5.4): Now Playing primary →
anvil name → creates/overwrites a playlist with the queue's ordered ids.

**Why:** gives queues a one-action persistence story and *inverts* the current
workflow (today you must build the playlist first, then play it; now you can play first,
then keep what you liked).

### 11.3 In-place reorder inside the Playlist view

Playlist rows gain the queue grammar **limited to reordering**:
- Shift+left = move this song up, Shift+right = move down (1-based `move` semantics).
- Every reorder persists the stored playlist via the existing atomic `setSongs` (the
  same single-write path the editor uses).

**Why:** reordering today requires the separate editor + selection flow. This makes the
most common edits (move a song) direct and persistent, while the editor remains for bulk
selection. It is also the *same gesture* as reordering the queue — one skill, two lists.

### 11.4 Playlist rows: queue the whole playlist

Shift+left on a browser playlist row = "queue all after current" (play-next the playlist's
order, so it plays right after the current song); shift+right = append the whole
playlist. Feedback toast: `"Queue: 12 songs"`. Missing songs are skipped at play time.

**Why:** lets a player keep hearing what they hear and cue an album *next*, the
canonical queue use-case, without leaving the browser.

---

## 12. Queue integration with playlists

1. **Start = seed, not live-link.** `PlaylistAPI.start` bakes the playlist's order into
   a fresh queue (`sourceName = X`). The stored playlist is no longer mutated by
   playback-side repeat/shuffle toggles (that `restartCurrent` complexity disappears).
2. **Mixing is allowed and coherent.** `enqueue`/`playNext` during a seeded queue append/
   insert entries with `origin = MANUAL`. Repeat-ALL wraps the *entire* queue, manual
   entries included (the GUI_ARCHITECTURE §15.1 seam, now honored exactly).
3. **Replacing is explicit.** Playing a different playlist or `playNow` replaces the
   queue wholesale; the old queue is discarded (no hidden "previous" state to leak).
4. **Display separation.** The Playlist view renders the *stored* playlist (`show` →
   `PlaylistSnapshot`), highlighting the current song by id; the Now Playing screen
   renders the *running* queue (`QueueSnapshot`). Editing the recipe (`Edit`,
   rename, delete, clear, reorder) never disturbs the running queue; the change takes
   effect on the next `start`.
5. **`getActive` compat shim.** `PlaylistAPI.getActive(player)` keeps returning a
   `PlaylistSnapshot` derived from the queue when the queue's `sourceName` matches the
   requested playlist, so existing consumers (GUI playlist highlight, command
   formatters) work unchanged.

**Why:** this is the *only* way to get "playlist + queue" without two overlapping
systems. Every alternative considered — (a) queue as an overlay that resumes the source
when drained, or (b) a separate queue list beside the playlist cursor — leaves two
"up next" answers for the player. The seed model has exactly one.

---

## 13. Edge cases

1. **Enqueue / playNext on idle** → creates the queue and **starts** playing that song
   (`QueueResult.Started`). Predictable: "queue this" with nothing playing = "play it".
2. **Queue next while paused** → inserts after current; state stays paused.
3. **Remove the currently-playing entry** → stops it and plays the following entry
   (or stops entirely if none). Right-click on the playing row is therefore allowed and
   well-defined.
4. **Remove before / after current** → `currentIndex` adjusts (−1 for before; unchanged
   for after); if the removed entry *is* current, see (3).
5. **Move across the current entry** → standard index math: if the moved entry was
   current, its index is `to`; otherwise shift `currentIndex` by ±1 when the move
   crosses it. Table tested exhaustively in §15.
6. **Move / remove during an async load** → version guard aborts the stale chain (§7.3).
7. **End of queue, repeat NONE** → `onFinish` → `nextIndex < 0` → stop + `onQueueStopped`.
   Repeat ONE → replay current. Repeat ALL → wrap.
8. **Missing / parse-failed song** → skip forward **and remove** the entry from the
   runtime queue (queue-only; the stored playlist is untouched). Feedback toast once per
   skip, not per song.
9. **Clear** → empty the queue, stop playback, fire `onQueueStopped`. Destructive → reuse
   the existing `ConfirmView` from Now Playing (matching delete/clear playlist UX).
10. **Quit / close / server stop** → discard the queue (non-persistent), stop engine via
    the existing quit path. Rejoin = silent.
11. **Shuffle toggle** → reshuffle the *upcoming* portion only (current entry anchored),
    the existing `setShuffle` behavior generalized to the queue.
12. **Two identical song ids in the queue** → legal (repeat-ALL + manual add); all cursor
    logic is index-based, and the version guard removes the song-id ambiguity (§7.3).
13. **Empty queue, bar pressed** → Play/Pause with no queue = start first visible song
    (current behavior preserved); Prev/Next dimmed when queue is empty.
14. **Queue bigger than one page** → Now Playing pages via `Paging`; structural events
    re-render in place preserving page, scroll, filters (the Phase 15.1 invariants hold).

---

## 14. Migration strategy (incremental, reviewable, reversible)

Each step is small and keeps the suite green. Steps 1–2 ship *zero behavior change* for
playlists.

1. **Model + API foundation.** Add `QueueEntry`, `QueueSnapshot`, `QueueListener`,
   `QueueAPI`, `QueueResult`, and a pure `PlaybackQueue` class. Pure-model tests only;
   nothing wired.
2. **Coordinator internalization.** Replace `ActivePlaylist` with `PlaybackQueue`
   internally while `PlaylistAPI` behavior is *identical* (playlist start creates a
   seeded queue; direct play still works; all playlist tests stay green). Add the
   version guard. This is the riskiest step — it is the one where PlaylistAPI semantics
   must not regress, so it ships with the full existing playlist test net.
3. **QueueAPI implementation.** `enqueue` / `playNext` / `remove` / `move` / `clear` /
   `playNow` / `getQueue` + `QueueListener` events + cursor-math unit tests.
4. **Commands.** `/music queue` subcommands (thin, tab-complete) + parser tests.
5. **Click grammar.** `dispatch(player, gui, slot, rightClick, shiftClick)`; add
   `QueueNext` / `Enqueue` actions; modifier-resolution as a pure helper + tests.
6. **Bar unification.** Evolve `TransportContext` / `TransportBar` to queue semantics;
   update `buildTransport`, `playPause`, `previousTrack`, `nextTrack`; update bar tests.
7. **Now Playing + Up Next.** New view, queue rows with the grammar, ticker live rows,
   Save Queue primary.
8. **Playlist workflow.** Playlist picker, save-queue-as-playlist, Playlist-view
   reorder, playlist-row queue gestures.
9. **Polish + docs.** messages.yml keys, config `queue.persist` reserved default,
   COMMANDS.md, ROADMAP.md; full suite re-run.

Rollback: every step is a small commit; steps 1–3 are additive behind new interfaces,
and step 2 is the only refactor — reversible by restoring `ActivePlaylist` (the old
class is deleted only at the very end). The bar model (step 6) is GUI-only and isolated.

---

## 15. Testing strategy

**Pure model (no Bukkit):** `PlaybackQueue` — enqueue/playNext ordering, remove/move
index math (incl. moves crossing `currentIndex`, removing current), clear, repeat
ONE/ALL wrap, shuffle anchor, history/back behavior, version bumps, `QueueSnapshot`
immutability.

**Coordinator / API integration** (reusing the `FakePlayer` + fake-API harness proven in
Phase 15.1): enqueue-on-idle starts; playNext ordering while playing; remove-current
advances/stops; move reorders with cursor math; clear stops; missing-song skip+remove;
repeat-ONE replay; version guard aborts a stale async chain; quit discards the queue;
`getActive` compat shim.

**Commands:** `/music queue` parser + result formatting, tab completion.

**GUI:** `TransportBar` new state machine (queue empty / 1-entry / multi / source /
paused); modifier-resolution helper (the §8.2 table as a pure function); Now Playing view
render states (idle/live/paused/error, Up Next paging, Save Queue visibility);
navigation consistency (bar present, slot rules, chrome invariant);
`MenuPageDiff` (structural queue event changes only bar + Up Next rows — extend the
Phase 15.1 `LiveTransportRefreshTest` style suite); live-tick refresh does not reopen the
inventory.

**Performance:** `refreshBar` stays under 100 µs (unchanged budget); queue ops O(n) with
n = queue length; `nextUp` preview bounds the 1 Hz tick cost to O(6).

**Acceptance:** full suite green at every migration step; final suite includes the new
queue/now-playing/grammar tests; `./gradlew clean build` green; no `engine.*` import in
`com.tofemusic.gui`; `MusicAPI`/`PlaylistAPI`/`PlaylistListener` untouched.

---

## 16. Risks

| Risk | Mitigation |
| --- | --- |
| Coordinator refactor regresses playlist semantics (step 2) | Zero-behavior-change step behind the full existing playlist test net; `PlaylistSnapshot` + `getActive` compat shim retained; rollback = restore `ActivePlaylist` |
| Bar model change ripples through every view + test | Step 6 is GUI-only and isolated; Phase 15.1 proved the diff/refresh approach and its tests are the safety net |
| Three listener surfaces in the GUI (Playback/Playlist/Queue) | Additive; `PlaylistListener` fires are derived from the queue for compat; a later phase may fold them — no GUI logic depends on which surface fired |
| Public API stability | `QueueAPI`/`QueueListener`/`QueueResult` are new and additive; nothing existing changes; `PlaylistCoordinator` class name kept |
| Player loses "up next" on disconnect (non-persistent queue) | Documented, intended; Save Queue + reserved `queue.persist` config |
| Live-server verification blocked (as before) | Headless suite covers the pipeline; server smoke deferred until a server is available |
| Large queue → move/remove cost | O(n) with realistic queues (< 100s); `nextUp` keeps ticks O(preview); no new allocation proportional to queue in the tick path |

---

## 17. Out of scope (reserved seams)

| Future | Seam it rides | Status |
| --- | --- | --- |
| Queue persistence | `config queue.persist` (default false) | reserved |
| Seeking | engine `LoopPolicy`/position APIs | future engine phase |
| Cross-fade | the coordinator's `fadeDelayMillis` gap | unchanged non-goal |
| True hotkeys | vanilla chest GUI limitation | documented out of scope |
| Categories / Artist / Album producers | they become queue producers; `QueueEntry.origin` | needs `SongMetadata` tags = backend |
| Queue sharing / multi-player listen | `QueueAPI` is already per-player | future integrations |

---

*See also: docs/GUI_ARCHITECTURE.md §15.1 (the reserved queue seam),
docs/ARCHITECTURE.md (threading invariants, §4), docs/adr/0014-playlist-coordinator.md,
docs/adr/0015-non-blocking-session-reads.md, docs/PHASE15_GUI_REDESIGN.md (the chrome and
grammar this phase builds on).*
