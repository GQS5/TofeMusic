# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.9.1-rc.1] - 2026-12-18

Release candidate. It contains the public developer API v1 (below) and the
Phase 9 release remediation. Automated verification passed. Live Paper and
Folia verification is still required before a final 0.9.1 release.

### Fixed (Phase 9 release remediation)

Each fix has a regression test that fails on the 0.9.0 code and passes now,
except where an entry says otherwise. The finding IDs refer to the Final QA
audit.

- **R-01 (P0):** player data has explicit load states. A load that has not
  finished, or has failed, is never treated as empty data, and defaults are
  never saved over a real file.
- **R-02:** the legacy disco system is retired. `/musicdisco` is a stateless
  pointer to `/music disco`, so the Group module is the only region authority.
- **R-03:** playback requests are ordered per player with request tickets. A
  slow song load can no longer start after a newer play or stop. A delayed
  fade stop spares a newer song. Individual, Group and Default Music stop
  exactly the engine session they orphaned, never a newer one. A start that a
  newer request replaced is reported as "superseded", not as an error.
- **R-04:** `YamlStore` writes are transactional. A failed write rolls back only
  the owner's change and reports `saved=false`; it is never reported as saved.
  A load gate keeps writes from racing the initial load.
- **R-05:** an unreadable or duplicate playlist file is never overwritten. The
  conflict is reported explicitly.
- **R-06 / R-21:** membership carries the player's world, so Default Music
  starts on join outside regions and follows world changes. Region membership
  is re-checked on world change, respawn, join and refresh. Teleports and moves are checked at MONITOR priority after
  cancellation. A player standing still inside a new region now enters it.
- **R-07:** a race between a SYNC region's last exit and a new entry can no
  longer leave a closed shared timeline.
- **R-08:** a SYNC region plays at 1.0x for everyone. One listener's personal
  speed no longer ends the shared song early.
- **R-09:** the SYNC shared clock starts when the song is first audible. Late
  joiners hear the correct position, and `playAt(0)` keeps the tick-0 notes.
- **R-10:** every GUI action checks the same permission nodes as the matching
  command.
- **R-11..R-14:** loop wraps play in order. A song added after a failed or
  instant load is found without a restart. A listener that stops a session
  inside a loop or finish callback stops the remaining notes. Pause clears the
  queued notes.
- **R-16:** a synchronous engine call that times out is withdrawn, so a play
  that was reported as failed can no longer start later.
- **R-18:** a missing or corrupt song is skipped, logged, and playback moves on.
  This applies to Individual queues and SYNC/ON_ENTRY regions. A list of only
  broken songs ends instead of looping.
- **R-19:** Repeat ALL keeps every song of a cycle longer than 64 songs.
- **R-20:** adding to the queue while a song finishes no longer loses the song.
  A GUI remove click removes only the song that was shown.
- **R-22:** deleting a region hands its members to Default Music.
- **R-24:** a failing shutdown step no longer skips the later ones. File
  replacement retries brief Windows sharing violations, and temporary files are
  cleaned up. (Hardening. The retry cannot be failed on demand, and the
  shutdown helper is new, so neither test can run against 0.9.0.)
- **R-26 / R-27:** a disabled module cannot register commands. A command that
  is only reachable as `/tofemusic:<name>` is reported. (The R-27 warning needs a
  real Bukkit `CommandMap`; it is on the live checklist.)
- **P3:** `messages.yml` `playlist.value` `on`/`off` keys are quoted (YAML read
  them as booleans). `/musicdev` usage lists `autotest`. Stop requests after a
  fade with no follow-up action no longer throw.

Deferred findings and the live checklist are in `docs/RELEASE_0.9.1-rc.1.md`.


### Added

- **Public developer API v1 (Phase 8).**
  - New Gradle project `:api` (`com.tofemusic:tofemusic-api:1.0.0`,
    `TofeMusic-API-1.0.0.jar` with sources and javadoc). It holds the
    JDK-only contracts in `com.tofemusic.api.v1`: `TofeMusicProvider`,
    `IndividualMusicService`, `GroupMusicService`, `DefaultMusicService`,
    immutable records, sealed results, `Subscription`, `ApiVersion` and
    `Availability`. The plugin jar bundles the same classes. Local
    publication only (`publishToMavenLocal`); nothing is published
    remotely.
  - Discovery through Bukkit's `ServicesManager`. `TofeMusicProvider` is
    registered after the core starts and withdrawn first on disable. It
    reports mode, API version and per-service availability
    (`AVAILABLE`, `INACTIVE_MODE`, `MODULE_DISABLED`, `PLUGIN_DISABLED`).
  - Stale-proof handles. A module disable or reload invalidates the
    handles and cancels their subscriptions before availability listeners
    run. Old handles return `UNAVAILABLE` results and throw
    `ServiceUnavailableException` from queries.
  - Explicit results everywhere: `PLAYER_OFFLINE`, `INVALID_WORLD`,
    `UNAVAILABLE` and `INTERNAL_ERROR`. Stages never complete
    exceptionally. The Individual settings and favorites calls now return
    results instead of `void` or `boolean`.
  - Group: membership queries (`regionOf`, `participants`, `regionAt`)
    and `MembershipChange` events.
  - Example integration `examples/example-plugin`, compiled by the build
    and checked to import only the API.
  - Internal (compatible defaults only):
    `IndividualPlaybackService.addFavorite` and `removeFavorite`;
    `GroupPlaybackService.regionOf` and `membersOf`;
    `GroupListener.onMembershipChanged`; `ServiceRegistry` change
    listeners.
  - Docs: `API.md`, `API_INDIVIDUAL.md`, `API_GROUP.md`,
    `API_DEFAULT_MUSIC.md`, `API_THREAD_SAFETY.md`, `API_VERSIONING.md`,
    `EXTERNAL_PLUGIN_SETUP.md`, and ADR 0016.
  - Tests: 86 new (73 root + 13 API). 1108 root tests, 0 failures, 9
    skipped (pre-existing).
  - No live Paper or Folia server test of the API yet.
- **GUI framework and admin menu (Phase 7).**
  - The GUI is now a presentation layer over module services, with a
    session/holder framework: `GuiSessionRegistry`, `PlayerGui` sessions,
    the `GuiHolder` inventory identity, `GuiClickPolicy`, and
    `PlayerGuiController` and `AdminGuiController`.
  - New `/music admin` (`tofemusic.gui.admin`, op) manages Music Disco
    regions: list, inspect, start/stop/next/previous, playlist, mode,
    repeat, silent, delete with confirmation, and create from the shared
    selection.
  - `/music admin` also manages Default Music: global and per-world
    playlists, the resolved source, fade and repeat.
  - Now Playing gains Pause/Resume, Stop, Clear queue and click-to-remove
    queue entries. Songs gains shift-click to queue and an *Unavailable*
    marker.
  - In Group mode the player menu shows the managed source, read-only.
  - `IndividualPlaybackService.progress(UUID)` gives non-blocking
    position/length reads. The Group module now provides
    `GroupRegionSelection` as a service.
  - Tests: 74 new (1035 total, 0 failures).
  - Docs: `PHASE7_GUI.md`, `GUI_PLAYER_GUIDE.md`, `GUI_ADMIN_GUIDE.md`.
- **Individual music module (Phase 4).** `tofemusic:individual` is now a real
  feature module: one independent session per player (position, queue, repeat,
  volume, speed), a `IndividualPlaybackService` developer API published through
  the service registry, and `/music` branches for `session`, `queue`, `next`,
  `prev`, `repeat`, `volume`, `speed` and `fade`.
- Branch extension for core-owned command roots: modules can own subcommands
  under `/music` without owning or unregistering the root itself.
- `MusicEngineService` gains `pause`/`resume`, `observe(listener)`,
  `repeat`/`setRepeat` and `songIds`, so modules never touch `MusicAPI`
  directly.
- Module listener seam (`ListenerRegistrar`) so a module can register Bukkit
  listeners through its context and have them released on disable.
- Settings gained a generic `update` change API used to persist volume, speed
  and repeat preferences.
- Tests: individual playback semantics, module lifecycle, command branches,
  completion and cleanup (804 tests, 0 failures).
