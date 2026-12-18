# TofeMusic GUI Architecture

> **Phase 7:** the GUI now runs on a session/holder framework and drives
> playback only through module services. See [PHASE7_GUI.md](PHASE7_GUI.md)
> for the framework, the action and lifecycle contract and the thread rules;
> this document keeps the screen design. `GuiController` described below was
> replaced by `PlayerGuiController` (and `AdminGuiController` for admins).

## Current design (v0.9.0)

The player GUI is a small set of screens built on the same 54-slot frame.

### Screens

| View id | Screen | What it does |
| --- | --- | --- |
| `main` | Main menu | Four destination cards: Songs, Favorites, Statistics, Settings. |
| `songs` | Songs / Favorites | One page of song rows. Left click plays, right click favorites. The Favorites card opens the same screen in favorites mode. |
| `now-playing` | Now Playing | Hero card, live progress and a read-only queue of the active playlist. Reachable from the bar on every screen. |
| `stats` | Statistics | Listening time, songs played, most played song/artist, recent plays and live progress/remaining time. |
| `settings` | Settings hub | Four category cards with live value summaries. |
| `settings-category` | Settings page | One row per setting; left click advances, right click reverses. |

Playlist management and search are **not** part of the GUI. They live in the
command layer (`/music playlist`, song ids) and the playlist backend still
serves disco regions.

### The 54-slot frame

| Region | Slots | Purpose |
| --- | --- | --- |
| Header | 0-8 | Back (0), secondary verbs (1-3), title (4), page indicator (5), primary verb (6), page arrows (7-8) |
| Content | 9-44 | 9x4 card grid |
| Bar | 47-50 | Repeat (47), Previous (48), Now Playing (49), Next (50) |

- Empty slots stay empty (`AIR`): there is no glass-pane filler anywhere.
- The bar carries the same four controls on every screen. The centre button
  displays the current song, artist and progress and opens the player screen.
- Previous/Next only carry an action while a playlist session is active.
- Repeat is a single on/off toggle for the current song; the GUI exposes no
  NONE/ONE/ALL cycle.

### Text and icons

- `messages/Messages` is the single text path. Templates are normalized once to
  MiniMessage (legacy `&` codes are compiled), rendered through MiniMessage,
  and serialized back to section-sign strings for Bukkit's string APIs.
  Unknown tags are stripped and placeholder values are escaped, so a song name
  can never inject styling.
- `messages.yml` uses MiniMessage gradients. No blue and no black: the palette
  is warm gold/amber with gray body text, green success, red errors and pink
  favorites.
- `gui/render/IconFactory` maps symbolic `IconRegistry` keys to meaningful
  vanilla materials.

### Integration contract (unchanged)

The GUI never owns playback and never violates the threading model. All
Bukkit-facing work runs on the entity thread through
`PlatformScheduler.runOnEntity`; the only repeating task is the global
`GuiTicker`.

---

Everything below this line is the original v0.6.0 design record, kept for
history. It does not describe the current code.

**Status:** Historical design + live integration contract · **Version:** 0.1.0
of this document · **Applies to:** TofeMusic v0.6.0-alpha · **Platforms:**
Paper and Folia

> **Layout note (v0.6.1-alpha):** the GUI now uses a **4-row (36-slot)**
> inventory with a **9x2 content grid (12 cards)**. Every 6-row / 54-slot /
> 21-card reference below is historical and does not describe the current code.

> **Reading guide.** This document was written before the GUI was implemented
> and predates the v0.6.0 UX redesign. The **integration contract** (the two
> rules at the top — the GUI never owns playback, and the GUI never violates
> the threading model) is still authoritative and unchanged. The **slot
> layout** it describes (the old 36-slot nav-band / context-strip arrangement,
> page size, etc.) is **superseded** by the Phase 15 redesign — see
> [PHASE15_GUI_REDESIGN.md](PHASE15_GUI_REDESIGN.md) for the current unified
> 6-row / 54-slot layout with the permanent transport bar.

This document is the complete architecture for TofeMusic's in-game GUI. It was
originally written as **design only**: nothing in it requires changing
`PlaybackEngine`, `PlaybackDispatcher`, `SessionState`, `SongLibrary`, or the
scheduler — and that constraint still holds. The GUI is a *presentation
layer* — another consumer of the same public APIs the command layer already
consumes.

The two rules this document refuses to break:

1. **The GUI never owns playback.** It issues requests through
   `MusicAPI`/`PlaylistAPI` and *observes* through `PlaybackListener`/
   `PlaylistListener`. It can never see an engine or store object.
2. **The GUI never violates the threading model.** All Bukkit-facing work
   happens on the entity/region thread via `PlatformScheduler.runOnEntity`.
   Listener callbacks (which fire on the playback owner thread) are always
   re-dispatched to the entity thread before touching an inventory.

---

## 1. GUI Layer

### 1.1 Technology decision

The GUI is an **in-game inventory GUI** (chest interface), not a web dashboard.

- In-game inventory GUIs are fully Folia-safe: opening, updating, and clicking
  inventories are entity-thread operations, which is exactly what
  `PlatformScheduler.runOnEntity` provides.
- A web dashboard adds a network surface (ports, auth, sessions), a second
  rendering technology, and an out-of-band interaction model — none of which a
  music browser needs. It is a *Phase 5 integration* candidate, not the Phase 3
  GUI.
- A scoreboard/bossbar-only UI cannot express rich navigation (many targets,
  pagination, multi-select editors). We use inventories for *navigation* and
  the actionbar/bossbar only for *transient notifications*.

**Rejected:** third-party GUI framework/library. Inventory libraries are
frequently Folia-unsafe, add dependency weight, and hide the entity-thread
contract inside callbacks. The project already hand-rolls its YAML for the same
reasons. We build a small, dependency-free menu framework whose **logic is pure
Java** and whose **Bukkit adapter is a thin seam**, mirroring exactly how
`command` splits pure formatters from the `MusicCommand` glue.

