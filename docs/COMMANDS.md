# TofeMusic Commands, Permissions & Messages

Reference for the v0.4.1 user-facing command surface. The `/music` command is a
thin consumer of the public `MusicAPI` — it never touches engine internals. See
[ADR-0013](adr/0013-user-command-surface.md) for the design rationale.

---

## 1. Commands

`/music` is registered for both players and console. Player-only subcommands
(`play`, `stop`, `pause`, `resume`, and the playback playlist actions `status`,
`play`, `stop`, `pause`, `resume`, `next`, `previous`) reject console usage;
`list`, `info`, `reload`, `help`, and the playlist management actions work from
the console too.

### 1.1 `/music play <song>`

Play a song. Everything after `play` is treated as the song name, so names with
spaces work directly. Matching ignores case, the `.nbs` extension, and
surrounding whitespace (exact normalized match; no fuzzy matching yet).

- Names with spaces: `/music play Bad Apple` plays `bad apple`.
- Quotes are optional and stripped: `/music play "Bad Apple"`.
- Starts playback for the player who runs it.
- Fails with `play.already-playing` if the player already has an active session.
- Unknown songs → `play.not-found`; parse failures → `play.parse-failed`.
- **Permission:** `tofemusic.play` · **Player only:** yes
- **Examples:** `/music play my_epic_tune`, `/music play Bad Apple`

### 1.2 `/music stop`

Stop the current song for the player.

- No active session → `stop.nothing-playing`.
- **Permission:** `tofemusic.stop` · **Player only:** yes

### 1.3 `/music pause`

Pause the current song.

- Already paused → `pause.already-paused`; nothing playing →
  `pause.nothing-playing`.
- **Permission:** `tofemusic.pause` · **Player only:** yes

### 1.4 `/music resume`

Resume a paused song.

- Not paused → `resume.already-playing`; nothing playing →
  `resume.nothing-playing`.
- **Permission:** `tofemusic.resume` · **Player only:** yes

### 1.5 `/music list [page]`

List available songs, paginated. Page size comes from
`commands.list-page-size` in `config.yml` (default 10).

- `page` defaults to 1; values ≤ 0 or non-numeric → `list.invalid-page`.
- Last page shows a footer with the page range and the next page number.
- No songs → `list.empty` (points at the `songs` folder).
- **Permission:** `tofemusic.list` · **Player only:** no

### 1.6 `/music info <song>`

Show details for a song: title, author, length, tempo, note count, loop
metadata, format, and cache status. Loads the song if it is not cached yet
(async on the loader thread; delivered on the entity thread). Song names with
spaces and optional quotes work as in `/music play`.

- Unknown song → `info.not-found`; parse failure → `info.parse-failed`.
- **Permission:** `tofemusic.info` · **Player only:** no

### 1.7 `/music reload [songs|all]`

Reload the song library from disk: rescans the `songs` folder and clears the
parsed-song cache, so songs added on disk become available, songs removed no
longer resolve, and edited `.nbs` files are re-parsed on the next load. Active
playback sessions are never interrupted — they keep the songs they are playing.

- No scope, `songs`, or `all` all do the same thing. `all` means "every
  reloadable scope", which today is just the song library. Only the song
  library is reloadable at runtime.
- Output is a short summary: the song count before and after (with how many were
  added/removed, or "(unchanged)"), that the cache was refreshed, and whether
  any playback sessions are active (and unaffected).
- `config.yml` and `messages.yml` are read at plugin startup and are **not**
  reloadable at runtime — editing them requires a server restart.
- Unknown scope → `reload.unknown-scope`.
- **Permission:** `tofemusic.reload` · **Player only:** no
- Defaults to operators only; `tofemusic.admin` also grants it.
- **Examples:** `/music reload`, `/music reload songs`, `/music reload all`

### 1.8 `/music help [command]`

Show the command list, or details for one command.

- `help` with no argument → full list with syntax, description, and permission
  per command.
- `help <command>` → description, example syntax, and permission.
- Unknown topic → `help.no-such-command`.
- **Permission:** `tofemusic.use` · **Player only:** no
- **Examples:** `/music help`, `/music help play`

### 1.9 `/music playlist <action> [...]`

Manage and play playlists. Playlists are stored as YAML files under
`plugins/TofeMusic/playlists/`, persist across restarts, and survive song
library reloads. Playlist names are case-insensitive, may contain spaces (wrap
them in quotes or take the whole rest of the line), and are slugged to safe file
names (`My Roadtrip` → `my-roadtrip.yml`).

Actions:

