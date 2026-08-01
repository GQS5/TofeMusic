# TofeMusic

A format-agnostic, thread-safe music engine for Minecraft servers built on
**Paper** and **Folia**.

> **Status: pre-1.0 (v0.2.0).** This README is written for developers and early
> testers. The public, end-user facing README (install guide, user commands,
> screenshots, support flow) will arrive with **v1.0.0**.

## Current version

| Field | Value |
| --- | --- |
| Version | **v0.2.0** |
| Development status | Early development / pre-1.0 |
| Minecraft | 1.21.x (`api-version: '1.21'`) |
| Java | **21** (JDK 21 toolchain) |
| Platforms | **Paper and Folia** (`folia-supported: true`) |
| Build | Gradle 8.8 (wrapper included) |
| Tests | 29 tests, 0 failures (2 runtime-gated skips) |

## What it does today

- Plays songs (currently NBS) with tempo-accurate timing on Paper and Folia.
- A single-owner **dispatcher** architecture keeps all playback state on one
  thread — no races, no lock contention.
- Async, single-flight **song loading** so parsing never stalls a region thread.
- Hardened **parser limits** so crafted or corrupt files cannot exhaust memory.
- A clean **public API** (`MusicAPI`) with typed, sealed results and immutable
  session snapshots — the surface future integrations will build on.
- Paper/Folia support selected at runtime through a scheduling abstraction.

This is an early milestone: there are no user-facing commands yet beyond the
internal `/musicdev` dev command. Playlists, a GUI, and integrations are
planned for later phases — see [ROADMAP.md](docs/ROADMAP.md).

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

- [ARCHITECTURE.md](docs/ARCHITECTURE.md) — why the structure is the way it is
- [DEVELOPMENT_GUIDE.md](docs/DEVELOPMENT_GUIDE.md) — lifecycles, thread model, folder layout
- [TESTING.md](docs/TESTING.md) — testing strategy and coverage
- [CONTRIBUTING.md](docs/CONTRIBUTING.md) — engineering contract and invariants
- [ROADMAP.md](docs/ROADMAP.md) — planned phases toward v1.0.0
- [docs/adr/](docs/adr/) — Architecture Decision Records (12 decisions)

## License

[MIT](LICENSE) © 2026 Tofe