- **Default ambient music (Phase 6).** Group mode now keeps a continuous
  default soundtrack playing outside Music Disco regions, with per-world
  overrides (keyed by world UUID), a global fallback and explicit silence.
  `DefaultMusicService` is published through the service registry and
  `/music default` manages assignments, fade duration, repeat and player
  source inspection. Region music always wins: entering a region fades the
  default out before the region starts, leaving resumes it, and region-to-
  region moves never restart it. Silent regions suppress everything.
  Transitions are **sequential fades**, not simultaneous crossfades - the
  native engine keeps one source per player (audit documented in
  `docs/ARCHITECTURE.md`). Assignments persist in `data/default-music.yml`
  through the shared storage with atomic writes and corrupt-data preservation.

### Changed

- GUI (Phase 7):
  - All player playback goes through `IndividualPlaybackService`. The GUI no
    longer plays, stops or advances through `MusicAPI`/`PlaylistAPI`.
    `GuiController` is removed.
  - Every click and drag is cancelled while a TofeMusic GUI is open. Only
    plain and shift left/right clicks on GUI slots run actions, with a
    150 ms debounce and a per-session action latch.
  - GUI inventories are identified by holder, never by title. Opening a GUI
    disposes the previous session. Close, quit, module disable and shutdown
    end sessions exactly once.
  - The transport bar's Previous/Next follow Individual history and queue,
    not an "active playlist" flag. Repeat is shown as managed in Group mode.
  - `GuiFlowTest` and `LiveTransportRefreshTest` were migrated to the
    service contract, with the same test counts.

- `/music` consults module branches when the legacy parser does not know the
  subcommand; tab completion merges both.
- The Individual module is enabled by the core in Individual mode; quitting
  stops the session, dying does not.

### Added

- **Modular core (Phase 2).** `com.tofemusic.core.TofeCore` is the composition
  root: a `ModuleManager` with `LOADED` / `ENABLED` / `DISABLED` / `FAILED`
  lifecycle, dependency ordering, mutual exclusion, failure cleanup and
  fresh-instance reload; a typed `ServiceRegistry`; a central
  `CommandRegistry`; a `MusicEngineService` facade over the native engine; and
  a shared `StorageManager`.
- Individual and Group music modes are modules (`tofemusic:individual`,
  `tofemusic:group`) that exclude each other. Exactly one must be enabled
  (`modules.*.enabled`); enabling both or neither stops startup with a clear
  configuration error.
- Shared storage under `data/` (configurable `storage.directory`) with one
  daemon I/O thread, atomic writes, and a file that cannot be parsed is never
  overwritten by an empty config.
- `GroupSessionService` contract for future shared/independent group sessions.
- **Dynamic command system (Phase 3).** `ModuleCommandRegistry` is the single
  command integration point: module-scoped registration, sender rules,
  command and subcommand permissions, permission-aware help and tab
  completion, and deterministic conflicts (both owners and the path, reserved
  core names rejected).
- The Bukkit command adapter mirrors module commands into the server command
  map at runtime (namespaced under `tofemusic:` and as plain `/name` when
  free), removes them when the module disables, and refreshes online players'
  client command tree.
- Stress coverage for the playback engine: dense songs, a five-second stall,
  jittery tick deltas (no lost or duplicated notes), multiple concurrent
  sessions, backlog bounding and backlog cleanup when a session stops.

### Changed

- **Notes keep their musical order across a stall.** Each player now has an
  ordered backlog of `ScheduledNote`s. A late tick appends everything it
  missed and the backlog drains over the following ticks with a bounded budget
  (32-64 notes per tick), instead of firing every accumulated note at once.
- **The catch-up clamp is gone.** `MAX_CATCHUP_TICKS` no longer shortens a song
  after lag; the position advances by exact tempo integration
  (`TempoMap.advance`), which also fixes tempo-changing songs. The backlog is
  capped at 4096 notes per player and every dropped note is counted and
  reported, never dropped silently.
- **The profiler now measures the production tick.** `beginTick`/`endTick`
  record the real tick duration, so `avgTick`, `maxTick`, p95 and p99 are no
  longer always zero. New counters report the largest backlog, dropped notes
  and coalesced ticks.
- Sound dispatch resolves `(sound, pitch, volume)` on the playback thread,
  reads the player location once per batch and only clones it for panned
  notes; a skipped tick while the engine is busy is counted as coalesced and
  loses no song time (the next delta covers it).
- **Stopping a session silences queued sound tasks.** `DispatchGate` bumps a
  per-player generation on stop, and the generation check runs in the same
  per-player critical section as the sound itself: a stop arriving mid-batch
  waits for the note in flight and no further note can start after it returns.
- The profiler now reports the backlog's oldest-note age (`maxBacklogAgeMs`)
  from the monotonic clock, not from musical ticks (which a loop resets).
- Documented the drain ceiling precisely: 32-64 notes per player per tick is a
  hard maximum, so sustained production above 64 notes per tick grows the
  backlog to its 4096-note cap and drops the oldest notes (counted).
- `config.yml` gains `modules.individual.enabled`, `modules.group.enabled` and
  `storage.directory`.
### Added

- **Group module and Music Disco (Phase 5).** `tofemusic:group` is a real
  region-based mode: cuboid regions with normalized bounds, overlap rejection
  (adjacent boxes allowed, shared boundary blocks rejected, worlds separate),
  a per-admin selection tool and `/music disco` administration.
- SYNC playback: one shared timeline per region; joiners seek into the current
  song position; the last participant leaving stops the session completely
  (regression-tested) and a re-entry restarts the playlist from the beginning.
- ON_ENTRY playback: every entrant gets an independent timeline.
- Repeat OFF/ONE/ALL for both modes, validated playlist references, region
  persistence in the shared `REGIONS` storage domain (atomic writes, corrupt
  files never overwritten, invalid stored entries reported and kept), and a
  `GroupPlaybackService` developer API with explicit result types.
- The engine gained an additive seek (`playAt`): a session can start at a
  position without replaying earlier notes. Needed by SYNC joins; no engine
  internals were rewritten.

### Changed

- `/music disco` is registered by the Group module only while it is enabled.
- Region detection uses a chunk index (no full region scan per movement) and
  keeps one membership per player; enter/exit transitions are idempotent.

## [0.9.0] - 2026-12-16

### Changed

- **GUI redesigned around a calmer, consistent visual language.** All GUI text
  now goes through one MiniMessage-capable pipeline: gradients, hex colors and
  decorations render in item names and lore, legacy `&` codes still work, and
  a malformed tag falls back to readable plain text instead of breaking a menu.
- **Transport bar reduced to four centred controls**: Repeat, Previous, Now
  Playing and Next. The Close button, the Shuffle/random-song button, the
  Favorite-current button and the separate status strip are gone.
- **Repeat is one on/off toggle** for the current song (the legacy ALL mode
  counts as on). The three-way NONE/ONE/ALL cycle is no longer exposed in the
  GUI.
- **The central button shows what is playing** (song, artist, position and
  length) and opens the player screen. Previous/Next are enabled only while a
  playlist session is active.
- **Main menu cut down to four destinations**: Songs, Favorites, Statistics and
  Settings. Every card states what it opens.
- **Playlist management removed from the player GUI** (browser, playlist view,
  editor, create wizard and confirm dialogs). The playlist backend, commands
  and disco integration are unchanged.
- **Search removed from the GUI**, including the anvil input flow.
- **Now Playing screen** shows one hero card, the live progress and a
  read-only queue of the active playlist; the duplicate playback summary and
  the dead lyrics card are gone.
- **Statistics trimmed to six cards** (listening time, songs played, most
  played song/artist, recent plays, live now-playing with progress and
  remaining time).
- **Settings** keeps four categories; Repeat moved to the bar and the missing
  action-bar texts were added.
- **Empty slots are truly empty** - no stained-glass pane filler anywhere.
  Icons are recognizable vanilla items with a purpose, not accent glass.
- `config.yml` drops the now-unused `gui.accent-color`, `gui.frame-material`
  and `gui.mini-player` options; the overlay gradient defaults to a warm,
  blue-free palette.

### Removed

- GUI search and its anvil prompt.
- GUI playlist browser, playlist view, editor, create wizard and confirm
  screens.
- Close, Shuffle/random song, Favorite-current and Status controls from the
  player bar.

### Fixed