| Action | Syntax | Description |
| --- | --- | --- |
| `status` | `/music playlist status` | Show your active playlist (player only) |
| `create` | `/music playlist create <name>` | Create an empty playlist |
| `delete` | `/music playlist delete <name>` | Delete a playlist |
| `rename` | `/music playlist rename <old> <new>` | Rename a playlist (updates the file) |
| `list` | `/music playlist list` | List all playlists |
| `show` | `/music playlist show <name>` | Show a playlist's songs |
| `add` | `/music playlist add <name> <song>` | Add a song (the rest of the line is the song name) |
| `remove` | `/music playlist remove <name> <position>` | Remove a song by position (1-based) |
| `clear` | `/music playlist clear <name>` | Remove all songs from a playlist |
| `play` | `/music playlist play <name>` | Start playing a playlist (player only) |
| `stop` | `/music playlist stop` | Stop playlist playback (player only) |
| `pause` | `/music playlist pause` | Pause playlist playback (player only) |
| `resume` | `/music playlist resume` | Resume playlist playback (player only) |
| `next` | `/music playlist next` | Skip to the next song (player only) |
| `previous` | `/music playlist previous` | Go back to the previous song (player only) |
| `shuffle` | `/music playlist shuffle <name> <on\|off>` | Toggle shuffle for a playlist |
| `repeat` | `/music playlist repeat <name> <none\|all\|one>` | Set the repeat mode |
| `help` | `/music playlist help` | Show the playlist command list |

Behavior notes:

- **Removing songs:** the position is the last argument (1-based, matching
  `show`); every token before it is the playlist name, so names with spaces
  work the same way as for the other actions, quoted or not — for example
  `/music playlist remove My Roadtrip 2`. Out-of-range positions and unknown
  playlists fail with an error and leave the playlist untouched.
- **Advancement:** when the current song finishes, the playlist advances
  automatically (repeat `none` stops at the end, `all` wraps to the start, `one`
  loops the current song until changed).
- **Missing songs:** a playlist keeps its entries even if the song file is later
  removed. Unplayable songs are skipped forward at runtime; the on-disk playlist
  is never modified. If nothing is playable, playback stops with an error.
- **Interruption:** starting a plain `/music play <song>` while a playlist is
  active stops the playlist; starting a playlist stops any plain playback.
- **Adding songs:** unknown song names are rejected at add time
  (`playlist.errors.missing-song`); a song already in the playlist is rejected
  as a duplicate (`playlist.errors.duplicate`), compared by normalized id so
  case and `.nbs`-extension differences count as the same song. Deleting a song
  file afterwards is fine — it is skipped when the playlist reaches it.
- **Limit:** the playlist system caps stored playlists at **5** (enforced by
  the coordinator for both the command layer and the GUI). A sixth `create` is
  rejected with `playlist.errors.limit-reached`; deleting a playlist frees a
  slot.
- **Permission:** `tofemusic.playlist` · **Player only:** see table
- **Examples:** `/music playlist create Roadtrip`, `/music playlist add Roadtrip Bad Apple`,
  `/music playlist repeat Roadtrip all`, `/music playlist play Roadtrip`

### 1.10 `/music default <action>` (Group mode)

Administrator control of the ambient **Default Music** soundtrack that plays
outside Music Disco regions while Group mode is enabled. The branch exists
only while Group is enabled.

| Action | What it does |
| --- | --- |
| `list` | Show the global default, every world assignment, fade and repeat. |
| `global <playlist>` / `global remove` | Set or remove the global fallback. |
| `world <world> [playlist]` | Show or set one world's playlist (world name or UUID). |
| `world <world> remove` | Remove that world's assignment. |
| `fade <seconds>` | Transition fade duration (0-30 s). |
| `repeat <off\|one\|all>` | Repeat rule for default playlists. |
| `player [player]` | Inspect a player's current source (kind, region, playlist, song). |

- **Precedence:** a region with a playlist always wins; otherwise the world
  assignment; otherwise the global default; otherwise silence.
- **Validation:** playlist names are checked before they are stored; missing
  playlists are reported and fall back at playback time.
- **Permission:** `tofemusic.default` (op) - regular players cannot manage it.
- **Examples:** `/music default global calm`,
  `/music default world world_nether boss`

Music Disco regions have their own branch, `/music disco ...` (permission
`tofemusic.disco`), documented in [GROUP.md](GROUP.md).

---

### 1.11 `/music gui` and `/music admin`

- `/music gui` opens the player menu: Songs, Favorites, Statistics, Settings
  and Now Playing. See [GUI_PLAYER_GUIDE.md](GUI_PLAYER_GUIDE.md).
