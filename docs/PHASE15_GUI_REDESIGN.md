# Phase 15 — TofeMusic 0.6.0 · GUI/UX Redesign (v3 — UX Revision)

**Scope:** GUI only. The playback engine, schedulers, threading, storage,
parsers, APIs, playback timing, and music logic are frozen. Zero `engine.*`
imports, zero public-API changes. Everything is presentation-only, in
`com.tofemusic.gui` plus the UI strings in `messages.yml` and defaults in
`config.yml`. Compatible with Paper and Folia; the existing test suite stays
green (layout tests are updated to the new grid as part of the migration).

**Status:** Design + implementation. This document is the working blueprint the
incremental migration steps (§15) implement.

---

## 1. Vision & priorities

The current GUI reads as an admin-menu: a per-screen accent-colored glass grid,
a nav band whose buttons change meaning per screen, and playback controls in a
context strip that disappears when you navigate away.

Phase 15 makes every screen read as **a modern music player that happens to run
in Minecraft** (Spotify / Apple Music energy, not "a Bukkit plugin"). The
priorities, highest to lowest:

1. **Speed** — the least number of clicks to get to a song and hear it.
2. **Clarity** — song state (playing / paused / favorite) is readable at a
   glance, without reading lore.
3. **Consistency** — one shared chrome (header + player bar); only content and
   the context row change between screens.
4. **Minimal clicks** — no intermediate screens for single-song actions.
5. **Clean visual hierarchy** — music first, then list, then context, then
   navigation, then management.

A player should never need to think about navigation. Everything obvious.

---

## 2. The interaction model — the Songs view IS the surface

There is **no separate Song Details screen**. Opening another menu for a single
song slows the experience and breaks the browsing flow. The Songs view is the
primary interaction surface, and **every song row is a control**:

| Gesture | Action | Status |
| --- | --- | --- |
| **Left Click** | Play the song immediately | implemented |
| **Right Click** | Toggle Favorite | implemented |
| **Shift + Left Click** | Queue Next | future placeholder only (dimmed tooltip: "Queue in a future update") |
| **Shift + Right Click** | Add to Playlist | future placeholder only (dimmed tooltip: "Add to Playlist in a future update") |

No extra confirmation screen. No unnecessary navigation. A single click on the
row starts music; a right click flips the heart. The row itself renders both
states as **icons and glow** (§4), so the player never needs to open anything to
know what a song is.

The modifier gestures are **reserved seams**: they are recognized and
communicated now (placeholder feedback), and wired to real behavior when the
backend supports them (a `QueueAPI`, playlist membership from the row).

---

## 3. Design philosophy

1. **Music first.** "What am I hearing?" is always answerable: the player bar
   status, the Now Playing screen, and the playing-row glow.
2. **One screen per job.** Re-render in place (`MenuPageDiff` already gives
   flicker-free partial refresh). Modes and filters never open new inventories.
3. **Chrome never moves.** Header rules, context-row rules, and player-bar rules
   are global constants. A player who has seen one screen can use every screen.
4. **State is visual, lore is minimal.** Song state is conveyed by icon changes,
   glow, item variation, and color — never by a wall of lore. Lore only carries
   the one or two lines that help a decision.
5. **Minimal, not decorative.** Every slot earns its place. No random heads, no
   accent-glass wallpaper, no filler that pretends to be design.