- Dotted message keys that Bukkit's YAML loader silently collapsed into
  sections (losing their value), including `gui.nav.back`, `gui.settings.error`
  and `info.length`; a regression test now forbids the collision.
- Missing GUI message keys (`gui.settings.action-bar`, `gui.settings.action-bar-lore`)
  and command keys that only existed as code fallbacks (`reload.cache`,
  `list.page-last`, `help.desc.toggle`, the `toggle.*` messages).
- Statistics progress bar and recent-play lines no longer embed raw `&` color
  codes.

## [0.8.0] - 2026-12-16

### Changed

- **GUI rebuilt on one 54-slot frame**: every screen shares the same header (back, title, page band, primary verb), a 9x4 content grid, and a 9-slot transport bar.
- Settings is two levels: category cards with live value summaries, then one page per category.
- Search is a verb now: it opens the input prompt from wherever you are and shows one results list (the old hub with duplicate entries is gone).
- Playlist rows start at the first content slot; the playlist summary moved into the title lore.
- Statistics cards use a centred 3x3 block.
- Now Playing shows summary cards plus a clickable queue window around the current song.
- Empty, loading and error states share one centred layout with a standard back/retry band.
- Page size snaps to whole rows; the per-player page size (9/18/27/36) is honoured under the server cap.
- Bar Repeat/Shuffle act on the active playlist, then the open playlist, then the session.
- The bar's now-playing button opens the player screen; the status item is display-only.

### Fixed

- Duplicate entries and dead buttons in the old search hub, playlist summary card and settings section list.

## [0.7.1] - 2026-12-15

### Added

- Search card on the main menu.
- Configurable personal playlist cap: `playlists.max-per-player` in `config.yml`.
- Playlist rows start playback at the clicked song (`PlaylistAPI#startAt`).

### Changed

- The transport bar reflects context: playlist repeat/shuffle while a playlist is active, session repeat/random song otherwise.
- Unavailable transport controls render as visually disabled.
- `/music help` is available without a permission and mentions `/musicdisco`.
- `/musicdev` output is localized through `messages.yml`.
- GUI clicks play a click sound and are throttled to one action per 150 ms.
- Display-only GUI buttons (lyrics, genres) say "Coming soon".

### Fixed

- Playlist commands handle multi-word names for `add`, `rename`, `shuffle` and `repeat` (quoted names supported).
- `/music stop` during a fade could fire two stopped events.

## [0.7.0] - 2026-12-15

Includes the unreleased 4-row GUI work that followed `v0.6.1-alpha`.

### Added

- **Per-player playlists** — every player owns up to five personal playlists; server playlists stay available for disco regions.
- **Disco regions** — `/musicdisco` selects a cuboid, assigns a looping server playlist, and plays it per player inside the region.
- **Disco music toggle** in the player settings menu.
- **Evictable player-data cache** — settings, favorites and statistics are unloaded on quit and reloaded from disk on join.
- Owner-scoped playlist view (`PlaylistAPI#forPlayer`).
- GitHub Actions build workflow.

### Changed

- GUI switched to a **4-row (36-slot) layout** with a 9x2 content grid (12 cards).
- Now-playing overlay style and on/off are **per player**; new players inherit the server default.
- Item names, lore, action bars and boss bars use Adventure components; `ChatColor` is gone.
- Note panning is applied as a spatial left/right offset.
- `/music` no longer requires `tofemusic.use` at the command level; each subcommand checks its own node.
- Playlist events are always delivered on the playback owner thread.
- Paper and Folia both start the playback task after one tick.

### Fixed

- Folia thread safety: player location is read on the entity thread, GUI/anvil state is confined or concurrent, and blocking session reads on region threads were replaced with async reads.
- `/music reload` and `/musicdev reload` no longer touch the filesystem on a region thread.
- GUI page size is clamped to the 12-card grid, so every song is reachable.
- Open GUI inventories are closed and boss bars cleaned up on disable.
- Song ids containing dots are no longer truncated.
- NBS metadata strings are decoded as UTF-8.
- Stats YAML serialization moved off the playback thread.
- Playlist deletion is serialized with the other CRUD operations.
- `pause`/`resume` no longer update playlist state when the engine call fails.
- Malformed playlist entries are rejected instead of silently dropped.

### Removed

- Dead `ItemActionMap`.
- Misleading `auto-resume` and `page-size` settings rows (the persisted keys stay for compatibility).

## [0.6.0-alpha] - 2026-08-02

### Added

- **Complete UX redesign foundation (Phase 15 — GUI/UX Redesign)** — the first
  full rework of the in-game interface into a modern music-player layout, with
  the playback engine, APIs, and storage untouched:
  - **Unified 6-row (54-slot) layout** — every screen now shares one chrome:
    a header row (back / breadcrumb / page / primary / arrows), a fixed
    21-slot content grid in the middle 7 columns of rows 2–4, a dynamic
    context row (36–44), and a **permanent player bar** (45–52).
  - **Permanent transport bar on every screen** — Close, Repeat, Prev,
    Play/Pause, Next, Favorite, Shuffle, and Status are fixed in position on
    every view (including loading/empty/error/confirm states); the bar is
    enforced by the `MenuPage` builder (a page cannot be built without it).
  - **Live transport state** — the bar is refreshed in real time from
    playback events (`onStart`/`onPause`/`onResume`/`onStop`/`onFinish`),
    playlist events, and a 1 Hz global ticker; status shows the playing song
    plus live progress (`m:ss / m:ss`).
  - **Zero-flicker partial rendering** — `MenuPageDiff` + `InventoryRenderer`
    rewrite only changed slots, so live bar updates never rebuild the screen.
  - **Unified visual theme** — shared accent system (`request.accentArgb`),
    neutral frame materials, `IconRegistry` symbolic icon keys, glowing
    playing row, `▶`/`⏸`/`❤` state markers instead of lore walls.
  - **Reworked views** — Songs (search + favorites modes), Playlist browser,
    single-playlist view, Playlist editor, Create wizard, Stats, Settings
    (page-size row removed — grid is a fixed 21), Confirm, and Main.
  - **Phase 15.1 — Live refresh verification** — `LiveTransportRefreshTest`
    (13 tests) proving the refresh pipeline: per-state diff slot sets, no
    inventory reopen, page/filter/scroll preservation, and a sub-100 µs
    refresh budget that does not scale with library size.

### Changed

- `Slots` redefined for the 54-slot grid (`BAR_FIRST`–`BAR_LAST` 45–52,
  `PAGE_SIZE` 21); legacy aliases kept during migration.
- `GuiManager.tickLiveStats` → `tickLiveGui` (refreshes the bar for every open
  GUI, not just Statistics).
- `TransportContext`/`TransportBar` centralize the transport state machine.

### Fixed

- Bar refresh exceptions in the async chain were silently swallowed; the
  Phase 15.1 suite now asserts the diff decision the renderer executes.

### Added

- **The three v1.0.0 release blockers resolved** — found by the release
  stabilization audit, reproduced as failing regression tests, and fixed with
  no architectural or public-API breakage:
  - **Playlist start race** — starting a playlist whose first song matches
    the currently playing song (or manually `next`/`previous` on a single-song
    playlist) used to clear the just-started `ActivePlaylist`, because the
    engine's internal stop was treated as a foreign interruption. `start` and
    `playAt` now reuse the restart flag (the same mechanism repeat-toggle
    already used), and `onStart` consumes it so a play with no prior session
    leaves no stale suppression.
  - **Blocking GUI session reads** — the now-playing overlay ticker (main/
    global thread) and the GUI action/ticker paths called
    `MusicAPI.getSession()`, which blocks up to 5 s waiting on the playback
    owner thread. Added a non-blocking `PlaybackDispatcher.getSessionAsync`
    (via `submitAsync`) and a `MusicAPI.getSessionAsync` default; every
    GUI/overlay session read now routes through it, with continuations
    re-dispatched on the entity thread behind the existing render token.
  - **Fade vs playlist race** — `/music stop` with fade enabled only stopped
    the engine, so when the song finished inside the fade window the active
    playlist was never cleared and the delayed auto-advance started the next
    song after the player asked to stop. The delayed fade action now also
    routes through `PlaylistAPI.stop` so the playlist is always cleared with
    exactly one `onStopped` event.
  - 9 new regression tests: playlist start/advance same-song survival (4),
    non-blocking async session reads (3), and fade-stop playlist clearing (2).