- `/music admin` opens the Music Disco and Default Music admin menu. It needs
  Group mode and `tofemusic.gui.admin`, plus `tofemusic.disco` for the region
  screens and/or `tofemusic.default` for Default Music. Without Group mode the
  command explains why and opens nothing. See
  [GUI_ADMIN_GUIDE.md](GUI_ADMIN_GUIDE.md).
- Both are player-only. Messages live under `gui.*` and `gui.admin.*` in
  `messages.yml`.

---

## 2. Permissions

| Node | Grants | Default |
| --- | --- | --- |
| `tofemusic.use` | `/music help` and `/music toggle` | `true` |
| `tofemusic.play` | `/music play` | `true` |
| `tofemusic.stop` | `/music stop` | `true` |
| `tofemusic.pause` | `/music pause` | `true` |
| `tofemusic.resume` | `/music resume` | `true` |
| `tofemusic.list` | `/music list` | `true` |
| `tofemusic.info` | `/music info` | `true` |
| `tofemusic.reload` | `/music reload` | `op` |
| `tofemusic.playlist` | `/music playlist <action>` | `true` |
| `tofemusic.disco` | `/music disco <action>` (Group mode) | `op` |
| `tofemusic.default` | `/music default <action>` (Group mode) | `op` |
| `tofemusic.gui` | `/music gui` (player menu) | `true` |
| `tofemusic.gui.admin` | `/music admin` (also needs `tofemusic.disco` or `tofemusic.default`) | `op` |
| `tofemusic.admin` | Implies all of the above | `op` |
| `tofemusic.dev` | The internal `/musicdev` diagnostics suite | `op` |

Notes:

- The base `music` command has no plugin-level permission; every subcommand
  checks its own node (`help` and `toggle` use `tofemusic.use`).
- `tofemusic.admin` grants every `tofemusic.*` node listed in its `children`,
  but not `tofemusic.dev` (which stays operator-only).
- Tab completion respects permissions: subcommands the sender cannot use are
  never suggested.

---

## 3. Messages

All user-visible text lives in `plugins/TofeMusic/messages.yml`. On first start
the plugin writes the default file; edits there **override** the built-in
fallbacks and do not require recompiling the plugin. `&` color codes are
translated (`&a`, `&c`, `&f`, `&7`, ...); `&r` resets formatting.

### 3.1 Placeholders

| Placeholder | Meaning |
| --- | --- |
| `{prefix}` | The global prefix (from the `prefix` key) |
| `{song}` | A song name |
| `{count}` | A count (songs, loops, ...) |
| `{page}` / `{pages}` / `{next}` | Current / total / next page |
| `{value}` | A field value (info lines, invalid page input) |
| `{max}` | Maximum loop count |
| `{version}` | Plugin version |
| `{permission}` | A permission node |
| `{reason}` | An error reason (e.g. parser message) |
| `{sub}` | An unknown subcommand name |
| `{before}` / `{after}` | Song count before / after a reload |
| `{added}` / `{removed}` | Songs added / removed by a reload |
| `{playlist}` | A playlist name |
| `{position}` | A 1-based playlist entry position |
| `{index}` / `{total}` | Current position / total songs in the active playlist |
| `{repeat}` | Repeat mode (`off` / `all` / `one`) |
| `{shuffle}` | Shuffle state (`on` / `off`) |
| `{action}` | A playlist action name |

### 3.2 Top-level structure