### 1.2 Package layout

```
com.tofemusic.gui               — GUI feature root
├── GuiManager                  — GUI composition root (owns wiring, ticker,
│                                  per-player state map, Bukkit listener)
├── GuiController               — per-player orchestration: actions → API calls
│                                  → navigation → re-render
├── PlayerGui                   — per-player runtime state (nav stack, page,
│                                  query, editor selection, render token)
├── menu                        — PURE framework model (no Bukkit imports)
│   ├── MenuPage                — a fully-described screen: content slots, nav
│   │                              band, state, breadcrumb, actions
│   ├── MenuAction              — sealed taxonomy of every user action
│   ├── MenuSlot / MenuItem     — slot, item descriptor (icon, name, lore)
│   ├── PageState               — CONTENT / LOADING / EMPTY / ERROR / CONFIRM
│   └── ViewStack               — bounded navigation history
├── view                        — screen definitions (pure renderers)
│   ├── MainMenuView            ├── SongsView
│   ├── PlaylistBrowserView     ├── PlaylistView
│   ├── PlaylistEditorView      ├── CreatePlaylistView
│   ├── StatsView               ├── SettingsView
│   └── ConfirmView             — generic confirmation screen
├── render                      — thin Bukkit adapter
│   ├── InventoryRenderer       — MenuPage → Bukkit InventoryView
│   ├── IconFactory             — material/accent/lore mapping
│   └── ItemActionMap           — slot index → MenuAction (click dispatch)
├── input                       — Bukkit glue
│   ├── GuiEventListener        — inventory click / drag / close handler
│   └── AnvilPrompt             — text input via the anvil rename slot
├── ux                          — presentation overlays
│   ├── NowPlayingOverlay       — transient "Now Playing / Next Song" toast
│   └── GuiTicker               — the single shared GUI repeating task
├── stats                       — see §11 (separate feature package, outside `gui`)
└── favorites                   — see §5/§11 (separate feature package, outside `gui`)
```

Statistics is deliberately **not** inside `gui`. It is a data concern:

```
com.tofemusic.stats
├── StatsAPI                    — read surface consumed by the GUI (and future
│                                  commands/integrations)
├── PlayerStatsTracker          — records from PlaybackListener events
├── PlayerStats                 — immutable per-player statistics snapshot
└── StatsStore / StatsYaml      — per-player persistence (stats directory)
```

Favorites are likewise their own feature — **not** a playlist. Favorites is a
per-player, user-chosen set of song ids with its own identity, service, and
persistence. It shares only the *persistence technique* with the playlist
store, never the playlist domain:

```
com.tofemusic.favorites
├── FavoritesAPI                — read/write surface consumed by the GUI (and
│                                  future commands/integrations)
├── FavoritesService            — per-player favorite sets; toggle, has, list
├── PlayerFavorites             — immutable per-player favorite-set snapshot
└── FavoritesStore / FavoritesYaml — per-player persistence (favorites
                                  directory, reusing the atomic-write pattern)
```

### 1.3 Responsibilities and ownership

| Layer | Owns | Communicates through | Never touches |
| --- | --- | --- | --- |
| `gui.menu` | The page/action/navigation model — pure, headless, unit-testable | nothing (leaf, like `model`) | Bukkit, engine |
| `gui.view` | How a screen looks given snapshot data + `Messages` | `menu`, `messages`, `api` model types (`PlaybackSession`, `PlaylistSnapshot`, `Playlist`, `PlaylistInfo`) | Bukkit, engine, stores |
| `gui.render` + `gui.input` | Bukkit inventory rendering, click dispatch, anvil input | `menu` (pages/actions), `platform.runOnEntity` | engine, stores |
| `gui.GuiController` | Turning a `MenuAction` into `MusicAPI`/`PlaylistAPI`/`StatsAPI` calls and navigation decisions | `api`, `stats`, `platform` | engine |
| `gui.ux` | Transient notifications, the single GUI ticker | `api` listeners + `platform.runOnEntity` | engine |
| `stats` | Recording and persisting per-player statistics | `PlaybackListener` (owner thread), its own IO thread | engine |
| `favorites` | Owning the per-player favorite set (toggle/has/list) and its persistence | `FavoritesAPI` (its own store) | engine, playlists |

### 1.4 Where it fits in the project

`GuiManager` is constructed in `TofeMusicPlugin` (the only composition root),
alongside `MusicCommand`, the `PlaylistCoordinator`, and the `StatsAPI`/
`FavoritesAPI` services the GUI consumes. It is registered as a
`PlaybackListener` and `PlaylistListener`, exactly as the coordinator is today.
The entry point is a new `/music gui` subcommand with a `tofemusic.gui`
permission. Nothing in the engine, playlist, parser, or platform packages
changes.

**Dependency rule (the arrow that must never reverse):** `gui` depends only on
`api`, `stats`, `favorites`, `messages`, `platform`, and the *snapshot* types
in `model`.
No `engine.*` import may ever appear in `com.tofemusic.gui`. This is enforced
in code review exactly like the integration rule in DEVELOPMENT_GUIDE §9.4.

---

## 2. Menu Hierarchy

The menu graph is a **tree rooted at Main Menu**. Every view except Main has
exactly one parent, so navigation is acyclic by construction (see §3).