- **Production hardening (Phase 14 — Stability, safety, reliability)** —
  comprehensive audit and defensive improvements across all layers: persistence
  reliability, memory leak prevention, command safety, and multi-player isolation.
  - **YAML comment safety** — `stripComment()` in all 4 YAML codecs
    (SettingsYaml, StatsYaml, FavoritesYaml, PlaylistYaml) now correctly
    ignores `#` inside quoted strings. Previously, a quoted value like
    `"Song # 5"` could be truncated on deserialization, causing parse
    failures or data loss.
  - **Config value clamping** — `maxCachedSongs` and `schedulerPeriodTicks`
    are now clamped to minimum 1 (previously accepted 0 or negative values
    which could cause broken cache or scheduler busy-spin).
  - **Playlist shuffle parsing** — `PlaylistYaml` now uses strict `parseBoolean()`
    instead of `Boolean.parseBoolean()`, rejecting invalid shuffle values with a
    clear error (previously `shuffle: maybe` silently became `false`).
  - **Stats negative-value clamping** — `PlayerStatsData.restore()` now clamps
    individual song/artist play counts to non-negative values.
  - **Favorites YAML colon parsing** — `FavoritesYaml` now uses the quote-aware
    `indexOfColonOutsideQuotes()` instead of raw `indexOf(':')`, matching the
    pattern used by all other YAML codecs.
  - **config.yml** — Added `playback.fade.*` section with documentation.
    Fixed misleading `gui.page-size` comment ("Fixed at 24" → accurate description).
  - 51 new tests: corrupted YAML recovery, missing fields, invalid values,
    negative clamping, quote safety, command input validation, session repeat
    lifecycle, multi-player settings isolation, stats persistence edge cases.

### Fixed

- **MusicCommand `repeat()` crash** — Toggling playlist repeat without
  specifying a mode value caused `IndexOutOfBoundsException`. Now has the
  same toggle-to-next-mode fallback as the `shuffle()` method.
- **MusicCommand `help()` permission bypass** — The `help` subcommand now
  correctly calls `guard()` for permission checking (previously bypassed
  the `tofemusic.use` check).
