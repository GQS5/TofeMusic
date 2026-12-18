# Phase 7 — GUI framework, action and lifecycle contract, Folia rules

Phase 7 turns the GUI into a presentation layer over the module services. It
keeps the 0.9.0 player design: Main Menu, Songs, Favorites, Statistics,
Settings, Now Playing, and the restrained transport bar. Playlist management
and search screens stay removed. It also adds an administrator menu for Music
Disco and Default Music.

This document covers three things:

- the architecture;
- the contract every action and session follows;
- the threading rules.

For the screens themselves, see [GUI_PLAYER_GUIDE.md](GUI_PLAYER_GUIDE.md) and
[GUI_ADMIN_GUIDE.md](GUI_ADMIN_GUIDE.md).

## 1. Architecture

```
GuiEventListener ──► GuiManager ──► PlayerGuiController ──► IndividualPlaybackService
   (holder-based)       │                  │                 FavoritesAPI / StatsAPI / SettingsAPI
                        │                  └─(read only)───► DefaultMusicService / GroupPlaybackService
                        ├──────────► AdminGuiController ───► GroupPlaybackService
                        │                                    DefaultMusicService
                        │                                    GroupRegionSelection
                        └── GuiSessionRegistry ── PlayerGui (session) ── GuiHolder (InventoryHolder)
```

| Class | Role |
| --- | --- |
| `GuiManager` | Opens sessions, routes clicks, ends sessions, runs the 1 Hz live tick. Implements `GuiLauncher` (`open`, `openAdmin`). |
| `GuiSessionRegistry` | Holds one current `PlayerGui` per player. `install` disposes the session it replaces. `end(session)` removes only that exact session. |
| `PlayerGui` | The session: a unique id, its kind (`PLAYER`/`ADMIN`), owner, holder, navigation stack, render token, bar sequence, action latch and click cooldown. |
| `GuiHolder` | A custom `InventoryHolder`. It is the only way an inventory is recognised as a TofeMusic GUI; titles are never compared. |
| `GuiClickPolicy` | Decides which cancelled clicks may also run an action. |
| `GuiClick` | Maps left, right and shift clicks to the slot's action (`PlaySong` → right `ToggleFavorite`, shift `EnqueueSong`). |
| `PlayerGuiController` | All player screens. Playback goes only through `IndividualPlaybackService`. |
| `AdminGuiController` | All admin screens. Mutations go only through `GroupPlaybackService`, `DefaultMusicService` and `GroupRegionSelection`. |
| `AdminMenus`, views | Pure renderers: data in, `MenuPage` out. No Bukkit, no services. |
| `GuiServices` | Looks up module services from the core `ServiceRegistry` on every use, so a disabled module's service is never called. |
| `SongCatalog` | Song ids and metadata for the Songs screen (non-blocking loads). |
| `GuiFeedback` | Maps service results to chat messages, with one key per rejection reason. |

### What the GUI never does

- It never imports or calls `PlaybackEngine`, `PlaybackDispatcher` or `com.tofemusic.engine`.
- It never plays, stops or repeats through `MusicAPI`/`PlaylistAPI`. `MusicAPI` is used only to observe playback events and to read the song library.
- It never shows Group controls on a player screen.
- It never blocks on a future (`join`, `get`).

`Phase7ArchitectureTest` enforces all four rules.

## 2. Action contract

Every click goes through the same steps:

1. **Cancel.** `GuiEventListener` runs at `HIGHEST`. It cancels every `InventoryClickEvent` and `InventoryDragEvent` whose top inventory holder is a `GuiHolder`. This covers both inventories and every click type: shift-click, number-key swap, double-click collect, drop, creative clicks and clicks outside the window. Nothing can move into or out of a GUI.
2. **Classify.** `GuiClickPolicy.classify` returns an action click only for `LEFT`, `RIGHT`, `SHIFT_LEFT` or `SHIFT_RIGHT` on a slot of the top inventory. Every other click ends here.
3. **Validate.** `GuiManager.dispatch` checks three things:
   - the session is still the player's current one (`registry.isCurrent`);
   - the clicking player owns the session;
   - the slot holds an explicit `MenuAction`.