```
prefix: "&8[&bTofeMusic&8]&r "
errors:      no-permission, player-only, unknown-subcommand, invalid-page, internal
play:        started, already-playing, not-found, parse-failed, usage
stop:        stopped, nothing-playing, usage
pause:       paused, already-paused, nothing-playing, usage
resume:      resumed, already-playing, nothing-playing, usage
list:        header, entry, empty, page, usage
info:        header, title, unknown-author, length, length.minutes, length.seconds,
             tempo, notes, loop, loop.off, loop.infinite, loop.count, format,
             cache, cache.cached, cache.not-cached, not-found, parse-failed, usage
reload:      complete, songs, songs-unchanged, cache, cache-refreshed, playing,
             playing-unaffected, playing-none, usage, unknown-scope
playlist:    created, deleted, renamed, added, removed, cleared, updated, started,
             stopped, paused, resumed, advanced, none-active,
             status.{playing,paused,stopped}, list.{header,entry,empty},
              show.{header,entry,footer,empty}, repeat.{none,all,one},
              value.{on,off}, errors.{not-found,empty,no-playable,invalid-position,
              missing-song,duplicate,exists,name-blank,name-too-long,name-invalid,
              usage,shuffle-value,repeat-value,start-failed,limit-reached},
             help.{header,line,desc.{status,create,delete,rename,list,show,add,
             remove,clear,play,stop,pause,resume,next,previous,shuffle,repeat,help}}
help:        header, subheader, line, footer, no-such-command,
             detail.description, detail.syntax, detail.permission,
             desc.{play,stop,pause,resume,list,info,reload,playlist,help}
gui:         title, disabled, loading, error.retry,
             main.{breadcrumb,songs,songs.lore,favorites,favorites.lore,
             playlists,playlists.lore,statistics,statistics.lore,
             settings,settings.lore,coming-soon,hints,hints.lore},
             nav.{back,back.lore,close,close.lore,page,next-page,prev-page},
             songs.{breadcrumb,empty,empty.lore,error,error.lore,
             repeat,repeat.lore,repeat.mode.{none,one,all},
             favorites.{breadcrumb,empty,empty.lore},
             shuffle,shuffle.lore,search,search.lore,
             search.breadcrumb,search.empty,search.empty.lore,
             clear-search,clear-search.lore,
             row.{playing-marker,playing,favorite-marker,favorite,
             not-favorite,duration,notes,author,play-hint}},
              now-playing.title,
              search.{title,hint},
              playlists.{breadcrumb,empty,empty.lore,error,error.lore,
              create,create.lore,create.breadcrumb,create.title,create.hint,
              create.intro,create.intro.lore,create.enter-name,create.enter-name.lore,
              row.{count,repeat,shuffle,playing,play-hint},
              repeat.mode.{none,one,all}},
              playlist.{breadcrumb,empty,empty.lore,error,error.lore,
              play,play.lore,stop,stop.lore,edit,edit.lore,rename,rename.lore,
              rename.title,rename.hint,delete,delete.lore,
              status.{title,playing,paused,stopped},
              row.{playing-marker,playing,position,duration,notes}},
              editor.{breadcrumb,breadcrumb.create,empty,empty.lore,
              selected,selected.lore,current,clear-selection,clear-selection.lore,
              clear-playlist,clear-playlist.lore,select-all,select-all.lore,
              clear-all,confirm,confirm.lore,
              row.{selected-marker,selected,select-hint}},
              confirm.{breadcrumb,cancel,cancel.lore,confirm,confirm.lore,
              delete.{title,lore},clear.{title,lore},
              save.{create.title,overwrite.title,lore}},
              stats.{breadcrumb,error,error.lore,listening,played,
              most-played-song,most-played-artist,current-state,playlist-count,
              progress,countdown,
              value.{plays,single-play,never,unknown-artist,none},
              state.{playing,paused,stopped,finished},
              time.{long,short}},
              settings.{breadcrumb,error,error.lore,
              section.{playback,overlay,player,gui},
              volume,volume.lore,speed,speed.lore,repeat,repeat.lore,
              repeat.mode.{none,one,all},shuffle,shuffle.lore,
              overlay-enabled,overlay-enabled.lore,overlay-style,overlay-style.lore,
              auto-resume,auto-resume.lore,auto-play-next,auto-play-next.lore,
              page-size,page-size.lore,hint},
             value.{actionbar,bossbar,off,on,seconds,percent,speed,enabled,disabled,highlight}
```

Every message key also has a code-side fallback, so even an empty or partially
overridden `messages.yml` degrades gracefully instead of printing raw keys.

### 3.3 Example edit

```yaml
prefix: "&7[&6♪&7]&r "
play:
  started: "&2♪ Now playing &f{song}"
```

---

## 4. Config

`config.yml` is generated on first run with full defaults and comments. Key
knobs referenced in this document:

```yaml
commands:
  list-page-size: 10            # songs per page for /music list
gui:
  enabled: true                 # master switch for /music gui
  overlay-style: actionbar      # now-playing toast: actionbar | bossbar | off
  now-playing-timeout-seconds: 5
  page-size: 36                 # server cap for the 9x4 content grid
  overlay-gradient:             # warm palette for the now-playing toast
    - "FFD54F"
    - "FF8F00"
    - "FF5252"
    - "E040FB"
group:
  selection-item: BLAZE_ROD     # item for region corner selection
  max-regions: 100
  max-region-volume: 1000000
modules:
  individual:
    enabled: true               # exactly one of individual/group
  group:
    enabled: false
storage:
  directory: "data"             # shared module storage
```

---

## 5. Behavior notes

- Playback, loading, and info lookups are async where required; messages are
  always delivered on the calling player's thread (or directly to the console),
  never cross-thread.