```
Main Menu
├── Now Playing card ................. inline controls, not a separate menu
├── Songs .............................. library browser (§5)
│   └── (Search) ...................... anvil prompt → filtered Songs page
├── Favorites .......................... the player's favorite set — its own
│                                   feature, not a playlist (§5, §11)
├── Playlists ........................... playlist browser (§6)
│   ├── <Playlist> ..................... single-playlist view
│   │   ├── Edit ....................... Playlist Editor (§7)
│   │   └── (Rename / Delete / Clear)  Confirm dialogs
│   └── Create ......................... Create Playlist wizard (§6.3)
│       └── (Editor) ................... Playlist Editor (empty selection)
│           └── (Confirm overwrite/create)
├── Statistics .......................... statistics menu (§8)
├── Settings ........................... future-proof settings (§2.4)
├── (Queue — future, §15.1) ............ planned ordering layer; **not** in v0.5.0
└── (generic Confirm dialog) .......... overlays any destructive action
```

Every menu is one of five **page states** (§3.2): `CONTENT`, `LOADING`,
`EMPTY`, `ERROR`, `CONFIRM`. States are properties of a `MenuPage`, so the
renderer, navigation, and back/close semantics handle them uniformly.

### 2.1 Now Playing popup

The "Now Playing" popup is **not a menu**. It is a transient, non-interactive
overlay (actionbar + optional bossbar) shown when a song starts or a playlist
advances. Full design in §10. The *interactive* home for playback control is
the Now Playing card on Main Menu and the Playlist view.

### 2.2 Back and Close

- **Back** (every sub-menu, bottom-left): pop the view stack and re-render the
  parent with fresh data. From a `CONFIRM` dialog, Back acts as **cancel**.
- **Close** (Main Menu, bottom-center): close the inventory and clear the
  player's GUI state. Pressing **Esc** is the player-visible equivalent and
  clears the stack too.

### 2.3 Loading / Empty / Error states

- **Loading:** any async provision (song list, playlist list, per-page song
  load) renders a `LOADING` page — a neutral placeholder with a "Loading…" hint
  — that swaps to `CONTENT`/`EMPTY`/`ERROR` when the future completes. The
  loading state is subtle (one item, no spin loops); data arrives in tens of
  milliseconds.
- **Empty:** no data (no songs, no playlists, no search results, empty
  playlist). An illustrative item explains the remedy (e.g., "Drop .nbs files
  into `plugins/TofeMusic/songs/`", "Left-click songs in the library to add
  them"). Empty is a *friendly illustration*, never a blank grid.
- **Error:** a failed `PlaylistResult`/load shows the mapped message plus a
  **Retry** action in the nav row. Errors never throw to the player; they are
  rendered as red items with the localized reason (sealed result types already
  name the exact failure).

### 2.4 Settings (future-proof)

Settings ships as a **read-only** summary of server defaults (overlay style,
now-playing notifications, page size) plus an "available in a future release"
placeholder for player preferences. The framework's page/action model makes
adding per-player toggles a pure additive exercise later; we deliberately do
not invent a preferences persistence format in Phase 0.

---

## 3. Navigation

### 3.1 Model

- Every player has one `PlayerGui` holding a **bounded `ViewStack`**
  (max depth 12). `push(view)` records the parent; `back()` pops and
  re-provisions the parent; `home()` collapses to Main; `close()` empties the
  stack and closes the inventory.
- **No circular navigation:** the graph is a tree, and a view's parent is
  fixed by construction (each view declares its parent id). There is no
  pointer-chasing and no way to build a cycle.
- **State carried in `PlayerGui`, not in the views:** page index, search
  query, editor selection set, pending confirmation action, and a render
  token. Views are stateless render functions; all mutable per-player state
  lives in `PlayerGui`.

### 3.2 Page states and transitions

`MenuPage` carries a `PageState`. Transitions are the only way to move between
states:

| From | To | Trigger |
| --- | --- | --- |
| any | `LOADING` | a view is pushed whose data provider is async |
| `LOADING` | `CONTENT` / `EMPTY` / `ERROR` | provision future completes |
| `CONTENT` | `CONFIRM` | a destructive action is requested |
| `CONFIRM` | parent view | confirm (execute) or cancel/back |
| any | parent | back (re-provision parent) |
| any | (closed) | close |

### 3.3 Transitions

All transitions are **in-place re-renders**: each player keeps one persistent
`InventoryView` whose contents are swapped. The inventory *title* is a fixed
brand string; the current menu is communicated through a **header item**
(breadcrumb: menu name, accent color, context such as search query or
selection count) rather than by reopening the inventory.

**Why not reopen with a new title?** Reopening resets the player's scroll
state, produces flicker, and churns the entity thread on Folia. A stable
view with a header breadcrumb gives instant, flicker-free transitions and one
place where Folia safety must be maintained. This is the standard pattern in
large production GUI plugins and it is what we ship.

### 3.4 Stale-render guard

Navigation is async end-to-end (API calls return futures). To prevent a slow
provision from rendering into a menu the player has already left, every
provision is tagged with the player's current render token; the page is
rendered only if the token still matches. This is the GUI's analogue of the
playlist coordinator's cursor-identity check (ADR-0014) and prevents the
class of "stale screen overwrites the new screen" bugs.

---

## 4. Layout

All inventories are **4 rows** (36 slots). Rows 0–2 (slots 0–26) are content;
**row 3 (slots 27–35) is the navigation band** and is never used for content.

**Navigation band rules (universal):**

| Slot | Rule |
| --- | --- |
| 27 | **Back** — every menu except Main Menu |
| 31 (center) | **primary action** — on Main Menu this is **Close**; elsewhere it is the menu's main verb (Search, Play, Confirm, Create) |
| 28 | previous page (paged views) |
| 29 | page indicator "Page n/m" (paged views) |
| 35 | next page (paged views) |
| remaining | menu-specific secondary actions; otherwise neutral filler — never random decoration |

**Content region:** slots 0–23 are the 24-slot content grid (8 × 3). Slots
24–26 form a right-hand **context strip** (search, status, selection counter,
quick toggles). Keeping the strip separate from the nav band means pagination
and navigation behave identically across every menu — the two rules that make
the UX predictable.

**Consistency rules:** the same verb always lives in the same slot (Back=27,
primary=31, next=35). Page-size is fixed at 24. Accent colors are per-menu
(fixed glass color per screen) so players learn a screen at a glance.

---

## 5. Songs Menu

**Purpose:** browse the song library and play songs.

**Row / column layout:** content grid (0–23) lists song rows. Each row shows:

- **Song icon** — deterministic stable material derived from the normalized
  song id (a fixed set of music-disc materials), so each song has a constant,
  recognizable icon across sessions.
- **Song name** — display name; the currently-playing song glows (enchant
  glint) and is prefixed with a play marker.
- **Duration** (m:ss) and **note count** — shown in the lore; author and loop
  state as secondary lore lines.
- **Favorite marker** — a ♥ suffix when the song is in the player's favorite
  set (`FavoritesAPI`); distinct from any playlist badge.

**Features and their mapping:**

| Feature | Where | Behavior |
| --- | --- | --- |
| Play | left-click a song row | `MusicAPI.play`; result feedback via messages |
| Repeat | slot 24 (context strip) | session repeat mode cycling `NONE → ONE → ALL` — the same control and cycle as the Playlist view (§6.2) |
| Shuffle (random) | slot 25 | play a random song from the current filtered set |
| Search | slot 31 (primary, center) | opens the anvil prompt (§9) |
| Pagination | slots 28/29/35 | automatic when count > 24 (§12) |
| Favorites | slot 26 | jump to the Favorites view (§11) |

**Repeat stays here — consistent with direct song playback.** Repeat is useful
even when the player is not using playlists, and direct song playback must
remain fully controllable from the GUI. The Songs menu therefore carries the
same Repeat control the Playlist view does — one control, one three-state
cycle, one presentation — instead of removing it as "redundant with Loop":

- `NONE` — the song plays as the song itself defines (its intrinsic loop
  metadata is honored, exactly as direct playback honors it today); the
  session otherwise ends at the song's end.
- `ONE` — the current song loops (the session keeps repeating the current
  song).
- `ALL` — repeat the playback context. For a direct single-song session this
  equals `ONE` today; it is the defined seam where a future Queue (§15.1)
  plugs in — once a queue exists, `ALL` repeats the queued set, with no GUI
  redesign.

Repeat is a *session-level* playback property, so ownership stays in the
playback layer, never the GUI: this phase requests an additive, session-scoped
repeat seam (§16). The control deliberately replaces the earlier "Loop"
toggle — a separate Loop control beside Repeat would be two overlapping ways to
say "loop this song." Loop metadata is still respected (`NONE`), still
forceable (`ONE`), and the per-song loop badge stays on the song rows above.

**Right-click** on a song row toggles favorite/unfavorite through `FavoritesAPI`
(quick UX, §11).

---

## 6. Playlist Menu

### 6.1 Playlist Browser

**Purpose:** list and manage playlists.

- Content: one row per playlist — name, entry count, repeat/shuffle badges,
  and a "now playing" marker. Server-wide limit of **5 playlists** (§6.4).
- **Left-click** a playlist → open its Playlist view. **Right-click** → play
  it immediately.
- Nav band: Back(27), **Create** (primary, 31), hint(28/29/35 fillers).
- Pagination support exists in the framework but with ≤5 playlists no page is
  ever needed.

### 6.2 Playlist view (of one playlist)

- Content: the playlist's songs in order (position, icon, name, duration/notes,
  glowing current track). Context strip: **Repeat**(24), **Shuffle**(25),
  **status** "n/m playing"(26).
