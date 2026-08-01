# TofeMusic

A format-agnostic, thread-safe music engine for Minecraft servers built on
**Paper** and **Folia**.

> **Status: v0.4.0.** Install the plugin, drop `.nbs` files into the `songs`
> folder, and use `/music` — no configuration or source code needed.

## Current version

| Field | Value |
| --- | --- |
| Version | **v0.4.0** |
| Development status | First user-facing release |
| Minecraft | 1.21.x (`api-version: '1.21'`) |
| Java | **21** (JDK 21 toolchain) |
| Platforms | **Paper and Folia** (`folia-supported: true`) |
| Build | Gradle 8.8 (wrapper included) |
| Tests | 164 tests, 0 failures (2 runtime-gated skips) |

## What it does today

- Plays songs (currently NBS) with tempo-accurate timing on Paper and Folia.
- A single-owner **dispatcher** architecture keeps all playback state on one
  thread — no races, no lock contention.
- Async, single-flight **song loading** so parsing never stalls a region thread.
- Hardened **parser limits** so crafted or corrupt files cannot exhaust memory.
- A clean **public API** (`MusicAPI`) with typed, sealed results and immutable
  session snapshots — the surface future integrations will build on.
- Paper/Folia support selected at runtime through a scheduling abstraction.
- A complete **player command surface** (`/music`) with permissions, tab
  completion, and fully localizable messages (`messages.yml`).
- A **playlist system** (`/music playlist`) with repeat (none/all/one), shuffle,
  persisted YAML playlists, and automatic song advancement.

## Quick start (server owners)

1. Drop the `TofeMusic-0.4.0.jar` into your `plugins` folder.
2. Start the server once, then put `.nbs` files into `plugins/TofeMusic/songs/`.
3. Run `/music reload` (or restart), then `/music list`.
4. Use `/music play <song>` to play. Everything else is in `/music help`.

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
| `/music playlist <action>` | Create, manage, and play playlists | `tofemusic.playlist` |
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

The resulting plugin jar is written to `build/libs/`.

## Running tests

```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew test --no-daemon
```

The test suite is pure JUnit 5 and runs headless — no server needed. It must
pass with zero failures. Two tests in `SoundMapperTest` are skipped in
headless/CI environments via `assumeTrue` because they need a live
`org.bukkit.Sound` runtime.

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
- [ARCHITECTURE.md](docs/ARCHITECTURE.md) — why the structure is the way it is
- [DEVELOPMENT_GUIDE.md](docs/DEVELOPMENT_GUIDE.md) — lifecycles, thread model, folder layout
- [TESTING.md](docs/TESTING.md) — testing strategy and coverage
- [CONTRIBUTING.md](docs/CONTRIBUTING.md) — engineering contract and invariants
- [ROADMAP.md](docs/ROADMAP.md) — planned phases toward v1.0.0
- [docs/adr/](docs/adr/) — Architecture Decision Records (14 decisions)

## License

[MIT](LICENSE) © 2026 Tofe