- **MusicDevCommand exception safety** — Added try/catch barrier in
  `onCommand()` to prevent raw stack traces reaching players (matching
  MusicCommand's pattern).
- **SongListFormatter last-page UX** — The `"Use /music list N for more"`
  prompt on the last page incorrectly showed `pages + 1`. Now shows a
  page-last footer without the invalid next-page suggestion. Added new
  `list.page-last` message key.
- **PlaylistRepeat.next()** — Added `next()` method for cycling through
  `NONE → ONE → ALL → NONE`, needed by the repeat toggle fix.

### Changed

- **Shutdown ordering** — `musicAPI.shutdown()` (which triggers
  `engine.stopAll()` → listener callbacks → stats save) now runs BEFORE
  store/IO executor shutdowns, preventing `RejectedExecutionException`
  on the final stats write.
- **GuiManager listener cleanup** — `GuiManager.shutdown()` now removes
  the manager from `PlaybackListener` and `PlaylistListener` registrations
  (previously only cleared the `guis` map).
- **Session repeat cleanup on quit** — `PlayerQuitListener` now calls
  `api.setRepeat(playerId, RepeatMode.NONE)` to remove the player's
  session repeat mode from the `SessionRepeat` map. Added `clear()` method
  to `SessionRepeat`.

- **Playback experience integration (Phase 13 — Fade, AutoPlayNext, Repeat, Shuffle, Now Playing)** —
  the existing per-player settings are wired into the playback pipeline. All features are implemented
  above the engine without modifying the engine core, scheduler, timing model, or thread architecture.
  - **Fade In / Fade Out** — New `FadeManager` component manages per-player audio fade state. Fade in
    ramps volume from 0→1 on song start; fade out ramps 1→0 before stop (stop is delayed after fade
    duration). Configurable via `config.yml` (`playback.fade.enabled` / `playback.fade.duration`).
    Integrated into `BukkitNotePlayer` as a multiplier on top of the existing volume setting.
    Registered as `PlaybackListener` to automatically start fade-in on `onStart` and cancel on
    `onStop`. Playlist transitions insert a silence gap between songs when fade is enabled, then the
    next song fades in.
  - **Auto Play Next** — `PlayerSettings.autoPlayNext` is now checked in `PlaylistCoordinator.onFinish()`.
    When OFF, the playlist stops after the current song ends (overrides playlist repeat). When ON
    (default when `SettingsAPI` is null), the playlist advances normally. Backward compatible.
  - **Repeat Modes** — `PlayerSettings.repeatMode` is wired into `TofeMusicApi.play()` for single-song
    playback. `NONE` uses the song's metadata loop policy; `ONE` and `ALL` loop the song indefinitely.
    Playlist-level repeat (`PlaylistRepeat`) preserves existing behavior.
  - **Shuffle** — `PlayerSettings.shuffle` is checked alongside `Playlist.isShuffle()` when creating
    an `ActivePlaylist`. Player shuffle takes effect on the next playlist start. `ActivePlaylist`
    supports deterministic tests via seeded `Random`.
  - **Now Playing Overlay** — Enhanced display: song title · artist, volume percentage, playback
    speed, and progress bar. `NowPlayingOverlay` now accepts `MusicAPI` and `SettingsAPI` to read
    runtime state from snapshots (no blocking calls, no Bukkit access outside the ticker).
    `OverlaySession` stores artist metadata alongside the song name.
  - **Config** — New `playback.fade.enabled` (bool, default `true`) and `playback.fade.duration`
    (ms, default `2000`) in `TofeMusicConfig`.
  - **Messages** — New `gui.now-playing.volume` and `gui.now-playing.speed` keys for the overlay.
  - **Zero engine impact** — No modifications to `PlaybackEngine`, `PlaybackDispatcher`,
    `PlaybackScheduler`, session lifecycle, or thread model. All features are orchestration
    above the engine: `FadeManager` adjusts volume at the `BukkitNotePlayer` level; `PlaylistCoordinator`
    checks settings before advancing; `TofeMusicApi` reads repeat mode before starting playback.
  - 16 new tests: fade in 0→1, fade out 1→0, cancel, disabled, tick cleanup, null safety,
    scheduled action, independent players, fade overwrite (×12 FadeManager); autoPlayNext OFF stops,
    autoPlayNext ON advances, shuffle activation, deterministic shuffle (×4 PlaylistCoordinator).

- **Playback controls integration (Phase 12 — Volume & Speed)** — the
  existing per-player Volume and Playback Speed settings are now wired
  into the playback pipeline. Volume applies a per-player multiplier on
  sound delivery (0% = muted, 100% = unchanged). Speed applies a
  per-player multiplier on engine advancement — a separate setting lookup
  happens every engine tick so changes take effect immediately during
  playback.
  - **Volume** — `BukkitNotePlayer` receives `SettingsAPI`; before each
    batch dispatch the player's volume setting is read and converted to a
    0.0–1.0 multiplier. At 0% volume the batch is returned early and no
    sound is produced. Per-player only; does not affect global song volume
    or other players.
  - **Speed** — `PlaybackEngine` receives `SettingsAPI`; on every
    `advance()` call the player's current speed setting is read and
    multiplied into `deltaTicks`. Pause/resume preserves speed; playlist
    transitions inherit the per-player setting. Listening statistics
    continue to count real wall-clock elapsed time (not multiplied song
    time). The engine timing architecture, scheduler, and tempo system are
    unchanged.
  - **Backward compatible** — when `SettingsAPI` is absent (null), the
    engine and note player behave exactly as before (volume 100%, speed
    1.0×).
  - 13 new tests: speed ×2.0/×0.5/×1.0 advancement, speed change mid-
    playback, pause/resume with speed, playlist transition with speed,
    volume 100%/50%/0% multiplier, volume bounds, muted detection, raw
    note volume isolation, and SettingsAPI integration.

- **Playback profiler (Phase 10 — Stage A)** — Internal diagnostics-only
  profiler in `engine/debug/` that records tick/advanceAll/collectNotes/
  dispatchBatch/playBatch sub-phase timings, scheduler dispatch delay,
  cross-thread note-delivery delay, playback drift (tempoMap vs wall clock),
  95th/99th percentile tick latencies, and per-tick note/player/batch
  counts. Zero-overhead when `debug.playback-profiler=false` (the default);
  when enabled, prints a 30-second periodic summary to the server log.
  Never exposed to players.
  - `PlaybackProfiler` — NOOP passthrough or active recording; `PlaybackMetrics`
    immutable snapshot (no Bukkit imports).
  - Config key `debug.playback-profiler: false`.
  - 17 new unit tests for enabled/disabled behaviour, percentiles, drift,
    and dispatch-delay cross-thread safety.

### Changed

- **Playback engine optimizations (Phase 10 — Stage B)**
  - `BukkitNotePlayer`: hoisted `player.getLocation()` out of the per-note
    loop (one `Location` allocation per batch instead of per note).
  - `MappedSoundCache`: memoized sound and pitch per `(instrument, key,
    pitchCents)` tuple so `Math.pow` and `MappedSound` allocation happens
    at most once per unique note signature, not per dispatched note.
  - `PlaybackEngine.advanceAll`: per-tick `HashMap` replaced by a persistent
    `pendingBatch` map that is cleared each tick (zero allocs when idle).
  - `Metrics`: `notePlayed()` per-note AtomicLong CAS replaced by
    `addNotesPlayed(long)` batch update flushed once per tick (per-note CAS
    count drops from O(notes) to O(1) per tick).
  - `PlaylistCoordinator.onStart`: background preload of the predicted next
    song (fire-and-forget `loadSong`); shares the single-flight loader
    dedup so the real track-transition request never waits for parsing.
  - New tests: `MappedSoundCacheTest` (6, cache-correctness vs SoundMapper),
    `MetricsTest` (4, batch-count accuracy).

- **In-game GUI (Phase 1 — framework and entry point)** — `/music gui`
  opens a visual music menu with the Main Menu as root and a read-only
  Settings screen. The GUI is built as a dependency-free, pure framework
  with a thin Bukkit adapter, enforcing the same architecture rules as
  the command layer: no engine imports, all Bukkit work via
  `PlatformScheduler.runOnEntity`, and zero per-player scheduling.
  - Pure menu model (`com.tofemusic.gui.menu`): `MenuPage`, `MenuAction`
    (sealed taxonomy), `MenuItem`, `Icon`, `PageState`, bounded
    `ViewStack` (max depth 12), pagination helpers, and slot layout
    constants (Back=27, primary=31, next=35).
  - Thin Bukkit adapter (`com.tofemusic.gui.render`): `InventoryRenderer`,
    `IconFactory` (material/accent mapping), `ItemActionMap`.
  - Input glue: `GuiEventListener` handles clicks, drags, inventory close,
    and player quit for GUI state cleanup.
  - Composition root: `GuiManager` (wiring, per-player state map,
    registered as `PlaybackListener`/`PlaylistListener`), `GuiController`
    (orchestration), `PlayerGui` (stack, page, render token).
  - Entry point: `/music gui` subcommand with `tofemusic.gui` permission
    (default `true`, implied by `tofemusic.admin`).
  - Config: `gui.*` section in `config.yml` (enabled, overlay-style,
    now-playing-timeout-seconds, page-size, mini-player, accent-color).
  - Messages: `gui.*` keys in `messages.yml` with code-side fallbacks.
  - 51 new tests covering ViewStack bounds, pagination clamping, nav-band
    slot placement, Main Menu permission-filtered cards, Settings read-only
    display, and IconFactory key-to-material mapping.

- **In-game GUI (Phase 2 — Main Menu completion)** — the Main Menu is now
  the fully-functional, permanent GUI root with polished navigation, state
  management, and close/ESC semantics.
  - Close and ESC now share identical semantics: both route through
    `GuiEventListener.onClose` → `GuiManager.close`, ensuring the player
    GUI state is always cleaned up properly and no "zombie" state
    survives. `GuiController.close()` no longer calls
    `player.closeInventory()` directly; instead, the close request
    triggers an inventory-close event and `GuiManager` removes the
    `PlayerGui` from its map before clearing state.
  - Back from the root (depth 1) now behaves like Close/ESC: it closes
    the inventory and cleans up through the same event path.
  - All five `PageState` values (`CONTENT`, `LOADING`, `EMPTY`, `ERROR`,
    `CONFIRM`) are validated to produce complete 36-slot pages with
    correct nav-band placements — the framework correctly handles
    loading, empty, error, and confirmation screens for future phases.
  - Navigation flow tested end-to-end with pure components: Main Menu →
    Settings → Back → Main Menu. Each step verifies slot placement
    (header at 30, breadcrumb, hints at 32, close at 31), parent/child
    relationships, navigation actions, and state transitions.
  - 33 new tests across 3 new test classes (`ViewStackNavigationTest`,
    `MenuPageStateTest`, `GuiNavigationTest`) and 5 new assertions in
    `MainMenuViewTest` (header slot, hints slot, ESC/Close equivalence,
    disabled cards null-action, single-enabled destination count).

- **In-game GUI (Phase 2 — Songs Menu)** — the Songs destination on Main
  Menu is now live: browse the library, play a song with a left click, and
  page through the whole library while keeping memory bounded.
  - `SongsView` renders the library 24 songs per page with the standard
    nav band (Back=27, ◀/page/▶=28/29/35, header=30, Close=31), a fixed
    per-menu accent, a breadcrumb header, and a right-hand context strip
    (Repeat=24, Shuffle=25, Search=26).
  - Each song row shows its name, duration (m:ss) and note count from lazy
    metadata, a deterministic music-disc icon derived from the song id, and
    a click-to-play `PlaySong` action routed through `MusicAPI`.
  - The currently playing song glows, carries a play marker, and shows a
    "Now playing" lore line; every other row renders normally.
  - All five page states are exercised: `LOADING` while the page is being
    provisioned, `CONTENT` when loaded, `EMPTY` for an empty library,
    `ERROR` with a Retry action if provisioning fails, and page clamping
    for out-of-range page requests.
  - **Lazy metadata:** `SongsView.planPage` resolves only the visible page;
    cached songs render immediately, the rest load async via
    `MusicAPI.loadSong` and the re-render is dispatched back to the entity
    thread behind the stale-render token. Off-page songs are never loaded.
  - Context-strip controls are wired as UI buttons only: Repeat and Search
    are no-op placeholders (the session repeat seam and anvil search land
    in later phases); Shuffle plays a random song from the library through
    the existing `MusicAPI`.
  - 34 new tests (`SongsViewTest`, 33) plus a Songs-card navigation test in
    `MainMenuViewTest`; the existing "only Settings enabled" assertions were
    updated because Songs is now a live destination.

- **In-game GUI (Phase 3 — Songs Search)** — the Search control on the Songs
  menu now opens an anvil prompt and filters the library in place.
  - **Anvil input** — new `gui.input` layer: the `AnvilPrompt` interface with
    a Bukkit/Folia-safe `BukkitAnvilPrompt` implementation. All inventory work
    runs through `PlatformScheduler.runOnEntity`; the prompt resolves on
    submit (clicking the anvil result) or cancel (Esc / click-outside) and
    fires exactly one callback. Pure `PromptSession` carries the outcome state
    so submit/cancel/empty-input behavior is headless-tested.
  - **Pure filter** — `com.tofemusic.gui.search.SongFilter` is a Bukkit-free
    utility that normalizes (lowercase, trimmed, `.nbs` extension ignored) and
    ranks matches: exact id, prefix, word-start, substring, with alphabetical
    tie-breaking. Search is synchronous in-memory work — no async, no polling,
    no live typing, no scheduler.
  - **Search mode reuses SongsView** — no new results view: the same Songs
    menu renders the filtered library, with a `Songs > Search: {query}`
    breadcrumb, the Search button becoming a **Clear search** action (slot 26),
    and Back (slot 27) clearing the search instead of navigating away. Empty
    results use the existing `EMPTY` page state with a search-specific message.
    Pagination, lazy metadata provisioning, and the stale-render token all work
    unchanged over the filtered page.
  - **Event guard** — `GuiEventListener` defers clicks/drags to the prompt
    while it is open and only tears down the GUI when its own inventory closes,
    so the anvil closing can never destroy the player's GUI state.
  - 38 new tests: `SongFilterTest` (17), `PromptSessionTest` (6),
    `BukkitAnvilPromptTest` (3), and 12 search-mode render tests in
    `SongsViewTest` (45 total). 332 tests total, 0 failures, 4 runtime-gated
    skips.

- **In-game GUI (Phase 4 — Favorites + Repeat seam)** — favorites are now a
  first-class, per-player feature inside the Songs menu, and the Repeat
  context control is wired to a real session-level repeat seam.
  - **Favorites system** — new `com.tofemusic.favorites` package, fully
    independent from `PlaylistAPI`: `FavoritesAPI` (add/remove/toggle/check/
    list/count), `FavoritesService`, and `FavoritesStore`. Each player's
    favorites are stored as `favorites/<uuid>.yml`, written atomically by a
    dedicated daemon I/O thread (temp file + `ATOMIC_MOVE`) with in-memory
    state as the read source of truth — the same pattern as the playlist
    store. The pure `FavoritesYaml` codec keeps the package Bukkit-free.
  - **Right-click toggles** — right-clicking any song row in the Songs menu
    flips its favorite state (`GuiEventListener` maps a right-click on a
    `PlaySong` slot to a `ToggleFavorite` action) and re-renders the page.
  - **Favorite marker** — favorite rows carry a heart marker in the display
    name and a "Favorite · right-click to remove" lore line; non-favorites
    show a right-click hint.
  - **Favorites mode** — the Favorites card on the Main Menu is now live and
    opens the Songs menu in favorites mode (`Songs > Favorites` breadcrumb,
    dedicated empty state). Only the player's favorites are listed and played;
    search and pagination keep working over the filtered set, and Shuffle
    picks from the visible songs.
  - **Repeat seam** — new `com.tofemusic.model.RepeatMode` (NONE/ONE/ALL) and
    a pure, per-player `com.tofemusic.engine.SessionRepeat` registry exposed
    through `MusicAPI.getRepeat/setRepeat/cycleRepeat`. `PlaybackEngine` and
    `SessionState` internals are untouched. The Songs Repeat control (slot 24)
    now cycles the mode (`Repeat: Off → One → All` shown on the slot) and the
    mode is applied to the next song played from the menu.
  - 46 new tests: `RepeatModeTest`, `SessionRepeatTest`,
    `FavoritesYamlTest`, `FavoritesStoreTest`, `FavoritesServiceTest`, 11
    favorites/repeat render tests in `SongsViewTest`, and updated
    Main-Menu/navigation expectations for the live Favorites destination.
    378 tests total, 0 failures, 4 runtime-gated skips.

- **Now Playing Overlay (Phase 5 — animated now-playing toast)** — a transient,
  per-player notification appears in the action bar (or boss bar) whenever
  playback state changes, with a fade-in, an animated gradient, and an automatic
  fade-out.
  - **New `com.tofemusic.gui.ux` package** — `GradientAnimator` (pure,
    Bukkit-free cyclic gradient with linear interpolation, time-based cycling,
    and wrap/repeat behavior), `OverlaySession` (pure per-player fade-in →
    hold → fade-out → expire state machine), `OverlayText` (pure per-character
    gradient colorization emitting legacy hex `&x...` codes), the
    `OverlayDisplay` sink interface, and the Bukkit `BukkitOverlayDisplay`
    adapter (action bar via `Player.sendActionBar`, boss bar with
    progress=alpha).
  - **Events** — `NowPlayingOverlay` implements `PlaybackListener` and reacts to
    song start/loop/change (show), stop/pause (clear immediately), and resume
    (re-show), without touching `PlaybackEngine`, `SessionState`, or dispatcher
    internals.
  - **Single global ticker** — `GuiTicker` registers exactly one repeating
    platform task (idempotent `start()`, so a duplicate registration is
    impossible) that advances only active overlays; no per-player tasks, no
    scheduler spam. Player updates are re-dispatched through
    `PlatformScheduler.runOnEntity` by the display adapter.
  - **Configurable** — `gui.overlay-style` (actionbar/bossbar/off) and
    `gui.now-playing-timeout-seconds` are honored, and a new
    `gui.overlay-gradient` palette (list of hex RGB colors) drives the disco
    cycle. Messages under `gui.now-playing.*` (fallback + `messages.yml`).
  - 46 new tests: `GradientAnimatorTest`, `OverlaySessionTest`,
    `NowPlayingOverlayTest`, `GuiTickerTest`, source-level
    `GuiUxArchitectureTest` (runRepeating confined to the ticker + platform
    layer, ux classes Bukkit/engine-free), and `MessagesTest` additions for
    `plainFormat`.
    424 tests total, 0 failures, 4 runtime-gated skips.

- **Playlist GUI (Phase 6)** — full in-game playlist management, following
  GUI_ARCHITECTURE §6/§7: browser, single-playlist view, a create wizard, the
  editor with an atomic commit, rename/delete/clear, and one generic confirm
  dialog for every destructive action.
  - **Playlist browser** — one row per stored playlist (name, song count,
    repeat/shuffle badges, now-playing marker), a Create primary, an empty
    state, and left-click-to-open / right-click-to-play rows. The server-wide
    cap of 5 playlists means the browser never paginates.
  - **Single-playlist view** — the playlist's songs in order (position, icon,
    name, duration/notes, glowing current track), a Repeat / Shuffle / Status
    context strip, and a nav band with page controls, a Play/Stop primary
    toggle, and Edit / Rename / Delete (Delete → confirm).
  - **Create wizard** — Playlists > Create > anvil name prompt > empty editor >
    confirm. The name is validated by the coordinator's `create()`; failures
    (blank, duplicate, limit) render the reason and return to the prompt.
  - **Playlist editor** — the paged library with an ordered selection (order of
    selection is the playlist order), selected rows glow with a checkmark and
    their selection position, a "N selected" counter, select-all / clear-all,
    and a two-phase commit: Confirm opens "Create/Overwrite 'X' with N songs?",
    and only the final confirm calls `PlaylistAPI.setSongs` — exactly once.
    Cancelling anywhere makes no API call. Editing an existing playlist
    pre-selects its current songs; edit mode also offers a "Clear playlist"
    confirm.
  - **Confirm dialog** — one reusable `ConfirmView` (CONFIRM page state)
    shared by delete, clear and editor save; Cancel (or Back) abandons the
    pending action without touching the API.
  - **Coordinator seams** — `PlaylistResult.LimitReached` (the coordinator now
    caps stored playlists at 5 and the command layer renders the reason) and
    the atomic `PlaylistAPI.setSongs(name, orderedIds)`: entries are validated
    up front and persisted exactly once, so a missing song aborts the whole
    call with no partial state.
  - **Threading** — reads go through the existing `PlaylistAPI` futures,
    persistence stays on the store's I/O thread, and every player-visible
    update is re-dispatched through `PlatformScheduler.runOnEntity`; the single
    global `GuiTicker` is untouched and no per-player tasks were added.
  - 69 new tests: coordinator limit/`setSongs` (8), headless controller flows
    for the wizard/rename/confirm/cancel (11, via a `FakePlayer` proxy and
    recording `PlaylistAPI`), `PlaylistBrowserViewTest` (13),
    `PlaylistViewTest` (14), `PlaylistEditorViewTest` (14), `ConfirmViewTest`
    (3), `CreatePlaylistViewTest` (4), source-level
    `GuiPlaylistArchitectureTest` (no engine imports, `runRepeating` confined
    to `GuiTicker`, views/menu Bukkit-free), plus `MessagesTest` and
    Main-Menu additions.
    494 tests total, 0 failures, 4 runtime-gated skips.