- Internal errors are caught and reported as `errors.internal` ("check the
  server console"); the underlying exception is logged, never shown to players.
- Player sessions are per-player: each player's `/music play` is independent,
  and `/music stop`/`pause`/`resume` only affect the caller. Playlist playback
  is likewise per-player.
- Playlists survive restarts and reloads (`/music reload` keeps playlists
  intact; only the song index is rebuilt).
- **Favorites** are per-player and persist across restarts as YAML under
  `plugins/TofeMusic/favorites/`. In the Songs menu, right-click a song to
  toggle its favorite state; the Favorites card on the Main Menu opens the
  Songs menu filtered to favorites.
- **Session repeat** (the Repeat control in the Songs menu) is a per-player,
  in-memory toggle that cycles Off → One → All and applies to the next song
  played from the menu. It is independent of playlist repeat modes.
- **Playlist GUI** — the Playlists card on the Main Menu opens a full in-game
  management flow: a browser (one row per playlist with count and
  repeat/shuffle badges, left-click to open, right-click to play), a
  single-playlist view (Repeat/Shuffle/Status live in the permanent player bar,
  with Play/Stop as the row-4 primary and Edit/Rename/Delete to the right), a
  create wizard (anvil name prompt → empty editor → confirm), and a playlist
  editor where left-click builds an ordered selection that is committed
  atomically through `setSongs` only when you confirm. Delete, clear and
  overwrite all go through a shared confirmation dialog; cancelling anywhere
  never calls the API. The five-playlist cap applies to the GUI exactly as it
  does to the command layer.
- **Statistics GUI** — the Statistics card on the Main Menu opens a read-only
  statistics menu: listening time, songs played, most-played song and artist,
  the current playback state, and the playlist count, one statistic per item.
  The now-playing progress bar and countdown timer are live and refreshed by
  the same single global ticker while the menu is open. Data is tracked
  per-player by a `PlaybackListener` consumer (`com.tofemusic.stats`) and
  persisted under `plugins/TofeMusic/stats/<uuid>.yml` on a daemon I/O thread;
  the GUI only renders immutable snapshots and never queries the store
  directly.
- **Settings GUI** — the Settings card on the Main Menu opens the player's
  per-player control center. Rows are grouped into Playback (Volume,
  Playback speed, Repeat, Shuffle), Overlay (Overlay, Overlay style), and
  Player (Auto resume, Auto play next). Each row shows the current value;
  **left-click advances to the next value and right-click moves to the
  previous value** (booleans toggle either way), and every change is applied,
  persisted automatically, and the menu re-rendered — there is no Apply
  button. Volume is clamped at 0%–100% in 10% steps; speed cycles
  {0.5, 0.75, 1.0, 1.25, 1.5, 2.0}; repeat cycles Off→One→All; overlay style
  cycles ActionBar→BossBar→Off. Preferences are stored per-player under
  `plugins/TofeMusic/settings/<uuid>.yml` on a daemon I/O thread (atomic
  writes); the GUI only ever talks to `SettingsAPI` and never touches YAML.
- **GUI redesign (Phase 15 / v0.6.0)** — every screen now shares one unified
  **6-row (54-slot)** layout: a header row (back / breadcrumb / page / primary
  / arrows), a fixed 21-slot content grid, a dynamic context row, and a
  **permanent player transport bar** in the bottom row (Close, Repeat, Prev,
  Play/Pause, Next, Favorite, Shuffle, Status). The bar never moves between
  screens and stays visible even in loading/empty/error/confirm states. Its
  state is **live**: it refreshes from playback and playlist events plus a 1 Hz
  global ticker, so the play/pause glyph, repeat, shuffle, favorite, and the
  status line (song + `m:ss / m:ss` progress) always reflect reality. Rendering
  is **diff-based** — only changed slots are rewritten, so live bar updates
  never rebuild the screen. Every menu follows the same navigation language
  (Back bottom-left on child menus, breadcrumb in the header, primary center);
  active values are highlighted in the accent color, and the now-playing song
  row glows. Closing a menu or leaving clears all per-player GUI state so
  nothing is retained between sessions.
- **Now-playing overlay** — when a song starts, changes, is resumed, paused, or
  stopped, a transient toast appears in the player's action bar (or a boss bar)
  with a fade-in, an animated gradient, and a fade-out. Channel and duration are
  `gui.overlay-style` and `gui.now-playing-timeout-seconds` in `config.yml`; the
  animated palette is `gui.overlay-gradient` (a list of hex RGB colors, cycled
  in order). It is driven by a single global ticker with no per-player tasks.
