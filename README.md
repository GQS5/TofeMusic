# TofeMusic

A format-agnostic, thread-safe music engine for Minecraft servers built on
**Paper** and **Folia**.

> **Status: v0.9.1-rc.1 — release candidate (Phase 9 remediation). Automated verification passed; live Paper/Folia verification is still required before release.**

## Current version

| Field | Value |
| --- | --- |
| Version | **v0.9.1-rc.1** (release candidate) |
| Development status | Release candidate; pending live Paper and Folia verification |
| Minecraft | 1.21.x (`api-version: '1.21'`) |
| Java | **21** (JDK 21 toolchain) |
| Platforms | **Paper and Folia** (`folia-supported: true`) |
| Build | Gradle 8.8 (wrapper included) |
| Tests | JUnit 5 suite in `src/test` |

## What it does today

- Plays songs (currently NBS) with tempo-accurate timing on Paper and Folia.
- A **modular core** owns storage, services, commands and the lifecycle: music
  modes (Individual / Group) are modules and exactly one is active at a time.
- A single-owner **dispatcher** architecture keeps all playback state on one
  thread — no races, no lock contention.
- Async, single-flight **song loading** so parsing never stalls a region thread.
- Hardened **parser limits** so crafted or corrupt files cannot exhaust memory.
- A stable **developer API** (`com.tofemusic.api.v1`, Phase 8) for other
  plugins. It is a JDK-only artifact, discovered through Bukkit's
  `ServicesManager`, with Individual, Group and Default Music services,
  explicit result types, UUID-based calls and stale-proof handles. See
  [docs/API.md](docs/API.md).
- Paper/Folia support selected at runtime through a scheduling abstraction.
- A complete **player command surface** (`/music`) with permissions, tab
  completion, and fully localizable messages (`messages.yml`).
- A **playlist system** (`/music playlist`) with repeat, shuffle,
  persisted YAML playlists, and automatic song advancement.
- **Fade in/out** with configurable duration and silence gaps between songs.
- **Auto-play-next** toggle per player; when off the playlist stops after
  each song instead of advancing.
- **Shuffle toggle** for randomized playlist order.
- **Repeat modes** — NONE / ONE (loop current song) / ALL (loop playlist).
- **Now Playing overlay** — configurable boss-bar or action-bar display.
- **GUI** (`/music gui`) — interactive inventory music browser for songs,
  favorites, now playing, statistics, settings and favoriting. Playlist
  management stays in the command layer (`/music playlist`).
- **Admin GUI** (`/music admin`) - manage Music Disco regions (inspect, start/stop,
  next/previous, assign playlist, mode, repeat, silent, delete with
  confirmation, create from the selection) and Default Music (global and
  per-world playlists, fade, repeat) without commands. Group mode only.
- **Music Disco** (`/music disco`) — cuboid regions that play an assigned
  playlist when players enter, with a shared (SYNC) or per-player (ON_ENTRY)
  timeline. Region administration is permission-guarded; players just hear it.
- **Default Music** (`/music default`) — a continuous ambient soundtrack
  outside regions with per-world overrides and a global fallback. Region music
  always wins; silent regions suppress everything. Transitions are sequential
  fades (the engine has one source per player).
- **Unified 54-slot layout** — every screen shares one chrome: a header row
  (back, title, page band, primary verb), a 9x4 content grid, and a
  **four-control centred transport bar** (Repeat, Previous, Now Playing, Next)
  that never moves between screens. Empty slots stay empty: no glass filler.
- **Live transport state** — the bar is refreshed in real time from playback
  and playlist events plus a 1 Hz ticker, so repeat, the current song, artist
  and progress always reflect reality.
- **Zero-flicker partial rendering** — `MenuPageDiff` rewrites only the slots
  whose content changed (typically just the bar), so live updates never
  rebuild the whole screen.
- **Non-blocking GUI reads** — every GUI/overlay session read goes through
  `MusicAPI.getSessionAsync` (`PlaybackDispatcher.submitAsync`), so rendering
  never blocks the main/global thread waiting on the playback owner thread.
- **Per-player settings** persisted to YAML — volume, playback speed, shuffle,
  overlay style, and playback toggles; repeat is a single on/off toggle in the
  player bar.
- **Favorites system** — bookmark songs across sessions with persisted YAML store.
- **Playback stats** — per-player song and artist play counts persisted to YAML.
- **Production-hardened** — 11 bugs fixed across persistence, memory, command
  safety, and configuration, plus the three v1.0.0 release blockers resolved
  with regression tests: the playlist start race, blocking GUI session reads,
  and the fade-vs-playlist stop race.

## Quick start (server owners)