- **Statistics GUI (Phase 7)** — a new read-only statistics system and menu,
  following GUI_ARCHITECTURE §8. Statistics live in a dedicated
  `com.tofemusic.stats` package that is an independent data concern: the GUI
  only consumes immutable `PlayerStats` snapshots and never touches the store.
  - **`com.tofemusic.stats`** — `PlayerStats` (immutable snapshot: total
    listening time, songs played, most-played song/artist, recently played,
    first-seen, current playback info), `StatsAPI` (read-only surface),
    `PlayerStatsTracker` (a `PlaybackListener` consumer that tallies plays,
    most-played, recents, first-seen and listening time without ever calling
    the engine), and per-player persistence (`StatsStore`/`StatsYaml`) under
    `plugins/TofeMusic/stats/<uuid>.yml` on a daemon I/O thread with atomic
    temp-file writes, mirroring the favorites/playlist stores.
  - **Statistics menu** — the Statistics card on the Main Menu is now live and
    opens the `StatsView`: listening time, songs played, most played song and
    artist, current state, and playlist count, one statistic per item. The
    now-playing progress bar and countdown timer are live rows refreshed by the
    single existing global `GuiTicker` (~1 Hz) while the menu is open — no new
    scheduler and no per-player tasks. The menu is read-only by design.
  - **Threading** — the tracker consumes playback events on the owner thread and
    persists asynchronously; `PlayerGui` caches the last `StatsData` so ticks
    only recompute live playback fields; each affected player is refreshed on
    its own entity thread via `runOnEntity`; `GuiManager`'s per-player map is
    now concurrent so the global tick can iterate it safely.
  - 48 new tests: tracker event behavior (14), store round trips/atomic
    writes/malformed files (7), YAML codec (8), `StatsView` rendering (10),
    headless controller flows incl. tick refresh (4), source-level
    `GuiStatsArchitectureTest` (no gui/engine imports in stats, no Bukkit in
    stats, `runRepeating` still confined to `GuiTicker`), plus `MessagesTest`.
    544 tests total, 0 failures, 4 runtime-gated skips.