6. **Obvious without documentation.** Click hints live on items ("Left-click to
   play · right-click to favorite"). Universal rules are printed once on Main
   and reflected everywhere by *position*.

---

## 4. Visual state language (never lore)

A song's state is readable **while scrolling**, from the icon and color alone.
Lore is supplementary only and is never required to understand the UI.

| State | Visual cue | Where |
| --- | --- | --- |
| **▶ Currently playing** | accented glowing ▶ marker prepended to the name + disc icon glows | the playing row |
| **⏸ Paused** | ⏸ marker replaces ▶ on the playing row while paused | the playing row + bar Play/Pause glyph |
| **❤ Favorite** | ♥ accent-tinted heart prepended to the name | the row |
| **🔒 Locked (future)** | 🔒 marker + dimmed material | reserved |
| **📥 Downloaded (future)** | 📥 marker | reserved |

Rows are ordered by these markers before the title, so the eye sees `▶`, `❤`,
then the name. Active modes, filters, and the primary action all use the single
configurable accent (§7); nothing else in the row is colored.

### 4.1 Lore minimalism (the 3-line rule)

Lore is **at most 3 lines** and only what helps a decision:

```
♪ Hollow Depths
2:34 • 3421 Notes • 9 Layers
▶ Left Click - Play    ❤ Right Click - Favorite
```

No album paragraphs, no mood walls, no repeated state dumps. Duration, notes,
and layers are the *only* metadata on a row. Playback state, favorite state, and
gesture hints are icons and short markers, not lore.

---

## 5. The 54-slot grid (standard across the plugin)

Default inventory: **54 slots = 6 rows × 9 columns**. Every music screen uses the
same 54-slot canvas; the player bar + header + content + context need all 6 rows.

| Row | Slots | Role |
| --- | --- | --- |
| **1** | 0–8 | **Header** — back/brand, breadcrumb, current page, primary action, page arrows |
| **2–4** | 9–35 | **Content area** — exactly 21 song cards (7 columns × 3 rows) |
| **5** | 36–44 | **Dynamic context row** — this screen's contextual controls (never reserved, always per-view, §10) |
| **6** | 45–53 | **Permanent player bar** — reserved, never moves, never relocates |

```
┌─────────────── ROW 1 · Header ────────────────────────────────────────────────┐
│ 0 ←         1 ·      2 ·      3 ·      4 ⬒       5 Page     6 ⚙ Primary     │
│ 7 ◀  8 ▶                                                                       │
├─────────────── ROWS 2–4 · Content (21 cards · 7×3) ───────────────────────────│
│ 9 ▫   10 ▫   11 ▫   12 ▫   13 ▫   14 ▫   15 ▫   16 ▫   17 ▫                    │
│ 18 ▫   19 ▫   20 ▫   21 ▫   22 ▫   23 ▫   24 ▫   25 ▫   26 ▫                   │
│ 27 ▫   28 ▫   29 ▫   30 ▫   31 ▫   32 ▫   33 ▫   34 ▫   35 ▫                   │
├─────────────── ROW 5 · Context (dynamic per screen) ──────────────────────────│
│ 36 ·    37 ·    38 ·    39 ·    40 ·    41 ·    42 ·    43 ·    44 ·          │
├─────────────── ROW 6 · Player bar (RESERVED) ─────────────────────────────────│
│ 45 ❌   46 🔁   47 ⏮   48 ▶   49 ⏭   50 ❤   51 🔀   52 ♪    53 ▒             │
└────────────────────────────────────────────────────────────────────────────────┘
```

### 5.1 Song card placement (the 7×3 grid)

Each content row is 9 wide; **song cards occupy the middle 7 columns**
(columns 1–7), leaving column 0 and column 8 as breathing room.

| Content row | Card slots (7) | Gutter slots (2) |
| --- | --- | --- |
| Row 2 | 10–16 | 9, 17 |
| Row 3 | 19–25 | 18, 26 |
| Row 4 | 28–34 | 27, 35 |

**Page size = 21.** Pagination chunks at 21; the 7×3 window is fixed.

### 5.2 Visual hierarchy

| Priority | Element | Why |
| --- | --- | --- |
| **1** | Now playing (bar status + glowing row) | "What am I hearing?" — always visible, always live |
| **2** | Song list (content grid) | the discovery surface |
| **3** | Context row | the screen's *secondary* controls (filters, metadata) |
| **4** | Navigation (back, page, breadcrumb) | how you move, top row |
| **5** | Management (edit/rename/delete/settings) | least frequent, far from the music |

### 5.3 Color language

- **One accent.** `gui.accent-color` is the *only* highlight color. Every
  hardcoded per-view `ACCENT` is replaced with `request.accentArgb()`. Screen
  identity moves to the **breadcrumb**, not to color.
- **Accent is reserved for:** the hero Play glyph, the active mode/filter chip,
  the currently-playing row marker, the focused/selected row, the favorite heart.
  Never for background.
- **Frame** (border + unused slots): one neutral dark pane (default
  `BLACK_STAINED_GLASS_PANE`, `gui.frame-material`). No accent-glass wallpaper.
- **Semantic states stay muted and color-coded as *item colors* only:** error =
  red item, confirm = amber item, success = green check. Never page wallpaper.

---

## 6. Icon Registry (single icon abstraction)

Player heads are useful but **must not become the entire icon system**. Every
icon comes from one abstraction: **`IconRegistry`**.

- Views reference only **symbolic keys**: `IconRegistry.PLAY`,
  `IconRegistry.PAUSE`, `IconRegistry.FAVORITE`, `IconRegistry.SEARCH`,
  `IconRegistry.SETTINGS`, `IconRegistry.REPEAT`, `IconRegistry.SHUFFLE`,
  `IconRegistry.PREV`, `IconRegistry.NEXT`, `IconRegistry.QUEUE_NEXT`,
  `IconRegistry.ADD_PLAYLIST`, `IconRegistry.LOCKED`, `IconRegistry.DOWNLOADED`,
  `IconRegistry.CLOSE`, `IconRegistry.BACK`, `IconRegistry.NOW_PLAYING`, … plus
  the stable song disc icons (`disc-0..11`).
- The **render layer** (`IconFactory` + `HeadTextureStore`) resolves a key to an
  implementation: player-head textures when `gui.custom-icons: true` (default),
  vanilla materials otherwise, custom model data in a future release. The GUI
  never knows which implementation is used — a future redesign swaps the render
  layer only.
- The only heads in the game are the registry's defined glyph set. No random
  heads.

```
IconRegistry.PLAY ──► IconFactory.create(Icon) ──► ItemStack
                         │
                         ├─ HeadTextureStore (player heads)   gui.custom-icons: true
                         ├─ material map (vanilla)            fallback
                         └─ custom model data                 future
```

---

## 7. Header — row 1 (slots 0–8)

Same chrome on every screen; only the cluster contents change.

| Slot | Element | Rule |
| --- | --- | --- |
| 0 | **Back / Brand** | pops the view stack. On Main Menu, replaced by the brand item (♪ TofeMusic) |
| 1–3 | **Left cluster** | secondary / screen actions (edit, rename, delete, status) |
| 4 | **Breadcrumb** | always present: current screen + context ("Songs › Favorites", "Playlist › Night of Nights") |
| 5 | **Current page** | `Page 3/12` (lore on the page item, or hidden when single-page) |
| 6 | **Primary action** | the screen's verb: Search, Create, Save, Confirm, Play, Retry |
| 7–8 | **Page ◀ ▶** | pagination; render as frame when the screen has one page |

---

## 8. Player Bar — row 6 (slots 45–53) — RESERVED, never moves

Identical on **every** screen, including Confirm dialogs and the playlist
editor. No view may place content here; no view may reorder it.

| Slot | Control | Icon | Behavior | When inert |
| --- | --- | --- | --- | --- |
| 45 | **Close** | ❌ | close the inventory (Esc too) | never |
| 46 | **Repeat** | 🔁 | cycle repeat (contextual, §12) | never |
| 47 | **Previous** | ⏮ | previous track of the active playlist | no active playlist session |
| 48 | **Play / Pause** | ▶/⏸ | toggle the active context (§12) | never (glyph reflects state) |
| 49 | **Next** | ⏭ | next track of the active playlist | no active playlist session |
| 50 | **Favorite** | ❤ | toggle favorite of the current song | nothing playing |
| 51 | **Shuffle** | 🔀 | contextual shuffle (§12) | never |
| 52 | **Status** | ♪ | display-only: `▶ Song · 1:23 / 4:00` | display-only |
| 53 | — | ▒ | reserved (future: queue, volume) | display-only |

Tooltips teach the bar on hover: "Repeat: Off → One → All", "Previous track ·
playlists only", "Left-click to play · right-click to favorite", etc.

---

## 9. Dynamic context row — row 5 (slots 36–44)

The context row is **never reserved content**; every screen defines its own
contextual controls. Only the bar (row 6) and header (row 1) are global. The
context row is the screen's *secondary* control strip.

| Screen | Context-row content |
| --- | --- |
| Songs | **Filter · Sort · Search · View Mode** chips (active chip accented) |
| Playlist | Rename · Shuffle · Repeat · track count |
| Playlist Editor | Selection info + select-all / clear-all |
| Create | Naming hint / status |
| Now Playing | Status line + live progress summary |
| Statistics | Live session summary |
| Settings | Volume · Speed · Reset shortcuts + selected-row description |
| Confirm | The warning lore ("This cannot be undone.") |
| Main | The universal-rules hint ("Back · top-left. Playback · bottom row. Esc · close.") |

**Empty states** also live here: when a list is empty, the context row carries
the remedy hint while the content area shows the illustration item.

---

## 10. Navigation map

Favorites, Recently Played, and Search are **modes of the Songs screen**,
switched in place via context-row chips — three fewer menus in the player's
mental model.

```
Main Menu
├── Songs ......................... the single library screen, the primary surface
│   ├── All        (default)
│   ├── Favorites  (♥ chip — in place)
│   ├── Recent     (recently played — in place, stats-driven)
│   └── Search     (🔍 chip → anvil prompt → filtered page, in place)
├── Now Playing ................... live session, read-only
├── Playlists ..................... playlist browser
│   ├── <Playlist> ................ track list + manage (Edit/Rename/Delete)
│   │   └── Playlist Editor ....... multi-select, two-phase commit
│   └── Create .................... wizard → editor
├── Statistics .................... read-only + live progress
└── Settings ...................... per-player preferences
```

**Reserved seams (documented, NOT built — they need new backend data):** Queue
(no `QueueAPI` exists), Categories, Artist view, Album view. The modifier
gestures on song rows (§2) and the bar's Prev/Next/Shuffle (§12) are the seams.

**Navigation rules:**

- **Back** = slot 0, pops the stack and re-provisions the parent in place.
- **Close** = slot 45 (the bar) *and* Esc; both clear the player's GUI state.
- **Mode/Filter changes** re-render the Songs screen in place — never a new
  inventory, never a flicker (diffed by `MenuPageDiff`).
- **Song click = play** (§2). Right click = favorite. Shift gestures are
  placeholders.
- **Confirm = slot 0 acts as Cancel** on the Confirm screen.

---

## 11. Screen-by-screen layouts

Legend: `frame` = neutral pane, `·` = header context slot, `◀/▶` = page arrows.

### 11.1 Main Menu

```
 0 ♪ TofeMusic  1 ·   2 ·   3 ·   4 ⬒ Main Menu   5 ·   6 ·   7 ·   8 ·
 9 ▫ brand hero card (TofeMusic · "a music player in Minecraft")
10 ♪ Songs      11 ❤ Favorites   12 🕘 Recently   13 ✦ Now Playing
19 ▤ Playlists  20 ⚙ Settings    21 ◈ Statistics
28–35 frame / empty
36–44 universal-rules hint (context row)
45 ❌  46 🔁  47 ⏮  48 ▶  49 ⏭  50 ❤  51 🔀  52 ♪ status  53 ▒
```

### 11.2 Songs — the primary surface, four modes (chips in the context row)

One screen, four modes. The **context row** (36–44) holds the chips
(Filter · Sort · Search · View Mode); the active chip is accented.

```
 0 ← Back  1 ·   2 ·   3 ·   4 ⬒ Songs   5 Page 3/12   6 🔍 Search   7 ◀   8 ▶
 9–35  21 song cards (7×3) — disc icon · ▶/❤ markers · title · artist · duration
36 Filter   37 Sort   38 🔍 Search   39 View   40 ·   41 ·   42 ·   43 ·   44 ·
45–53 player bar
```

**Row rendering** (state-first, lore-minimal, §4): the title line carries the
visual state markers (`▶`, `⏸`, `❤`), the disc icon glows for the playing row,
and lore is at most three lines (`duration • notes • layers` and the gesture
hint). Search opens the anvil prompt; results render in place with breadcrumb
`Songs › Search: q`.

**Row gestures (§2):** left = play, right = favorite, shift+left = queue-next
placeholder, shift+right = add-to-playlist placeholder. Clicking the **active**
chip clears back to All (toggle semantics).

### 11.3 Playlists browser

```
 0 ← Back  1 ·   2 ·   3 ·   4 ⬒ Playlists   5 ·   6 + Create   7 ·   8 ·
 9–35  playlist cards (▤ · name · "N songs" · repeat/shuffle · ▶ active marker)
36–44 info: "N of 5 playlists · cap 5" + hint
45–53 player bar
```

Left-click a card → open. Right-click → play. **Create** lives in the header
primary slot (6).

### 11.4 Playlist view (single playlist)

```
 0 ← Back  1 ✎ Edit   2 Rename   3 🗑 Delete   4 ⬒ Playlist · name   5 ·   6 ▶/■ Play/Stop   7 ◀   8 ▶
 9–35  tracks in order (position · disc · name · duration · ▶ glowing current)
36 Rename  37 Shuffle  38 Repeat  39 ·   40 N tracks   41 ·   42 ·   43 ·   44 ·
45–53 player bar
```

Header primary **Play/Stop** starts/stops *this playlist*. The bar's Play/Pause
governs the *active session* — the two never fight (§12). Bar Repeat/Shuffle in
this screen operate on **this** playlist (contextual).

### 11.5 Playlist editor

```
 0 ← Cancel  1 ·   2 ·   3 ·   4 ⬒ Edit · name   5 ·   6 ✓ Confirm   7 ◀   8 ▶
 9–35  library cards; selected rows glow with ✓ (selection order = playlist order)
36 select-all  37 clear-all  38–44 "N selected · order = playlist order"
45–53 player bar
```

Confirm (slot 6) still opens the generic Confirm dialog (two-phase commit).

### 11.6 Create playlist wizard

Kept as-is but re-skinned: intro card + `Enter name` primary (slot 6); name via
anvil; then straight into the empty editor.

### 11.7 Now Playing (NEW screen)

Read-only live session view, rendered from the existing `PlaybackSession`
snapshot + `PlayerSettings` (GUI-only).

```
 0 ← Back  1 ·   2 ·   3 ·   4 ⬒ Now Playing   5 ·   6 ·   7 ·   8 ·
 9  ♫ artwork (glowing disc for the current song)
10  Song title
11  Artist · m:ss / m:ss
12  ▓▓▓▓░░░░░░ progress bar (live, ticker-refreshed)
13  Volume · Speed · Loop (from PlayerSettings)
14  status line (playing / paused / stopped)
18–35 frame
36–44 live status summary (repeats bar status)
45–53 player bar
```

Controls intentionally live **in the bar** ("controls always under your
cursor"). Live rows refresh at 1 Hz via the global `GuiTicker`.

### 11.8 Statistics

Unchanged content, re-skinned chrome. Live progress + countdown still tick via
`GuiTicker`. Playback control is the bar.

### 11.9 Settings

Unchanged content (13 rows fit in 21 slots), re-skinned chrome. Left-click next /
right-click previous per row — kept. The `page-size` row is **removed** (§14.2).
Context row shows volume/speed/reset shortcuts + the selected row's description.

### 11.10 Confirm

```
 0 ← Cancel  1 ·   2 ·   3 ·   4 ⬒ Confirm   5 ·   6 ✓ Confirm   7 ·   8 ·
 9   ⚠ title (red/amber item)
10  lore ("This cannot be undone.")
18–35 frame
36–44 warning lore (context row)
45–53 player bar
```

The bar is present even here — a player can pause playback while deciding.

---

## 12. Player Bar — contextual transport (state machine)

The bar is **fixed in position, contextual in behavior**. It always drives
"whatever is currently playing," resolved in this order:

1. **Active playlist session** (`PlaylistAPI.getActive` → `Active` + isActive):
   - Play/Pause → `playlistAPI.pause/resume`
   - Prev/Next → `playlistAPI.previous/next` (live)
   - Repeat → cycle the playlist's `PlaylistRepeat` (`NONE→ONE→ALL`)
   - Shuffle → toggle the playlist's shuffle
   - Status → the playing track + playlist index
2. **Active direct session** (`MusicAPI.getSessionAsync` → isActive):
   - Play/Pause → `musicAPI.pause/resume`
   - Prev/Next → inert, dimmed, tooltip "Playlists only"
   - Repeat → `musicAPI.cycleRepeat` (session mode)
   - Shuffle → play a random song from the visible library (today's Songs
     behavior) — or inert outside the Songs screen
   - Status → the playing track + elapsed
3. **Nothing active:** Play/Pause shows ▶ (inert + tooltip "Nothing is
   playing"), Prev/Next dimmed, Favorite dimmed; Repeat/Shuffle remain active so
   the next play respects them.

**Refreshing the bar.** Three triggers, all existing infrastructure:

- Any `MenuAction` that touches playback re-renders in place (as today).
- `GuiManager` is already a `PlaybackListener` + `PlaylistListener`; on
  `onStart/onPause/onResume/onStop` and playlist events it refreshes the bar
  (slots 45–52) of every open GUI on each player's entity thread.
- The global `GuiTicker` (extend `tickLiveStats` → `tickLiveGui`) refreshes the
  **status** (52) and the **play/pause glyph** (48) at 1 Hz for all open GUIs —
  this is the "play icon updates" requirement, with zero per-player tasks.

---

## 13. Animations (honest scope)

Vanilla chest GUIs cannot tween. "Smooth" here means *flicker-free* (already
true via `MenuPageDiff`) plus *subtle live motion* driven by the single global
ticker.

| Animation | Implementation | Cost |
| --- | --- | --- |
| Play ↔ Pause glyph swap | slot 48 re-rendered on state change + ticker | 1 Hz |
| Playing-row pulse | the ▶ marker alternates `▶` / `♫` on the playing row, ticker-driven | 1 Hz |
| Progress refresh | bar status (52) + Now Playing + Stats bars | 1 Hz |
| Page / mode switch | instant diffed in-place re-render (no flicker) | on action |
| Selected-row highlight | accent item + glow on focused/selected rows | static |

Nothing flashy. One global task total (the existing `GuiTicker`) — the engine's
"one task" invariant is untouched.

---

## 14. Java classes — required changes

### 14.1 Refactor — `gui.menu` (pure model)

- **`Slots`** — redefine for 54/6-row:
  - `SIZE=54`, `ROWS=6`
  - header: `BACK=0`, `BREADCRUMB=4`, `CURRENT_PAGE=5`, `PRIMARY=6`,
    `PAGE_PREV=7`, `PAGE_NEXT=8`; left cluster `HEADER_CONTEXT 1–3`
  - content: `CONTENT_FIRST=9`, `CONTENT_LAST=35`, `CONTENT_COLUMNS=7`,
    card slots are the middle 7 columns of each 9-wide row (§5.1)
  - context: `CONTEXT_FIRST=36`, `CONTEXT_LAST=44`
  - bar: `BAR_FIRST=45`, `BAR_CLOSE=45`, `BAR_REPEAT=46`, `BAR_PREV=47`,
    `BAR_PLAY=48`, `BAR_NEXT=49`, `BAR_FAVORITE=50`, `BAR_SHUFFLE=51`,
    `BAR_STATUS=52`
  - `PAGE_SIZE=21`
- **`IconRegistry`** — new pure constant class holding the symbolic icon keys
  (§6). Views reference only these keys.
- **`MenuPage.Builder`** —
  - `content()` now fills the 7×3 middle window of rows 2–4 (§5.1).
  - new `bar(BarLayout)` fills slots 45–52; **every** `build()` requires the bar
    (assert in `buildSlots()`: slots 45–51 always carry the transport actions) so
    a view *cannot* accidentally drop the player bar.
  - new `breadcrumb(item)` (slot 4), `pageArrows(prev, next)` (7/8),
    `currentPage(pageItem)` (5), `primary(item, action)` (6), and
    `headerContext(slotOffset, item, action)` (1–3).
  - new `contextRow(items...)` — fills slots 36–44 with the screen's dynamic
    context (§9).
  - remove/retire old slot addresses (`context(24–26)`, `primary(31)`,
    `hints(32)`, `back(27)`, `header(30)`, `nav(27–35)`).
- **`MenuAction`** — add records: `PlayPause()`, `PreviousTrack()`,
  `NextTrack()`, `FavoriteCurrent()`, `LibraryMode(String mode)`,
  `QueueNext(String songName)`, `AddToPlaylist(String songName)`,
  `OpenNowPlaying()`; keep `PlaySong`/`ToggleFavorite` (the row gestures).
- **`PageState`** — unchanged (`CONTENT/LOADING/EMPTY/ERROR/CONFIRM`).

### 14.2 Refactor — `gui.view`

- **`ViewRequest`** — keep `accentArgb`; views must start using it (drop the
  per-view `ACCENT` constants). Add a `PlayerSettings`-backed readout provider
  for speed/volume (presentation-only, already available via the request chain
  that `SettingsView`/`NowPlayingOverlay` use).
- **`SongsView`** — add `LibraryMode` (ALL/FAVORITES/RECENT) + context-row
  chips; `SongsData` gains `recentIds` (from `PlayerStats.recentlyPlayed()`) and
  a mode field. `planPage` page-size clamped to 21. **New card rendering** per
  §4/§11.2: state markers (`▶`/`⏸`/`❤`), glowing playing disc, ≤3-line lore.
  Row gestures stay `PlaySong`/`ToggleFavorite` (shift handled by dispatch).
- **`MainMenuView`** — add Recently + Now Playing cards, brand hero, universal
  rules in the context row.
- **`PlaylistBrowserView` / `PlaylistView` / `PlaylistEditorView` /
  `CreatePlaylistView` / `ConfirmView` / `StatsView` / `SettingsView`** —
  re-skin chrome + context row, keep content logic; each calls `.bar(...)`.
- **`SettingsView`** — remove the `page-size` row (grid is a fixed 21 now).

### 14.3 New — pure helper `gui/menu/TransportBar.java`

Pure, headless: given a `TransportContext` (session, active playlist, isActive,
repeat, shuffle, isFavorite, currentSongId, visibleLibrary for shuffle), returns
a `BarLayout` — the 7 items + status + a slot→action map. Unit-testable without
Bukkit; the single place that encodes §12's state machine.

### 14.4 New — `gui/render/HeadTextureStore.java` (thin adapter)

- Maps glyph keys → player-head texture values (fixed registry), caches the
  resulting `ItemStack` (bounded).
- `IconFactory` resolves bar/verb icons through it when `gui.custom-icons: true`
  (default), falling back to the existing material map. `IconRegistry` keys are
  the only thing views ever see.
- Head textures are pure client data — no backend, no API, no permission.

### 14.5 Refactor — `gui` orchestration

- **`GuiController`** — handle the new `MenuAction`s: `PlayPause/PreviousTrack/
  NextTrack/FavoriteCurrent` route through the §12 resolution; `LibraryMode`
  re-renders the Songs screen in place; `QueueNext`/`AddToPlaylist` show
  placeholder feedback; `OpenNowPlaying` pushes the new view. The
  `repeatContextual`/`shuffleContextual` logic moves into the bar handlers.
- **`GuiManager.dispatch`** — carry the **shift** modifier so rows can respond
  to shift+left / shift+right (§2).
- **`GuiManager`** — extend `tickLiveStats` → `tickLiveGui` (refresh bar status +
  glyph for every open GUI, not just stats); as a `PlaybackListener` +
  `PlaylistListener`, trigger bar refreshes on playback events.
- **`PlayerGui`** — add `libraryMode` (ALL/FAVORITES/RECENT); keep
  `searchQuery`.
- **`GuiSettings`** — add `customIcons`, `frameMaterial`; clamp `pageSize` to 21.
- **`IconFactory`** — `filler`/`header` → neutral frame material from settings;
  add glyph mappings via `IconRegistry`; use `request.accentArgb()`.

### 14.6 Strings & config

- **`messages.yml`** — new keys: bar tooltips, mode chip labels, row markers and
  the 3-line row lore, gesture hints, Now Playing rows, `NEW` badge, context-row
  hints. Remove/repurpose old nav-band keys.
- **`config.yml`** — `gui.custom-icons` (default true), `gui.frame-material`,
  `gui.page-size` default **21**. All additive or default-only.

---

## 15. Migration strategy (incremental, reviewable, reversible)

Each step is small, keeps the suite green, and lands independently.

1. **Framework lock (step 0).** Redefine `Slots` (54/6-row, page size 21), add
   `MenuPage.Builder` helpers (`bar()` + `contextRow()` + header helpers,
   asserting bar completeness in `buildSlots()`), add new `MenuAction`s, add
   `IconRegistry`, `TransportBar`. Update the model tests (`MenuPageTest`,
   `NavigationConsistencyTest`, …) to the new grid. Non-GUI tests untouched.
2. **Introduce chrome.** Add `bar(...)` + header helpers + `contextRow(...)`; one
   shared `chrome()` helper each view calls. Slots 45–52 render identically
   everywhere from this point. Views converted one at a time, suite green after
   each: Main → Songs → Playlists → Playlist → Editor → Create → Confirm →
   Stats → Settings → Now Playing (new).
3. **Row gestures.** Extend `GuiManager.dispatch` with shift; wire shift+left →
   `QueueNext` (placeholder), shift+right → `AddToPlaylist` (placeholder).
4. **Songs rework.** `LibraryMode` chips (All / Favorites / Recent) + Search in
   the context row; new row rendering (markers, glow, ≤3-line lore).
5. **Unify accent + frame.** Delete per-view `ACCENT` constants; wire
   `request.accentArgb()` and the neutral frame material.
6. **Live bar.** Extend `GuiManager.tickLiveGui` + playback-event refreshes; wire
   bar status/glyph ticking; Now Playing screen.
7. **Icons.** Add `HeadTextureStore` behind `gui.custom-icons`.
8. **Docs/config.** Update `messages.yml`, `config.yml`, re-run the full suite.

Rollback is simple: each step is a small commit; `Slots` and the bar assertion
are the only lock-in points and each lives in one file.

---

## 16. Out of scope (reserved seams)

| Future | Seam it rides | Status |
| --- | --- | --- |
| **Queue** | shift+left on a row + the bar's Prev/Next/Shuffle + Repeat-ALL (§12) | reserved; needs a future `QueueAPI` |
| **Add to Playlist from a row** | shift+right on a row | reserved; placeholder now |
| **Locked / Downloaded markers** | row marker positions (§4) | reserved; needs backend state |
| **Volume/Speed in the row** | read-only info only; adjust stays in Settings | presentation-only read |
| **Categories / Artist / Album** | Songs filter modes + metadata tags | reserved; needs new `SongMetadata` data = backend, out of Phase 15 |
| **ActionBar mini-player** | existing `gui.mini-player` flag | remains future — the inventory bar supersedes it |

---

## 17. Testing checklist

**Pure model (`gui.menu`, `IconRegistry`, `TransportBar`):**
- [ ] `Slots`: every view's `MenuPage` has slots 45–51 carrying exactly the
  transport actions (bar-completeness assertion holds for all views).
- [ ] Content never spills into 36–53; content count ≤ 21 per page; cards stay
  in the middle 7 columns of rows 2–4.
- [ ] `Paging` clamps at `PAGE_SIZE=21`; page count math correct.
- [ ] `TransportBar` state machine: playlist-active / direct-active / idle →
  correct actions + inert flags (play/pause, prev/next, favorite, repeat,
  shuffle, status text).
- [ ] `MenuPageDiff` still diffable across mode switches and screen pushes.
- [ ] `IconRegistry` exposes every key the views reference; unknown keys fall
  back to a material (never a null item).

**Views:**
- [ ] Every screen renders: header rules (Back=0 / brand on Main, breadcrumb=4,
  page 5, primary 6, arrows 7/8), bar (45–52), content in the 7×3 window,
  dynamic context row (36–44).
- [ ] Songs row state is visual: playing row glows + `▶`/`⏸`, favorite shows `❤`,
  and lore is ≤ 3 lines with no repeated state dump.
- [ ] Songs modes: All / Favorites / Recent / Search produce the correct
  filtered cards + breadcrumb + active chip.
- [ ] Shift gestures dispatch to `QueueNext` / `AddToPlaylist` (placeholder
  feedback); plain left/right still play / favorite.
- [ ] Empty / loading / error states render the illustrative remedy item +
  remedy hint in the context row + Retry where applicable, bar still present.
- [ ] Now Playing renders live rows; Stats/Now Playing live refresh at 1 Hz.

**Controller:**
- [ ] Transport actions route to the right API per §12 (playlist vs direct).
- [ ] Library-mode switching re-renders in place; stale-render token still
  guards async provisions.
- [ ] Confirm flow (cancel=slot 0, confirm=slot 6) unchanged; bar live throughout.

**Integration / acceptance:**
- [ ] Open every screen: bar never moves, no flicker, Esc closes, anvil flows
  (search/rename/create) re-open the same screen.
- [ ] Playback while browsing: pausing via the bar from any screen leaves the
  current screen intact.
- [ ] `com.tofemusic.gui` contains zero `engine.*` imports; no API, playlist,
  scheduler, or persistence files changed.
- [ ] Full test suite green; no config data migration needed.

---

*See also: docs/GUI_ARCHITECTURE.md (the v0.5.0 design this overhauls),
docs/ARCHITECTURE.md (threading invariants), ADR-0015 (non-blocking reads),
DEVELOPMENT_GUIDE.md §9.4 (integration rules).*