1. Drop the `TofeMusic-0.9.1-rc.1.jar` into your `plugins` folder.
2. Start the server once, then put `.nbs` files into `plugins/TofeMusic/songs/`.
3. Run `/music reload` (or restart), then `/music list`.
4. Use `/music play <song>` to play. Everything else is in `/music help`.
5. Open the GUI with `/music gui` for a friendlier experience.

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/music play <song>` | Play a song | `tofemusic.play` |
| `/music stop` | Stop the current song | `tofemusic.stop` |
| `/music pause` | Pause the current song | `tofemusic.pause` |
| `/music resume` | Resume the paused song | `tofemusic.resume` |
| `/music list [page]` | List available songs (paginated) | `tofemusic.list` |
| `/music info <song>` | Show song details | `tofemusic.info` |
| `/music reload [songs]` | Reload songs from disk (with summary) | `tofemusic.reload` |
| `/music gui` | Open the interactive music GUI | `tofemusic.gui` |
| `/music admin` | Open the Music Disco / Default Music admin GUI (Group mode) | `tofemusic.gui.admin` |
| `/music playlist <action>` | Create, manage, and play playlists | `tofemusic.playlist` |
| `/music default <action>` | Manage the ambient default soundtrack (Group mode) | `tofemusic.default` |
| `/music help [command]` | Show command help | `tofemusic.use` |

All player commands default to `true` for everyone; `tofemusic.reload` defaults
to operators only. `tofemusic.admin` implies every node. See
[`docs/COMMANDS.md`](docs/COMMANDS.md) for full permission and message
documentation. Use `/music playlist help` for the full playlist action list
(create, delete, rename, list, show, add, remove, clear, play, stop, pause,
resume, next, previous, shuffle, repeat, status).

## Requirements

- Java 21 (JDK, not just JRE). **Important:** use a JDK 21; newer JDKs
  (e.g. Java 26) can break Gradle.
- A Paper or Folia server for Minecraft 1.21.x.

## Building from source

```bash
# Pin JAVA_HOME to a JDK 21 (the system java may be too new for Gradle)
JAVA_HOME=/path/to/jdk-21 ./gradlew clean build --no-daemon
```

The resulting plugin jar is written to `build/libs/`. The public API jar
(`TofeMusic-API-1.0.0.jar`, plus `-sources` and `-javadoc`) is written to
`api/build/libs/`. `./gradlew :api:publishToMavenLocal` installs
`com.tofemusic:tofemusic-api:1.0.0` in your local Maven repository. The
build also compiles the example integration in `examples/example-plugin`.

## Running tests

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew test --no-daemon
```

The test suite is pure JUnit 5 and runs headless — no server needed. It must
pass with zero failures. A few tests are skipped in headless/CI environments
via `assumeTrue` because they need a live `org.bukkit.Sound` runtime or
other server-side conditions.

## Architecture in brief

```
┌─────────────┐  MusicAPI (public contract)      ┌──────────────┐
│  Commands   │──────────────────────────────────▶│ SongLibrary  │
│  Listeners  │  submit() / submitAsync()         │ (async load) │
└──────┬──────┘                                  └──────┬───────┘
       ▼                                               ▼
┌─────────────┐  owns  ┌──────────────┐            ┌──────────────┐
│ Dispatcher  │────────▶│ PlaybackEngine│──────────▶│   NotePlayer  │
│ (owner thread)│        │ (SessionState)│  batch    │  (per-player) │
└─────────────┘         └──────────────┘            └──────────────┘
```

Everything mutable lives on the dispatcher's single owner thread; the rest of
the plugin only ever sees immutable `PlaybackSession` snapshots.

See [docs/README.md](docs/README.md) for the full documentation index, or jump
straight to [ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Documentation

- [COMMANDS.md](docs/COMMANDS.md) — full command, permission, and message reference
- [API.md](docs/API.md) - the developer API for other plugins (Phase 8): [Individual](docs/API_INDIVIDUAL.md), [Group](docs/API_GROUP.md), [Default Music](docs/API_DEFAULT_MUSIC.md), [threads](docs/API_THREAD_SAFETY.md), [versioning](docs/API_VERSIONING.md), [setup](docs/EXTERNAL_PLUGIN_SETUP.md)
- [ARCHITECTURE.md](docs/ARCHITECTURE.md) — why the structure is the way it is
- [GUI_ARCHITECTURE.md](docs/GUI_ARCHITECTURE.md) — the in-game GUI design and its integration contract
- [PHASE7_GUI.md](docs/PHASE7_GUI.md) - the GUI framework, action and lifecycle contract, Folia rules (Phase 7)
- [GUI_PLAYER_GUIDE.md](docs/GUI_PLAYER_GUIDE.md) and [GUI_ADMIN_GUIDE.md](docs/GUI_ADMIN_GUIDE.md) - how to use the player and admin menus
- [MODULES.md](docs/MODULES.md) — the modular core: lifecycle, failure policy, storage and how to write a module
- [PHASE15_GUI_REDESIGN.md](docs/PHASE15_GUI_REDESIGN.md) — the v0.6.0 6-row layout / permanent transport bar design
- [PHASE16_PLAYBACK_EXPERIENCE.md](docs/PHASE16_PLAYBACK_EXPERIENCE.md) — the planned queue + Now Playing design (Phase 16)
- [DEVELOPMENT_GUIDE.md](docs/DEVELOPMENT_GUIDE.md) — lifecycles, thread model, folder layout
- [TESTING.md](docs/TESTING.md) — testing strategy and coverage
- [CONTRIBUTING.md](docs/CONTRIBUTING.md) — engineering contract and invariants
- [ROADMAP.md](docs/ROADMAP.md) — planned phases toward v1.0.0
- [docs/adr/](docs/adr/) — Architecture Decision Records (16 decisions)

## License

[VackSTUDIO Commercial Software License](LICENSE) © 2026 VackSTUDIO. All Rights Reserved.
