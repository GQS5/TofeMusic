# Contributing to TofeMusic

This document is the engineering contract for the project. **Every rule here
exists because breaking it caused a real bug, a performance regression, or a
hard-to-reason-about system.** Read [ARCHITECTURE.md](ARCHITECTURE.md) first;
it explains the *why* behind the structure.

If you are about to write code that violates a rule, stop and re-architect. Do
not "just this once" — the whole point of the architecture is that the rules
are load-bearing.

---

## 1. Getting Started

```bash
# Java 21 toolchain is required. The system `java` may be newer and will break
# Gradle; pin JAVA_HOME to a JDK 21.
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean build --no-daemon

# Run just the tests
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew test --no-daemon
```

- The build compiles against `dev.folia:folia-api` (which is a superset of
  Paper/Bukkit APIs) so Paper and Folia compatibility is enforced at compile
  time.
- The test suite is pure JUnit 5. It must pass with **zero failures** before a
  merge. Skipped tests (via `assumeTrue`) are reserved for assertions that
  require a live server runtime, e.g. `org.bukkit.Sound` enum initialization.
- Do not change the toolchain version without a documented, tested reason.

---

## 2. The Invariants

These are non-negotiable. Violations are reject-at-review.

### 2.1 Never access `SessionState` outside the engine

`SessionState` is package-private **on purpose**. It is the mutable playback
cursor (position, per-layer pointers, state, loops fired).

**Why:** If anything outside the engine reads or mutates it, the single-owner
invariant is dead and the races it eliminated come back. The only view external
code may hold is an immutable `PlaybackSession` snapshot.

**Sanity check:** the class has `final class` (package-private) and its
mutators are only called from `PlaybackEngine` on the owner thread.

### 2.2 Never bypass `PlaybackDispatcher`

All engine mutations (`play`, `pause`, `resume`, `stop`, `stopAll`) and reads
must go through `PlaybackDispatcher.submit`/`submitAsync`. Do not call engine
methods from a command, a listener, or an API consumer.

**Why:** The dispatcher is the single owner thread. Calling the engine directly
from a region thread races the tick loop and reintroduces the exact corruption
this design removes.

**Sanity check:** `PlaybackEngine`'s mutating methods are package-private and
only `PlaybackDispatcher` is public. If you find yourself importing
`PlaybackEngine` outside the `engine` package, you are doing it wrong.

### 2.3 Never expose engine internals through the public API

`MusicAPI` must not leak `SongLibrary`, `SongCache`, `PlaybackEngine`,
`SessionState`, or any mutable object.

**Why:** The public API is the contract third parties and the GUI will build
against. Exposing internals couples them to the implementation, defeats
encapsulation, and forces breaking changes whenever the engine evolves.

**Sanity check:** new API methods return only `model` types, `api` types,
`Optional`, collections of value types, or `CompletableFuture`s of those.

### 2.4 Never let commands modify engine state directly

Commands may only call `MusicAPI`. No command may hold a reference to the
engine or call `play()` on a `NotePlayer`.

**Why:** Commands run on region/main threads. Direct engine access is a
thread-safety violation, and direct sound access would bypass the batching and
thread-handoff guarantees.

**Sanity check:** `MusicDevCommand`'s only collaborators are `MusicAPI` and
`PlatformScheduler` (for async message delivery).

### 2.5 Never let parser classes play sounds

Parsers parse. They never call `NotePlayer`, never schedule, never touch
sessions.

**Why:** Parsers run on the loader thread. Emitting sounds from there violates
Folia region ownership and would couple parsing to the real-time playback path,
reintroducing jitter and removing the ability to run parsers headlessly.

**Sanity check:** `parser.*` imports only `model`, `parser`, and `java.*`.

### 2.6 Never add Bukkit code into the `model` package

`com.tofemusic.model` must be free of any `org.bukkit.*` import and of any
threading primitive beyond basic value types.

**Why:** The model is the leaf of the dependency graph. It is what makes the
engine unit-testable in pure JUnit and what allows new formats and sound
backends to plug in. Any Bukkit import rips that open.

**Sanity check:** `model` types are records/value objects. If a model type needs
a `Map`, a `List`, or an enum, it uses the standard library.

### 2.7 Never create one scheduler task per player

**Why:** On Folia, scheduling is per-region/per-entity and each task has cost
and ordering implications. A per-player task storm degrades the whole server.
The engine works from exactly one repeating task and coalesces pending ticks
with `tickPending`. See `PlaybackDispatcher.submitTick`.

**Sanity check:** the only `runRepeating` call in the codebase is in
`PlaybackScheduler.start()`.

### 2.8 Never create one scheduler task per song

**Why:** Same reasoning as above, but even worse: a song library can contain
thousands of songs. Per-song tasks make cost scale with data instead of with
active sessions.

**Sanity check:** scheduling cost must be O(active players), and even that is
mostly "run the batch on their entity thread" — never O(songs).

### 2.9 Every architectural bug requires a regression test

If a change fixes a concurrency, lifecycle, memory-safety, or boundary bug, it
**must** ship with a test that fails on the old code and passes on the new.