- Repeat here and Repeat in the Songs menu (§5) are the **same control** with
  the same three-state cycle — one uniform repeat UX across direct playback and
  playlists.
- Nav band: Back(27), ◀(28), page(29), **Play/Stop**(31, primary — the toggle
  for the player's active session), **Edit**(32), **Rename**(33),
  **Delete**(34, → confirm), ▶(35).
- Rename and Delete each open the generic Confirm dialog; Delete requires
  confirmation, never fires on a single click.

### 6.3 Create Playlist wizard

A thin, three-step wizard that reuses the editor — no chat, no duplicated UI:

1. **Name** — anvil prompt (`AnvilPrompt`). Name is validated by the
   coordinator's existing rules (`PlaylistNames`); failure renders the error
   message and returns to the prompt.
2. **Editor** — the Playlist Editor with an empty selection (§7).
3. **Confirm** — "Create 'X' with N songs?" → `PlaylistAPI.create` then the
   editor's commit call (§7).

### 6.4 The 5-playlist limit

The limit is enforced by the **coordinator, not the GUI** — it is a property
of the playlist system, so the command layer and the GUI both honor it. This
phase requests one additive result type, `PlaylistResult.LimitReached`, so the
GUI (and `/music playlist create`) can render the reason instead of a generic
failure. See §7.4 for the full list of additive API changes.

---

## 7. Playlist Editor

**Purpose:** build or modify a playlist entirely inside the GUI. No chat input.

- **Content:** every song in the library, paged (24/page). Songs already in the
  playlist are rendered **selected** (highlighted slot + checkmark + glow).
- **Left-click** a row → **select** (add to the list being built). **Right-click**
  a selected row → **remove** it from the list. Selection is tracked in
  `PlayerGui` (an ordered id set — order of selection is the playlist order)
  and the page re-renders immediately so the highlight updates in place.
- **Context strip:** "N selected"(24), current playlist name/count(25),
  "clear selection"(26).
- **Nav band:** Back(27, = cancel), ◀/page/▶(28/29/35), **Confirm**(31,
  primary), Select-all(32), Clear-all(33).

**Two-phase commit.** The Confirm button first opens a **Confirm dialog** —
"Create 'X' with N songs?" or "Overwrite 'X' with N songs?" — and only on
confirm does the editor call the API (§7.4). This prevents accidental commits
while keeping destructive actions one extra click away, not hidden.

**Empty illustration:** an editor with nothing selected shows a
"left-click songs below to add them" illustrative item, never a blank page.

---

## 8. Statistics Menu

Statistics is **one menu, one statistic per item** (spec: do not overload a
single item). Data comes from the `com.tofemusic.stats` package.

### 8.1 `com.tofemusic.stats` (data layer)

- `PlayerStatsTracker` subscribes to `PlaybackListener` (owner thread). On
  `onStart` it tallies *songs played* and *most-played song*; on `onStop`/
  `onFinish` it accumulates *listening time* from the session snapshot
  (`getStartedAtMillis`/position). It records *recently played* and
  *first-seen* timestamps per song. **It never calls into the engine** — it
  only reads snapshot values delivered to the callback.
- Persistence: per-player files under `plugins/TofeMusic/stats/`, written on a
  dedicated daemon thread (`TofeMusic-StatsIO`) mirroring the playlist store's
  atomic temp-file pattern. The tracker is a *consumer*, not a component of
  the GUI, so `/music` commands and future integrations can read the same
  numbers.
- `StatsAPI` exposes immutable `PlayerStats` snapshots; the GUI renders them.

### 8.2 Menu content (each statistic is its own item row)

| Statistic | Source | Notes |
| --- | --- | --- |
| Listening time | `PlayerStats` | accumulated total; future: this-session, today |
| Songs played | `PlayerStats` | lifetime count |
| Most played song | `PlayerStats` | the player's most-played track, with play count |
| Most played artist | `PlayerStats` | recorded now (from `SongMetadata.author`), surfaced once data exists |
| Current playback state | live `getSession`/`PlaylistSnapshot` | read-only status item |
| Playlist count | `PlaylistAPI.list()` | mirrors the browser |
| Now-playing progress bar | live snapshot | rendered bar (position/length) |
| Countdown timer | live snapshot | remaining time; ticks down via the shared ticker |

Items 7 and 8 are **live**: while the Statistics menu is open, the single GUI
ticker (§10.3) refreshes those two items (only those two) so the bar and
countdown animate at 1 Hz without any per-player task. Every other item is
static text rendered on open.

**Deliberate decision:** the Statistics menu is read-only. Playback controls
live in the Now Playing card and the Playlist view, keeping one concern per
screen.

---

## 9. Search

Search exists **in the Songs menu only** (per spec). It is built to scale to
thousands of songs without a redesign.

**Workflow:**

1. **Search** (nav center, slot 31) opens `AnvilPrompt`: the player types into
   the anvil rename slot and clicks the confirm item. No chat, no `/` command,
   no extra permission surface.
2. **Submit** runs a pure, headless filter over the song index
   (`MusicAPI.listSongs()` — names only, never full `Song` objects): normalize
   both sides, then score by *exact id → prefix → word-start → substring*,
   tie-broken alphabetically. Filtering 5,000 names is sub-millisecond; the
   filter is a pure function, unit-tested.
3. Results render as a **Songs page** with the query in the header breadcrumb
   and page indicator; pagination and the context strip are unchanged, so the
   search view *is* the Songs view with a filter — no second rendering path.
4. **Clear** — the header includes a "clear search" action (or an empty query
   submits to clear). Returning via Back returns to the unfiltered library.

**Why submit-based, not live-typed:** the anvil GUI does not stream keystrokes
without a polling ticker. Live search would require a per-player polling task
(an anti-pattern here) for marginal gain on a page the player then has to
navigate anyway. Submit-based search gives instant results, zero scheduler
cost, and a trivially testable pure filter. This is the correct trade for a
music library, not a text editor.

**Scale:** search is the primary scaling tool (§12); pagination handles
presentation; per-page lazy metadata (§12) keeps memory constant.

---

## 10. Now Playing UX

### 10.1 The moment

When a song starts or a playlist advances, the player sees a **small,
animated, transient notification** — never a blocking screen, never a chat
message:

- Song start (`PlaybackListener.onStart`): `♫ Now Playing — Bad Apple`
- Playlist advance (`PlaylistListener.onSongChanged`): `▶ Next Song — Night of Nights`
- Session stop/pause: a short, muted fade (`■ Stopped` / `⏸ Paused`)

### 10.2 Styling

- **Gradient/rainbow accent:** the title text is tinted with a slow
  hue-cycling gradient. We reuse the existing `&`-code +
  `ChatColor.translateAlternateColorCodes` pipeline; the gradient is computed
  by interpolating hue across the message's glyphs — no external libraries.
- **Tasteful, not flashy:** one line, on the actionbar (primary channel) with
  an optional bossbar (disabled by default), muted background text with the
  colored accent, no sound spam, no fireworks, no title-screen hijack. The
  actionbar is non-interactive by design, so the toast can never steal focus
  from gameplay or from the open inventory.

### 10.3 The single GUI ticker

Animation is driven by **one** global repeating task (`GuiTicker`, e.g., 1 Hz,
registered once by `GuiManager` on the entity thread via `PlatformScheduler`).
It pushes the overlay to any player whose toast is still within its timeout
(5 s, last second fades out), and refreshes live statistics items for players
whose Statistics menu is open. There is **no per-player task** — this mirrors
the engine's "prefer zero scheduling to minimal scheduling" invariant
(ARCHITECTURE.md §1.10, ADR-0012) and keeps Folia cost constant.

### 10.4 ActionBar mini-player (future enhancement)

An optional, config-gated persistent actionbar strip — `♫ Bad Apple 12:34/25:00
▕▏▏▏▏▏▏▏▏` — driven by the same `GuiTicker`. Display-only (the actionbar has no
clicks); interactive control remains in the Now Playing card and Playlist
view. It is explicitly a **later** enhancement because it increases screen
noise; Phase 0 ships the transient toast and leaves the mini-player behind a
config flag for a future release.

---

## 11. UX Polish

Professional additions, prioritized by value:

| Addition | Design | Basis |
| --- | --- | --- |
| **Favorites** | A per-player favorite set owned by a dedicated `FavoritesAPI` service (`com.tofemusic.favorites`) — a distinct feature with its own identity, not a playlist. Right-click in Songs toggles; the Favorites view (♥ accent, "♥ Favorites" breadcrumb) lists them. Internally reuses the playlist store's per-player YAML + atomic-write pattern, but there is **no coupling to `PlaylistAPI`**, no playlist semantics, and no interaction with the 5-playlist limit. | `favorites` service |
| **Recently Played** | Per-player list (capped ~20) recorded by the stats tracker on `onStart`; surfaced as a quick page. A high-value planned UX improvement — see §15.2. | `stats` |
| **Recently Added** | Songs whose *first-seen* timestamp is < 7 days old are flagged "NEW" in the library; no mtime dependency, just the stats tracker's first-seen record. | `stats` |
| **Quick Play** | Left-click to play everywhere (Songs row, playlist row, favorites). One action, one result message. | `MusicAPI` |
| **Hover tooltips** | Lore on every item: durations, notes, author, and click hints ("Left-click to play · Right-click to favorite"). | `Messages` |
| **Context hints** | Header breadcrumb + context strip always show the current screen, query, and selection count; a Hints item on Main explains the universal slot rules (Back=bottom-left, primary=center). | `Messages` |
| **Empty-state illustrations** | Every empty screen explains the remedy with an illustrative item, never a blank grid. | `Messages` |
| **Loading indicator** | Subtle one-item placeholder during async provision. | framework |
| **Confirmation dialogs** | One generic Confirm screen for every destructive action (delete, clear, overwrite, remove-selected). | framework |
| **Permission-aware menus** | Menu items and whole destinations are filtered by the player's `tofemusic.*` permissions (e.g., no Playlists without `tofemusic.playlist`). | existing permissions |

**Why Favorites is a feature, not a playlist.** A "reserved playlist" would
couple a user-facing feature to the playlist domain: Favorites would inherit
playlist semantics it does not have (repeat/shuffle modes, the 5-playlist
limit, rename/delete/clear actions, editor participation) and would blur the
"Playlists" identity. Modeling Favorites as its own service with its own API
gives it a distinct lifecycle (only add/remove/query), a distinct store (no
interaction with playlist limits or naming rules), and a distinct UX identity
(♥ accent, own view and breadcrumb), while sharing only the *persistence
technique* (per-player YAML + atomic writes). Long-term this keeps the playlist
domain clean as it grows, keeps Favorites addressable by commands and future
integrations through their own `FavoritesAPI`, and prevents favoriting from
being accidentally renamed, cleared, counted toward the limit, or surfaced as a
playlist. It is the same separation argument that places statistics in
`com.tofemusic.stats` (§8).

**Rejected additions (Phase 0):** per-song volume sliders, sound visualizers,
emoji/skin-heavy theming, and any form of input from chat. Each adds surface
without serving the browser/editor/control core; the ones worth keeping are
listed as future work in §15.

---

## 12. Scalability

The GUI scales by **constant per-render cost + bounded lazy metadata + search
as the discovery tool**, not by rendering more.

| Library size | Behavior | Cost |
| --- | --- | --- |
| 50 songs | 3 pages, everything cached | trivial |
| 500 songs | 21 pages; search jumps straight to results | constant per page |
| 5,000 songs | 209 pages; search + favorites + recent are the primary paths | constant per page, filter sub-ms |
| many playlists | framework paginates automatically; hard limit 5 makes it moot | n/a |
| online sources | songs still arrive as `Song` ids (§15); the browser treats "namespace:song" as another id | unchanged |

**Lazy metadata.** Duration and note count require a parsed `Song`. The Songs
menu renders **name + icon always**; duration/notes appear from the cache when
present (`MusicAPI.getCachedSong`) or are loaded **on demand for the current
page only** (`MusicAPI.loadSong`, async, cached by the LRU). The browser never
parses the whole library: opening page 1 of a 5,000-song library parses ~24
songs. Memory stays bounded by `cache.max-songs`, and this is exactly why
`SongLibrary`'s cache + single-flight loader are the right foundation.

**Scheduling cost is constant** regardless of library size: one GUI ticker,
one inventory per player.

---

## 13. Paper/Folia

The design is Folia-safe by construction, not by testing alone:

- **Every Bukkit call rides the entity thread.** Opening, updating, and
  closing inventories, sending actionbars/bossbars, and handling clicks all go
  through `PlatformScheduler.runOnEntity`. `gui.render` and `gui.input` are
  the *only* Bukkit-touching packages, and they only call the abstraction.
- **No per-player scheduling.** The single `GuiTicker` is registered on the
  entity thread once; it does not hold players (Folia global-scheduler safe)
  and never touches entities directly — it schedules per-player updates via
  `runOnEntity`.
- **No owner-thread blocking.** All API calls are async futures. The GUI never
  calls blocking `submit`, never awaits on the owner thread, and listener
  callbacks re-dispatch to the entity thread before touching UI state.
- **No scheduler abuse.** The engine's one-task invariant is untouched; the
  GUI adds exactly one optional task of its own, batched and global.
- **Pure presentation.** The GUI holds no playback state and no engine object;
  it renders snapshots and issues requests. A Paper/Folia misstep is confined
  to two small adapter classes, absorbed by `PlatformScheduler` exactly like
  `BukkitNotePlayer` absorbs sound emission.

---

## 14. SOLID Review

| Principle | How the design honors it |
| --- | --- |
| **S — Single responsibility** | `view` renders, `render` draws, `input` collects clicks, `GuiController` orchestrates, `ux` notifies, `stats` records. Each class has one job; the controller does not format, the renderer does not fetch. |
| **O — Open/closed** | New screens = new `MenuView` (no framework change). New statistics = new row in the stats package (no GUI change). New song sources = new `SongParser` (no GUI change). The page/action model is the extension point; the framework never needs modification to add a menu. |
| **L — Liskov** | Views are interchangeable render functions behind the `MenuView` contract; `GuiController` depends on that contract, so any view can be substituted without changing orchestration. |
| **I — Interface segregation** | The GUI consumes narrow seams: `MusicAPI`, `PlaylistAPI`, `StatsAPI`, two listeners, `Messages`. It never sees the engine. The `MenuAction` taxonomy is itself a segregated set of small action types rather than one god-method. |
| **D — Dependency inversion** | High-level policy (menu graph, navigation, page states) depends on abstractions (`MenuView`, `MusicAPI`, `PlaylistAPI`, `StatsAPI`, `Messages`). Bukkit, the inventory renderer, and the engine are low-level details reached only through those abstractions. The composition root (`TofeMusicPlugin`) wires concrete adapters at the edges. |

**Honest cost.** The framework's purity (pure `menu`/`view` + thin Bukkit
adapter) costs an extra layer of indirection versus a throwaway
"just-open-an-inventory" script. That cost is the price of headless unit tests,
Folia safety, and future menus without redesign — the same trade the command
layer already made with its pure formatters.