- **Settings (Phase 8)** — the Settings menu becomes the player's control
  center for all configurable playback preferences, following the same
  independent-data-concern pattern as favorites/stats/playlists: a dedicated
  `com.tofemusic.settings` package the GUI consumes only through the public
  surface.
  - **`com.tofemusic.settings`** — `PlayerSettings` (immutable snapshot:
    volume, playback speed, repeat mode, shuffle, overlay enabled, overlay
    style, auto-resume, auto-play-next, page size), `SettingKey` (the typed
    row keys), `OverlayStyle`, `SettingsAPI` (get/next/previous), a thin
    `SettingsService`, and per-player persistence (`SettingsStore`/
    `SettingsYaml`) under `plugins/TofeMusic/settings/<uuid>.yml` on a daemon
    I/O thread with atomic temp-file writes, mirroring the stats store. New
    players inherit the server-configured `gui.page-size` as their default.
  - **Settings menu** — the existing `SettingsView` is extended into the live
    preferences screen, grouped into Playback / Overlay / Player / GUI
    sections. Each row shows an icon, the current value, and a description;
    **left-click advances to the next value, right-click moves to the previous
    value** (booleans toggle either way). Volume is clamped at 0%–100% in 10%
    steps; speed cycles {0.5, 0.75, 1.0, 1.25, 1.5, 2.0}; repeat cycles
    Off→One→All; overlay style cycles ActionBar→BossBar→Off; page size cycles
    {12, 18, 24, 36}. Every change updates in-memory state immediately,
    persists asynchronously, and re-renders the menu — there is no Apply
    button.
  - **Threading** — all mutation and reads happen synchronously in memory on
    the entity thread (the store owns the snapshots and queues atomic writes);
    no `runRepeating` additions, no per-player tasks, and the settings package
    is Bukkit-free.
  - 50 new tests (net): YAML codec (14), store round trips/atomic
    writes/malformed files/default page size (7), service cycling/bounds/
    toggles/immutability/persistence (13), headless controller flows incl.
    left/right-click cycling (6), source-level `GuiSettingsArchitectureTest`
    (no gui/engine imports in settings, no Bukkit in settings, `runRepeating`
    still confined to `GuiTicker`, GUI only sees the public surface), plus a
      rewritten `SettingsViewTest` (+5, 11 total) and `MessagesTest`.
    594 tests total, 0 failures, 4 runtime-gated skips.

- **Polish, UX & Performance (Phase 9)** — a full quality pass over the GUI:
  partial inventory refreshes, per-player state cleanup, unified navigation
  rules, and consistent active-value indicators. No features, no API changes.
  - **Partial refresh** — `InventoryRenderer` now diffs the previous page
    against the next (`renderDiff`) and rewrites only the slots whose content
    actually changed. The decision logic lives in a pure, headless-friendly
    `MenuPageDiff` (diffable only for the same view, accent, and page bounds;
    otherwise a full re-render). `GuiController.renderPage` and the statistics
    ticker path both use it, so a live-stats tick or a one-row settings change
    no longer rebuilds the whole 36-slot inventory. `PlayerGui` tracks which
    inventory the current page was rendered into, so a fresh inventory (search
    re-open) always full-renders. `MenuPage.slots()` now materializes its
    ordered slot list once and reuses it, removing a per-render allocation.
  - **Memory hygiene** — `PlayerGui.reset()` drops every piece of transient
    state (view, page, inventory, search, favorites filter, playlist context,
    editor selection, pending confirmation, cached stats snapshot); the unified
    close path (`GuiController.close`) calls it so a closed session releases
    its references.
  - **Navigation consistency** — `NavigationConsistencyTest` locks the shared
    contract across every view: Back at slot 27 only when the view has a
    parent, the breadcrumb in the header slot 30 (matching the page
    breadcrumb), a primary action on every content page, all 36 slots always
    populated, the shared paging band on paged views, and the loading/empty/
    error states all keeping their navigation band.
  - **Accessibility / visual consistency** — active values are now highlighted
    in gold via a new `gui.value.highlight` key across the Settings rows, the
    Songs/Playlist repeat buttons, and the Playlist browser's repeat/shuffle
    badges. The browser's on/off badge capitalization is unified with the
    Settings menu (On/Off).
  - **Thread-safety** — `RenderTokenSafetyTest` proves stale render tokens
    block async provisioning completions (playlist show/active, browser list)
    from overwriting a newer menu; the play-failure feedback path now also
    guards on `player.isOnline()` like the success path.
  - 20 new tests across `MenuPageDiffTest`, `GuiPartialRefreshTest`,
    `RenderTokenSafetyTest`, `NavigationConsistencyTest`,
    `PlayerGuiCleanupTest`, plus new assertions in `MenuPageTest` (cached slot
    list) and `SettingsViewTest` (highlighted values).
    614 tests total, 0 failures, 4 runtime-gated skips.

### Planned

- Polished end-user README for v1.0.0.

## [0.4.2] - 2026-08-01

### Fixed

- **`/music playlist remove` now works with multi-word and quoted playlist
  names** — the parser treated the second token as the position, so a name
  containing spaces (documented as supported) was rejected with a confusing
  "invalid position" error and the song was never removed. The position is now
  read from the last token and everything before it is joined into the name,
  matching how every other playlist action resolves names.

## [0.4.1] - 2026-08-01

### Changed

- **Duplicate songs are rejected at add time** — `/music playlist add` now
  refuses a song that is already in the playlist, comparing by the same
  normalized song id used everywhere else, so `Bad Apple`, `bad apple` and
  `bad apple.nbs` all count as the same song. The operation fails with the new
  typed `PlaylistResult.DuplicateSong` and the localized
  `playlist.errors.duplicate` message, and the stored playlist is left
  untouched.

## [0.4.0] - 2026-08-01

### Added

- **Playlist system** — `/music playlist` with create, delete, rename, list,
  show, add, remove, clear, play, stop, pause, resume, next, previous, shuffle,
  repeat, and status actions. See ADR-0014.
- **Persisted playlists** — playlists are stored as YAML files under
  `plugins/TofeMusic/playlists/`, written atomically by a dedicated daemon I/O
  thread, and survive restarts and song-library reloads. Names are
  case-insensitive and slugged to safe file names.
- **Automatic advancement** — when the current song finishes, the playlist
  advances to the next song on the engine owner thread (no extra scheduler).
  Repeat modes: `none` (stop at the end), `all` (wrap to the start), `one`
  (loop the current song until changed).
- **Shuffle** — per-playlist shuffle with the current song kept anchored; toggled
  per-playlist on/off.
- **Missing-song tolerance** — playlist entries whose song files were removed
  from disk are skipped forward at runtime; the on-disk playlist is never
  modified. Unknown songs are still rejected when added.
- **`tofemusic.playlist` permission** — defaults to `true`, implied by
  `tofemusic.admin`, with permission-filtered tab completion for playlist
  actions, names, and songs.