**Why:** These are the bugs that silently corrupt servers. The test suite is
the only thing standing between the architecture and its accidental demolition.

**Examples to mimic:** `pausedLoopingSessionDoesNotConsumeCpu`,
`catchUpIsCappedToPreventBursts`, `stoppedSessionIsRemovedAndDoesNotLeak`,
`snapshotIsImmutable`.

### 2.10 Every new parser must implement `SongParser`

**Why:** `SongParser` is the format seam. Implementing it is what guarantees
the parser is off-thread-safe, bounded by `ParserLimits`, and usable by
`SongLibrary`'s registry. Anything else would duplicate the pipeline.

### 2.11 Every new playback format must convert into `Song`

**Why:** The engine, cache, API, and UI only understand `Song`. If a new format
produces anything else, it is a parallel universe that will not work with
listeners, snapshots, looping, or the cache.

### 2.12 Every new feature must preserve Paper and Folia compatibility

All scheduling goes through `PlatformScheduler`. No direct
`Bukkit.getScheduler()` or entity-manipulation on arbitrary threads.

**Why:** `folia-supported: true` is a published promise. A feature that only
works on Paper is a release-blocking regression.

**Sanity check:** build compiles against folia-api; new scheduled work uses
`platform.runOnEntity`/`runOnMain`/`runRepeating`.

### 2.13 Never let sequencing touch the engine directly

Playlist/queue sequencing lives in `com.tofemusic.playlist` and consumes only
the `PlaybackOwner` seam (async `playAsync`/`pauseAsync`/`resumeAsync`/
`stopAsync`, `loadSong`, `getSession`). It must never call
`PlaybackEngine`/`SessionState`/`SongLibrary` directly, and never call a
blocking `submit` from an owner-thread callback (e.g. `onFinish`).

**Why:** sequencing is deliberately layered *above* the session engine
(ADR-0014); the engine keeps seeing one `Song` at a time and the single-owner
thread stays deadlock-free. Blocking on the owner thread would re-introduce the
races the dispatcher exists to eliminate.

**Sanity check:** the coordinator imports only `api`, `model`, and `java.*`;
advancement is driven by `onFinish` on the owner thread via `playAsync`.

---

## 3. Code Standards

- **Style:** follow the existing code. Tabs? Spaces? — match surrounding files.
  4-space indent, JavaDoc on public API, no trailing whitespace. Keep files
  focused (one responsibility).
- **No dead code:** if a symbol is unused, remove it. The codebase was
  deliberately purged of dead/lying helpers.
- **Records for immutable data:** the model is records; use them for new value
  types. Defensive `List.copyOf` where the record holds collections.
- **Sealed types for result unions:** extend the existing `sealed interface`
  pattern (`SongLoadResult`, `PlaybackStartResult`) rather than inventing ad-hoc
  `Optional`/null conventions.
- **Logging:** use the provided `Logger` (`getLogger()` in the plugin, injected
  elsewhere). No `System.out`. Errors that are expected outcomes (e.g. a parse
  failure) are `Level.WARNING`; unexpected exceptions that could corrupt state
  are `Level.SEVERE`.
- **No new dependencies without discussion:** prefer the JDK. If a library is
  needed, it must be compatible with the Paper/Folia runtime and must not
  require shading changes that risk classloader issues.
- **Threads:** new threads must be named, daemon, and single-purpose, created
  through the same factory patterns as `TofeMusic-Playback` and
  `TofeMusic-SongLoader`.
- **Public API needs JavaDoc** explaining threading behavior (blocking vs
  async) and return-value semantics.

---

## 4. Testing Expectations

- Every behavioral change ships with tests (see [TESTING.md](TESTING.md)).
- Tests live in `src/test/java/com/tofemusic/...` mirroring the main packages.
- Prefer pure unit tests with fakes (`TestSongs.FakePlatform`,
  `TestSongs.CountingNotePlayer`, fake `SongParser`) over live-server tests.
- Use `assumeTrue` only for runtime-dependent assertions (e.g. `Sound` enum);
  a skipped test must be rare and documented.
- Do not weaken or delete a test because it is "annoying". If a test is wrong,
  fix the test with a written justification.

---

## 5. Review Checklist

Before proposing a merge, self-review:

- [ ] `./gradlew clean build` is green with zero failures.
- [ ] No invariant from §2 is violated (scan your imports and collaborators).
- [ ] Sequencing code touches the engine only through the `PlaybackOwner` seam.
- [ ] No new `runRepeating` call, no new threads without the named-daemon pattern.
- [ ] No `org.bukkit.*` import in `model` or `parser`.
- [ ] No direct engine access from `command`/`listener`/`api` consumers.
- [ ] All failure paths return typed results, not nulls/empty `Optional`s.
- [ ] Any new mutable state has exactly one owner thread and no leaked references.
- [ ] Any untrusted input is bounded by `ParserLimits` or an equivalent cap.
- [ ] Paper and Folia both compile and (for scheduled work) both are honored.
- [ ] Documentation (this repo's `*.md`) updated if the change affects
      architecture, lifecycle, or public API.