---

## 15. Future Compatibility

Each future feature maps to an existing seam; none requires a GUI redesign:

| Future | Seam it rides | What happens |
| --- | --- | --- |
| **Music visualization** | the snapshot model + `ux` overlays | A visualizer is another overlay/view subscribing to the same `PlaybackSession` snapshots; a future `VisualizerAPI` would feed it. Engine untouched. |
| **Album covers** | `Song` gains an additive `artwork` reference | `IconFactory` renders a textured head/item when artwork exists, falling back to the material map. Pure additive. |
| **Web music providers** | `SongParser`/source + id namespace | A web source produces `Song`; the browser sees `provider:song` as another id. `listSongs()` surface extended additively. |
| **Permissions** | existing `tofemusic.*` | Menu items are already permission-filtered; new features register new permissions, no GUI change. |
| **Premium songs** | additive `SongMetadata` flag | A lock icon renders and the row's action becomes "unlock/purchase" through a future shop API. Core and playlists unchanged. |
| **Categories** | additive `SongMetadata` tags | The Songs menu gains a category filter (filter-by-tag page), reusing the paged-filter search path. |
| **Music packs** | source/namespace facet | The browser gains a "Source" facet; packs are a set of namespaces. The page model already separates *content* from *layout*, so a facet is another filter. |
| **Player preferences** | Settings menu (stubbed) | Interactive toggles fill the reserved menu; a small preferences file mirrors the stats persistence pattern. |
| **Queue** | future `QueueAPI` + additive `QueueSnapshot` | A future "Add to queue" action and a Queue view. **Not in v0.5.0.** See §15.1. |
| **Recently Played** | stats tracker's per-song `onStart` record (§8.1) | A "Recently Played" quick page — high-value, automatic, separate from Favorites and Playlists. See §15.2. |