4. **Debounce.** `PlayerGui.acceptClick` drops clicks within 150 ms of the previous one, so a double-click runs once.
5. **Authorise.** Admin actions re-check `tofemusic.gui.admin` plus the area permission on every action. An admin who loses permission is closed out.
6. **Latch.** Service mutations take `tryBeginAction()`. A second mutation while one is pending is ignored. The latch is released on the entity thread when the result arrives, or by the scheduler's *retired* callback if the player left.
7. **Apply.** The result is sent as chat feedback. The screen re-renders only if the session was not disposed in the meantime.

Every action is a value of the sealed `MenuAction` type. A slot without an action does nothing.

## 3. Session lifecycle

| Event | Effect |
| --- | --- |
| `/music gui`, `/music admin` | A new session is installed. A previous session, of either kind, is disposed. |
| Navigation and refresh | The same session and inventory are kept. Only changed slots are written (`renderDiff`). |
| Inventory close | `registry.end(session)`. A late close of a replaced inventory does not end its replacement. |
| Player quit | `registry.endFor(player)`. |
| Player gone at tick time | The ticker ends the session. |
| Group module disabled | The next tick closes an open admin menu and explains why. Player screens switch to the managed/idle view. |
| Plugin disable | `GuiManager.shutdown()` stops listening, ends every session and closes the inventories that still show a `GuiHolder`. It is idempotent. |

`PlayerGui.dispose()` returns `true` exactly once. Disposal does the following:

- bumps the render token and the bar sequence, so every pending async result is dropped;
- clears page, view, stack, admin state and the action latch.

## 4. Refresh

- One global ticker (`GuiTicker`) calls `tickLiveGui()`, throttled to 1 Hz. It schedules one entity task per *open session*, never per online player, and the GUI creates no repeating tasks of its own.
- Playback events (`PlaybackListener`) trigger a refresh for the affected player's open player menu.
- A live read takes a new bar sequence number. A result is applied only if it is still the newest for a live session, so a slow read never overwrites a newer one.
- Now Playing and Statistics re-render their live cards. Other player screens only swap the bar. A progress tick rewrites 2 of 54 slots.
- Admin screens refresh their live data: lists, region status, selection and defaults. The playlist picker and the delete confirmation are not refreshed, so an admin's pending choice is never moved.

## 5. Folia and Paper thread rules

1. Inventory events arrive on the player's region thread on Folia and on the main thread on Paper. Inventory reads and writes happen only there.
2. Every service future is continued with `whenComplete`, then hopped back with `platform.runOnEntity(player, task, retired)`. The `retired` callback releases the action latch if the player's entity is gone.
3. Async continuations must check, before touching anything, that the session is not disposed, that the token or sequence still matches, and that the player is online.
4. Service reads used for rendering (`status`, `queue`, `regions`, `assignments`, `currentSource`) are in-memory and non-blocking. Song metadata loads asynchronously, per visible page, under the render token.
5. Shutdown scheduling is wrapped in a `try` block, because a scheduler may refuse new tasks during disable.

## 6. Group mode on the player menu

When Individual mode is off, the player menu becomes read-only for playback:

- Now Playing shows the managed source (Music Disco region or Default Music), the song, and the region's shared position where one exists.
- Pause, stop, queue, repeat, previous and next are not offered. The bar's repeat button explains that the server manages the music.
- A left-click on a song explains the same. Favorites, statistics and settings still work.

## 7. Compatibility notes

- `GuiController` (direct `MusicAPI`/`PlaylistAPI` control) was removed and replaced by `PlayerGuiController`.
- `GuiFlowTest` and `LiveTransportRefreshTest` were migrated from MusicAPI/PlaylistAPI assertions to the service contract. Their intent and test counts are unchanged.
- The bar's Previous/Next buttons are enabled by Individual history and queue state, not by an "active playlist" flag.
- `MenuAction`, `TransportContext`, `SongsData` and `ViewRequest` kept their earlier constructors as compatibility overloads.