- **Playlist API and model** — `PlaylistAPI`, sealed `PlaylistResult`,
  `PlaylistListener` (started/song-changed/stopped/error events),
  `PlaylistInfo`, and the immutable `Playlist`/`PlaylistSnapshot` model. The
  coordinator listens to engine events (onStart/onFinish/onStop/onPause/
  onResume) and owns per-player runtime cursors (`ActivePlaylist`).
- **Async engine seam** — `PlaybackOwner` (a narrow playback interface with
  async methods) extracted from `MusicAPI`; `PlaybackDispatcher` gains
  `playAsync`/`pauseAsync`/`resumeAsync`/`stopAsync` plus a deterministic
  `advance(double)` test seam.
- **Tests** — 66 new headless JUnit tests for the model, YAML persistence,
  store I/O (including atomic writes and rename-with-file-move), the full
  coordinator stack (playback through the real engine, repeat/shuffle/skip/
  interruption/finish paths), and the playlist command parser/formatter/tab
  completion. 164 tests total, 0 failures, 2 runtime-gated skips.

### Changed

- `MusicAPI` now extends `PlaybackOwner`; async playback variants are the
  engine-facing surface, and the coordinator consumes only that narrow seam.
- `PlaybackDispatcher` adds deterministic `advance(double)` for tests.

### Fixed

- Renaming a playlist now also renames its file on disk (previously only the
  in-memory mapping moved).
- YAML values containing `#` inside double quotes are preserved (comment
  stripping now respects quotes).

## [0.3.2] - 2026-08-01

### Changed

- **Polished `/music reload` output** — reload now reports a short, structured
  summary instead of a single line: the song count before and after the scan
  (with how many were added/removed, or "(unchanged)"), confirmation that the
  parsed-song cache was refreshed, and whether any playback sessions are active
  (and unaffected).
- **Cache refresh on reload** — `/music reload` now clears the parsed-song cache
  so the `songs` folder is authoritative again: edited `.nbs` files are
  re-parsed on the next load instead of resolving from a stale cache entry.
  Active playback sessions are never interrupted; they keep the songs they are
  playing.
- **Explicit reload scopes** — `/music reload` keeps its default behavior and now
  also accepts an explicit `songs` or `all` scope (`/music reload songs`,
  `/music reload all`); any other scope shows a friendly usage error. Only the
  song library is reloadable at runtime — `config.yml` and `messages.yml` are
  read at startup and require a restart.
- **Tab completion** — `/music reload <Tab>` now suggests the `songs` and `all`
  scopes (permission-filtered, like every other subcommand).
- **Help** — `/music help` now shows `reload [songs]` as the reload syntax.

### Fixed

- A song removed from the `songs` folder could still be played from the cache
  after `/music reload`; reload now drops stale cache entries so removed songs
  correctly report as unknown.

### Added

- Regression tests for reload parsing (`songs`/`all`/unknown scopes), reload
  scope tab completion, the new reload summary formatter (unchanged vs. diff,
  cache line, active-session line), reload message keys, and `SongLibrary`
  rescan behavior (cache cleared; removed songs no longer resolve). 15 new
  tests (98 total, 0 failures, 2 runtime-gated skips).

## [0.3.1] - 2026-08-01

### Fixed

- **Song names with spaces** — `/music play` (and `/music info`) now treat
  everything after the subcommand as the song name, so `Bad Apple` plays
  `bad apple` instead of failing on the first word. Optional surrounding double
  quotes are stripped (`/music play "Bad Apple"`).
- **Matching already normalized** — case, surrounding whitespace, and the `.nbs`
  extension are ignored by the library's normalization; now covered by a
  regression test.
- **Tab completion** — song names containing spaces are inserted in full, and a
  leading quote typed by the player is tolerated when completing.

## [0.3.0] - 2026-08-01

### Added

- **User-facing command surface** — `/music play|stop|pause|resume|list|info|
  reload|help` built as a thin consumer of `MusicAPI` (see ADR-0013). The engine
  is untouched.
- **Permissions** — `tofemusic.use` plus per-subcommand nodes
  (`tofemusic.play`, `tofemusic.stop`, `tofemusic.pause`, `tofemusic.resume`,
  `tofemusic.list`, `tofemusic.info`, `tofemusic.reload`) and an all-inclusive
  `tofemusic.admin`. Player-facing nodes default to `true`; `reload` and `admin`
  default to operators only. `tofemusic.dev` still gates `/musicdev`.
- **Localizable messages** — `messages.yml` with `{placeholder}` substitution,
  code-side fallbacks, and `&` color codes, so all user-facing text is editable
  without recompiling.
- **Tab completion** — permission-filtered subcommand completion plus song-name
  completion for `play`/`info`.
- **Paginated song list** — `/music list [page]`, page size configurable via
  `commands.list-page-size` (default 10).
- **Per-song info** — `/music info <song>` shows title, author, length, tempo,
  note count, loop metadata, format, and cache status.
- **Help system** — `/music help` and `/music help <command>` with a footer.
- **Friendly error handling** — invalid subcommands, unknown songs, parse
  failures, and permission denials all produce localized messages; runtime
  failures are caught and logged, never thrown to players.
- **Command test suite** — 45 new headless JUnit tests for the parser, tab
  completion, formatters, and message localization (74 total, 0 failures, 2
  runtime-gated skips).
- **Documentation** — `docs/COMMANDS.md` (command/permission/message reference)
  and ADR-0013 (user-facing command surface); README updated for v0.3.0.

## [0.2.0] - 2026-08-01

### Added

- **Core playback engine** — tempo-accurate song playback with pause, resume,
  stop, looping, and natural finish, driven by wall-clock elapsed time with a
  bounded catch-up cap.
- **Dispatcher architecture** — all mutable playback state is owned by a single
  owner thread; commands, listeners, and API consumers interact through
  `submit`/`submitAsync`, eliminating race conditions.
- **Async loading** — songs parse on a dedicated `TofeMusic-SongLoader` daemon
  thread with single-flight deduplication, so parsing never stalls a region
  thread.
- **Parser hardening** — bounded `ParserLimits` (file size, note count, layer
  count, tick count) protect against crafted or corrupt NBS files exhausting
  memory.
- **Paper/Folia platform abstraction** — scheduling goes through a
  `PlatformScheduler` seam, selected at runtime, keeping both platforms
  first-class.
- **Public API** — `MusicAPI` with sealed result types (`SongLoadResult`,
  `PlaybackStartResult`), immutable `PlaybackSession` snapshots, and
  `PlaybackListener` callbacks.
- **Regression tests** — deterministic, headless JUnit 5 suite (29 tests)
  covering engine timing, concurrency invariants, lifecycle cleanup, parser
  limits, cache behavior, and model integrity.
- **Documentation** — architecture, contributing, development guide, testing,
  roadmap, and 12 Architecture Decision Records.

### Changed

- Playback state is now exposed only as immutable snapshots; the mutable
  `SessionState` cursor is confined to the engine package.
- Notes are dispatched in per-player batches instead of per-note scheduler
  tasks.
- Song caching is bounded by an LRU strategy with observable stats.

### Fixed

- Concurrent mutation of playback sessions (race conditions) eliminated by the
  single-owner dispatcher model.
- Sessions leaking after stop/quit are reaped and removed.
- Loop metadata (loop start tick, max loop count) is now honored by the engine.
- `Song.durationSeconds()` and tempo integration correctness.
- Unbounded parsing of hostile files is now rejected via parser limits.

## [0.1.0] - 2026-06-15

### Added

- Initial plugin skeleton.
- NBS parser and song model.

<!-- Update these URLs once the remote repository URL is known. -->
[Unreleased]: https://github.com/GQS5/TofeMusic/compare/v0.6.0-alpha...HEAD
[0.6.0-alpha]: https://github.com/GQS5/TofeMusic/compare/v0.5.0...v0.6.0-alpha
[0.5.0]: https://github.com/GQS5/TofeMusic/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/GQS5/TofeMusic/compare/v0.3.2...v0.4.0
[0.3.2]: https://github.com/GQS5/TofeMusic/compare/v0.3.1...v0.3.2
[0.3.1]: https://github.com/GQS5/TofeMusic/compare/v0.3.0...v0.3.1
[0.3.0]: https://github.com/GQS5/TofeMusic/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/GQS5/TofeMusic/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/GQS5/TofeMusic/releases/tag/v0.1.0