The invariant across all of these: **new capabilities are new data, new
sources, or new sequencing above the session** — all of which flow through the
existing `Song`/snapshot model and the page/action framework. The GUI is a
rendering surface that grows by adding views, never by modifying the framework
or the engine.

### 15.1 Queue (planned — not in v0.5.0)

A Queue is an **explicit future extension point**, reserved now so the GUI
never needs a redesign to support it. It is **not implemented** in v0.5.0 and
is **not** part of this phase's API additions (§16).

Where it fits:

```
Songs / Favorites / Playlists ──add──▶ Queue (ordering layer) ──feed──▶ Playback (one song at a time)
```

The queue is a *sequencing* concern living **above** the session — the same
place the playlist coordinator sits today — so the engine continues to see one
`Song` at a time (the roadmap's sequencing rule). A future `QueueAPI` would add
songs from any source (Songs, Favorites, a Playlist) and hand them to playback
one at a time.

The GUI reserves the seams now, with zero commitment:

- **Navigation** — the menu graph already has room for a "Queue" destination
  (marked future in §2); it renders as a now-playing / upcoming-songs list.
- **Actions** — the `MenuAction` taxonomy gains "Add to queue" (a parallel of
  "Add to playlist"); the Playlist view's next/previous already preview the
  queue's prev/next controls.
- **Snapshot model** — a queue surfaces through the same immutable snapshot
  pattern as `PlaybackSession`/`PlaylistSnapshot` (an additive `QueueSnapshot`),
  which the Now Playing UX (§10) and a future Queue view would render.
- **Repeat `ALL`** — in the Songs menu (§5), `ALL` is defined as "repeat the
  current set": today that is `ONE` for a single song; when the queue lands,
  `ALL` repeats the queued set with no change to the control.

Adding a queue later is a new view plus a new API — the same shape as every
other extension in this section. No framework, engine, or §2 tree change is
required.

### 15.2 Recently Played (planned UX improvement)

Recently Played is a **high-value usability feature** — the player's most
common reflex is "play the thing I just heard" — and it fits the GUI naturally
as a stats-driven quick page, **not** a core engine feature. The
`PlayerStatsTracker` (§8.1) already records a per-song timestamp on `onStart`;
Recently Played is surfaced as a "Recently Played" quick page rendered by the
Songs view with a filter.

It is deliberately separated from Favorites and Playlists: **Favorites** are
chosen by the player and persist until removed; **Recently Played** is observed
history that changes as the player listens. **Playlists** are curated
collections; Recently Played is automatic. Because the data is recorded and
stored in the stats package, the feature is an additive view, not a new
subsystem.

---

## 16. API Additions Requested by This Phase

The GUI must communicate only through public APIs. To do so cleanly it needs
five **additive** contracts (implemented in the implementation phase, not this
design phase). All are additive — nothing existing breaks:

| Addition | Why the GUI needs it | Note |
| --- | --- | --- |
| `PlaylistAPI.setSongs(name, orderedIds)` | the editor commits a whole playlist in **one atomic** coordinator call instead of N chatty add/remove calls | implemented in `PlaylistCoordinator` as a single atomic persist; also benefits commands |
| `PlaylistResult.LimitReached` | the 5-playlist limit is a coordinator rule; the GUI must render the typed reason | enforced in `create`; commands get it for free |
| session-scoped repeat for direct playback | the Songs menu's Repeat control (§5) must govern a non-playlist session (`NONE`/`ONE`/`ALL`) | a thin additive setter on the playback/coordinator surface, mirroring playlist `setRepeat`; the seam a future Queue advances through |
| `com.tofemusic.favorites` + `FavoritesAPI` | Favorites are a per-player set owned by a service, not a playlist; the GUI toggles and lists them | new consumer package, not part of the engine; reuses the per-player YAML pattern |
| `com.tofemusic.stats` + `StatsAPI` | statistics are a *data* concern the GUI merely displays | new consumer package, not part of the engine |

**Deliberate rejection:** no changes to `PlaybackEngine`, `SessionState`, or
`PlaybackDispatcher` internals are needed for Phase 0. The existing
`listSongs`, `loadSong`, `getCachedSong`, play/pause/resume/stop, and listeners
cover the browser, editor, search, and now-playing surface. The only new
*control* surface is the additive session repeat seam above; everything else is
additive data surfaces (`FavoritesAPI`, `StatsAPI`) or additive coordinator
behavior (`setSongs`, `LimitReached`).

---

## 17. Configuration, Messages, Permissions

- **Config** (`gui.*`, additive to `TofeMusicConfig`): enabled, overlay style
  (actionbar/bossbar/off), now-playing timeout (default 5 s), page size (fixed
  24, bounded by config), mini-player flag (future), accent color. Enforced and
  defaulted like the existing `cache.*`/`scheduler.*` sections.
- **Messages** (`gui.*` keys): every label, lore line, hint, and state message
  lives in `messages.yml` with code-side fallbacks, exactly like the command
  layer. No hardcoded UI strings anywhere; localization and server-owner
  theming never touch code.
- **Permissions**: `tofemusic.gui` (default true, implied by `tofemusic.admin`)
  gates the `/music gui` entry command. Destination cards are filtered by the
  existing action permissions (`tofemusic.play`, `tofemusic.playlist`, …).

---

## 18. Testing Strategy

The GUI is testable in the project's established pure-Bukkit-glue style:

1. **Pure framework tests** — pagination boundaries (24/page, page clamping),
   `ViewStack` depth/bounds, page-state transitions, back/close semantics.
2. **Pure view tests** — given `ViewData` (snapshots, results, messages),
   assert the produced `MenuPage`: slot count, selected-state rendering,
   empty/error/loading states, nav-band placement (Back=27, primary=31,
   next=35), search scoring.
3. **Controller tests** — `MenuAction` → expected API call + navigation, with
   fake `MusicAPI`/`PlaylistAPI`/`StatsAPI` (the same fake-object seam used for
   command tests).
4. **Renderer/input** — kept to the thin adapter; validated against a fake
   `InventoryView` or minimal mock, mirroring how `BukkitNotePlayer` is
   isolated.
5. **Acceptance criteria for Phase 0→implementation** — the GUI's `gui` package
   contains zero `engine.*` imports; all Bukkit work flows through
   `PlatformScheduler.runOnEntity`; the full suite stays green with no engine,
   playlist, or platform changes.

---

## 19. Decisions to Ratify (future ADR)

When this design is accepted, the following decisions should be captured as
ADR-0015 (with the statistics and favorites splits noted for follow-up ADRs):

1. In-game inventory GUI over web dashboard and scoreboard UI.
2. Dependency-free in-house menu framework (pure model + thin Bukkit adapter)
   over third-party inventory libraries.
3. One persistent `InventoryView` per player with header breadcrumbs over
   reopen-with-title navigation.
4. Single global `GuiTicker` (one task) over per-player notification tasks.
5. Anvil-based text input over chat input.
6. Editor commits via a single atomic `PlaylistAPI.setSongs` call.
7. The 5-playlist limit enforced in the coordinator with a typed result.
8. Favorites as a distinct `com.tofemusic.favorites` service (reusing the
   per-player YAML pattern) over a reserved playlist.
9. Statistics as a separate `com.tofemusic.stats` consumer package.
10. Search is submit-based and filter-pure, not live-typed.
11. Repeat stays in the Songs menu as a session-level repeat mode
    (`NONE`/`ONE`/`ALL`), uniform with the Playlist view's Repeat, over removing
    it as redundant with a Loop toggle.
12. The GUI reserves a future Queue seam (navigation, actions, snapshot model,
    Repeat `ALL`) without implementing Queue in v0.5.0.
13. Recently Played is a stats-driven planned UX feature, separate from
    Favorites and Playlists.

---

*See also: ARCHITECTURE.md (threading, invariants), ROADMAP.md Phase 3 (GUI),
ADR-0009 (public API boundary), ADR-0013 (command surface as a GUI precedent),
DEVELOPMENT_GUIDE.md §9.4 (integration rules).*
