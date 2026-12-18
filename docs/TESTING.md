# Testing Strategy

This document describes how TofeMusic is tested, why the layers are tested the
way they are, and the strategy for keeping the suite meaningful as the project
grows. **The guiding philosophy: every layer boundary has a pure, deterministic
test surface, and every architectural bug ships with a regression test.**

---

## 1. Philosophy

TofeMusic's architecture deliberately creates seams that make testing a
first-class activity:

- The engine depends only on `NotePlayer`, not on Bukkit. Tests inject a
  counting fake and drive `advanceAll(double)` directly — **deterministic, no
  wall-clock timing, no sleeps**.
- `SongLibrary` depends on `SongParser`, not on the NBS implementation. Tests
  inject counting/throwing fake parsers.
- Parsers consume `InputStream`. Tests generate real bytes in memory
  (`TestSongs.writeNbs`) — no fixtures on disk, no flaky reads.
- The platform is behind `PlatformScheduler`. Tests inject a `FakePlatform`.

Two hard rules:

1. **Determinism.** Timing tests must not assert on real elapsed time. They
   feed explicit `deltaSeconds` into `advanceAll` and assert on tick/note
   counts.
2. **Regression coverage for architectural bugs.** Fix a race, a leak, a
   boundary leak, or a memory-safety hole → add a test that fails on the old
   code. See §6.

---

## 2. Test Tiers

| Tier | What it covers | Where | Runtime |
| --- | --- | --- | --- |
| Unit | Engine, library, cache, parser, model, mapper logic | `src/test/java` | JUnit 5, no server |
| Unit (commands) | Command parser, tab completion, formatters, messages | `src/test/java/com/tofemusic/{command,messages}` | JUnit 5, no server |
| Integration | Composition of engine + dispatcher + fake platform | `PlaybackEngineTest.listenersFireOnPlaybackOwnerThread` | JUnit 5, no server |
| Smoke | Real plugin on a live server | `/tmp/folia-test/run_smoke.sh` (out-of-repo harness) | Real Folia JVM |
| Runtime-gated | Assertions needing `org.bukkit.Sound` | `SoundMapperTest` (skipped via `assumeTrue`) | Needs server runtime |

Current suite: **757 tests, 0 failures, 0 errors, 9 skipped** (skipped only
where no server runtime is present: the two `org.bukkit.Sound` assertions in
`SoundMapperTest`, five in `MappedSoundCacheTest`, and two in
`IconFactoryTest`, all gated via `assumeTrue`).

---

## 3. Test Layout (mirrors `src/main`)

```
src/test/java/com/tofemusic/
  core/         TofeCoreTest, CoreArchitectureTest, ModuleCommandIntegrationTest
  modules/individual/  IndividualPlaybackManagerTest, IndividualModuleIntegrationTest
  modules/group/  GroupQueueTest, RegionBoundsTest, GroupRegionSelectionTest,
                GroupRegionManagerTest, SyncRegionSessionTest,
                GroupSessionManagerTest, GroupModuleIntegrationTest
    module/     ModuleIdTest, ModuleManagerTest
    mode/       ModuleSelectionTest
    service/    ServiceRegistryTest
    storage/    StorageManagerTest
    command/    ModuleCommandRegistryTest, CommandSpecTest, CommandSyncPlanTest
    engine/     NativeMusicEngineServiceTest
  model/        InstrumentsTest, TempoMapTest, PlaylistModelTest
  parser/nbs/   NbsSongParserTest
  engine/       PlaybackEngineTest, SongLibraryTest, SongCacheTest
  engine/sound/ SoundMapperTest
  playlist/     PlaylistYamlTest, PlaylistStoreTest, PlaylistCoordinatorTest
  command/      MusicCommandParserTest, MusicTabCompleterTest,
                MusicHelpFormatterTest, SongListFormatterTest,
                SongInfoFormatterTest, PlaylistCommandParserTest,
                PlaylistFormatterTest
  messages/     MessagesTest
  gui/          GuiPartialRefreshTest, GuiPlaylistArchitectureTest,
                GuiSettingsArchitectureTest, GuiStatsArchitectureTest,
                LiveTransportRefreshTest, PlayerGuiCleanupTest,
                PlaylistGuiFlowTest, RenderTokenSafetyTest,
                SettingsGuiFlowTest, StatsGuiFlowTest
    menu/       MenuPageStateTest, MenuPageTest, PagingTest,
                TransportBarTest, ViewStackNavigationTest, ViewStackTest
    view/       ConfirmViewTest, CreatePlaylistViewTest, GuiNavigationTest,
                MainMenuViewTest, NavigationConsistencyTest,
                PlaylistBrowserViewTest, PlaylistEditorViewTest,
                PlaylistViewTest, SettingsViewTest, SongsViewTest,
                StatsViewTest (plus SongsViewTestHelper)
    render/     IconFactoryTest, MenuPageDiffTest
  test/         TestSongs (shared fakes + NBS writer)
```

Every `main` package with meaningful logic has a mirrored test package. Test
helpers that span packages live in `com.tofemusic.test`.

---

## 4. Existing Coverage by Area

### 4.1 Unit tests — engine (`PlaybackEngineTest`, 10 tests)

Driven by `advanceAll(double)` against `TestSongs.CountingNotePlayer`:

- **Timing/finish:** 10-tick song at 10 tps — advance 0.25 s → 3 notes,
  finish removes the session. (`playsNotesAtTempoAndFinishes`)
- **Pause/resume:** paused sessions advance nothing; resume continues at the
  right point. (`pauseStopsAdvancementAndResumeContinues`)
- **Infinite loop wrap:** one pass + wrap remainder. (`loopWrapsWholeSongInfinitely`)
- **Loop start tick:** intro notes 0..4 not replayed after wrap.
  (`loopHonoursLoopStartTickWithoutReplayingIntro`)
- **Max loop count:** 1 pass + N loops, then finishes and is reaped.
  (`loopHonoursMaxLoopCountThenFinishes`)
- **Catch-up cap:** a 5 s stall produces ≤ `MAX_CATCHUP_TICKS + 1` notes in one
  tick, and the song still completes. (`catchUpIsCappedToPreventBursts`)
- **Leak prevention:** stopped session is gone from the map and no ghost
  resurrects. (`stoppedSessionIsRemovedAndDoesNotLeak`)
- **CPU safety:** a paused looping session ticked 1000× plays nothing.
  (`pausedLoopingSessionDoesNotConsumeCpu`)
- **Immutability:** an old `PlaybackSession` snapshot is not mutated by later
  advancement. (`snapshotIsImmutable`)
- **Thread ownership (integration):** listeners fire on `TofeMusic-Playback`;
  a submitted tick is fully processed before a blocking read returns.
  (`listenersFireOnPlaybackOwnerThread`)

### 4.2 Unit tests — library (`SongLibraryTest`, 3 tests)

- Parsing happens off the calling thread; two concurrent loads share **one**
  parse (single-flight); result is cached. (`loadAsyncParsesOffThreadWithSingleFlight`)
- `NotFound` and `ParseFailed` are distinct outcomes. (`loadAsyncDistinguishesNotFoundFromParseFailure`)
- The blocking `load` variant runs on the calling thread by design.
  (`loadSynchronousBlockingVariantStillWorks`)

### 4.3 Unit tests — cache (`SongCacheTest`, 2 tests)

- LRU eviction of the eldest entry beyond the bound. (`evictsOldestEntry`)
- Hit/miss/hit-rate accounting. (`tracksHitsAndMisses`)

### 4.4 Unit tests — parser (`NbsSongParserTest`, 8 tests)

Real NBS v5 bytes generated in memory via `TestSongs.writeNbs`:

- Valid parse: metadata, tempo, length, layers, note count, format version.
- Loop metadata (`loop`, `maxLoopCount`, `loopStartTick`) round-trips.
- Classic v0 rejection.
- Each `ParserLimits` bound: file size, note count, layer count, tick count.
- Truncated input is rejected (EOF surfaces as `ParserException`).

### 4.5 Unit tests — model (`TempoMapTest`, 3; `InstrumentsTest`, 1)

- `TempoMap.secondsFor`: constant tempo, tempo-change integration
  (0..100 @ 20 tps + 100..200 @ 10 tps = 15 s), partial segments.
- `Song.durationSeconds()` uses the tempo map (regression for the old
  silently-wrong duration).
- `Instruments`: ids 0..15 have real names, id ≥16 falls back to "Custom".

### 4.6 Runtime-gated — sound mapping (`SoundMapperTest`, 2, both skipped offline)

`org.bukkit.Sound` cannot initialize without a server runtime, so these guard
with `assumeTrue(hasBukkitSounds())`:

- Vanilla ids 0..15 map to real, distinct sounds; custom ids fall back to harp.
- The sound table's keyset matches the display-name table (drift guard between
  `SoundMapper.INSTRUMENTS` and `Instruments.VANILLA_NAMES`).

### 4.7 Unit tests — commands and messages (45 tests)

The v0.3.0 command layer is pure where it can be, so the entire command logic
surface is tested headless — no Bukkit mocks, no server:

- **`MusicCommandParserTest`** — subcommand dispatch (case-insensitive), song
  argument capture, page-argument validation (`list 0`, `list abc` → friendly
  error), empty input → help, unknown subcommand → error, permission wiring via
  `MusicSubcommand.permission()`.
- **`MusicTabCompleterTest`** — empty/`/music` completes all permitted
  subcommands, a typed prefix filters them, songs complete for `play`/`info`,
  and permission-denied subcommands are excluded from completion.
- **`MusicHelpFormatterTest`** — full help includes every subcommand's syntax
  and description; per-command help matches the requested topic; unknown topics
  degrade to the error message.
- **`SongListFormatterTest`** — pagination with page clamping, header/footer,
  correct entries per page, empty-song-list message, and color-code stripping in
  assertions.
- **`SongInfoFormatterTest`** — title/author/length/tempo/notes/loop/format/
  cache lines, loop and no-loop variants, empty-title fallback, and duration
  formatting for whole and fractional seconds.
- **`MessagesTest`** — defaults load, `{placeholder}` substitution, missing-key
  fallback to the code-side default, unknown placeholders pass through, custom
  `messages.yml` overlays the defaults, `&` color translation, and prefix
  prepending.

### 4.8 Unit tests — playlists (66 new tests in v0.4.0)

The playlist layer (v0.4.0) is split into pure persistence tests and
end-to-end coordinator tests that run the real engine stack headless:

- **`PlaylistModelTest`** — name normalization/rejection, defensive copies,
  duplicate entries keep distinct ids, withers, snapshot clamping.
- **`PlaylistYamlTest`** — round-trip preserves everything (including entry ids
  and values with `#` inside quotes), empty playlists, rejection of blank/
  unknown/malformed content, comment and blank-line handling.
- **`PlaylistStoreTest`** — create persists and reloads, duplicate names
  rejected case-insensitively, save updates, delete removes the file, rename
  moves the key **and** the file on disk, corrupt files skipped, atomic
  temp-file writes.
- **`PlaylistCoordinatorTest`** — full-stack scenarios through the real
  `SongLibrary` + `PlaybackDispatcher` + coordinator (seeded `Random`), with
  advancement driven deterministically by `PlaybackDispatcher.advance(double)`:
  start/status, CRUD, natural finish → next song, repeat `all` wraps, `none`
  stops at the end, `one` loops forever, manual next/previous wrap, stop/pause/
  resume, missing-song skip-forward and leading-missing skip, entirely-missing
  failure, foreign-song interruption, shuffle anchor, and repeat-off restart.
- **`PlaylistCommandParserTest`** — action dispatch, multi-word playlist names,
  position validation, shuffle/repeat value validation, required-argument rules.
- **`PlaylistFormatterTest`** — renders every `PlaylistResult` branch, status,
  list, show (entry order), repeat/shuffle values, and help text.
- **`MusicTabCompleterTest`** — playlist actions, playlist names for the
  relevant actions, `on`/`off` and `none`/`all`/`one` values, song completion
  for `add`, and permission gating of playlist completion.

### 4.9 Unit tests — GUI (Phase 10 / v0.6.0)

GUI tests live under `gui/` (page machinery, state), `gui/menu/` (the
`MenuPage`/view-stack/paging model), `gui/view/` (per-view rendering and slot
contracts), and `gui/render/` (diff and icon rendering). Highlights:

- **`MenuPageTest` / `MenuPageStateTest` / `ViewStackTest` /
  `ViewStackNavigationTest` / `PagingTest`** — the 54-slot `MenuPage` model,
  state transitions, view-stack push/pop, and pagination clamping.
- **`TransportBarTest`** — the permanent player bar: fixed slot map, per-state
  glyphs, and the enforced bar construction rules.
- **`LiveTransportRefreshTest`** (13 tests, Phase 15.1) — the live-refresh
  pipeline: per-state diff slot sets (playing/paused/progress tick), no
  inventory reopen, page/filter/scroll preservation across refreshes, and a
  sub-100 µs refresh budget that does not scale with library size.
- **`*GuiFlowTest` / `*ArchitectureTest`** — Playlist/Settings/Stats flows plus
  the non-blocking-read architecture contract for each GUI.
- **`PlayerGuiCleanupTest` / `GuiPartialRefreshTest`** — session teardown and
  diff-driven partial refresh behavior.
- **`MenuPageDiffTest` / `IconFactoryTest`** — diff computation (all four
  operations) and symbolic icon rendering (2 runtime-gated, skipped offline).

---

### 4.10 Unit/integration tests - Default Music (Phase 6)

Default Music tests live under `modules/group/`:

- **`DefaultMusicResolverTest`** - assignment precedence: world over global,
  global fallback, no assignment, null world, and world identity by UUID.
- **`DefaultPlaybackSessionTest`** - sequential playback, Repeat ONE/ALL/OFF,
  missing-track reporting, all-tracks-failed termination, foreign finish
  callbacks and external engine stops.
- **`MusicTransitionCoordinatorTest`** - fade-out-then-start ordering, gate
  completion after the source is gone, superseded transitions, forced stale
  callbacks, disconnect, shutdown and region intent tracking.
- **`DefaultMusicManagerTest`** - Group integration: region entry fades the
  default out before the region starts, leaving restores it, region-to-region
  moves never restart it, regions without playlists keep it, silent regions
  suppress it, world changes re-resolve, runtime assignment/region changes,
  SYNC/ON_ENTRY coexistence, disconnect/shutdown and single-source ownership.
- **`DefaultMusicPersistenceTest`** - round-trip, world UUID identity, invalid
  references, structurally broken sections, invalid world keys kept in the
  file, failed writes rolled back and unreadable files never overwritten.
- **`DefaultMusicCommandsTest`** - `/music default` permission, assignment,
  removal, fade/repeat, inspection, completion and branch removal on disable.

### 4.11 Unit tests - GUI framework (Phase 7)

74 new tests (1035 total, 0 failures). The two pre-Phase-7 controller suites
(`GuiFlowTest`, `LiveTransportRefreshTest`) were migrated from
MusicAPI/PlaylistAPI assertions to the Individual service contract, with the
same number of tests and the same intent.

| Suite | Covers |
| --- | --- |
| `GuiInteractionPolicyTest` | Which clicks may act: every `ClickType`, out-of-window and player-inventory slots, shift-to-queue, right-click remaps. |
| `GuiSessionLifecycleTest` | Session identity, replacement disposal, dispose-once, stale-session dispatch, owner check, double-click, action latch, close, quit, shutdown, ticker cleanup, task budget. |
| `GuiAsyncSafetyTest` | Results after close, duplicate actions in flight, retired entity callbacks, stale live reads, Now Playing controls, queue removal guard, Group-mode read-only view. |
| `AdminGuiTest` | Admin permissions and revocation, module disable, region list/inspect/control/settings, delete confirmation, playlist picker, creation from the selection, Default Music global/world/fade/repeat, navigation. |
| `Phase7ArchitectureTest` | No engine/dispatcher, no legacy playback calls, no blocking waits, holder-based identity, no Group controls in player views, mutations only in the admin controller, playlist/search screens stay removed. |
| `GuiMessageCoverageTest` | A message for every Individual/Group/Default Music rejection reason, and every literal GUI key in `messages.yml`. |
| `GuiPerformanceTest` 
### 4.12 Public developer API (Phase 8)

86 new tests: 73 in the root suite (1108 total) and 13 in the `:api` project.
All 1035 earlier tests still pass. Everything runs headless, without a
server.

| Suite | Covers |
| --- | --- |
| `ApiDiscoveryTest` | API version, mode, per-service availability in Individual and Group mode, `INACTIVE_MODE` vs `MODULE_DISABLED`, stable handle identity. |
| `ApiLifecycleTest` | Registration and unregistration, module disable and re-enable, stale handles (`UNAVAILABLE` results, `ServiceUnavailableException` queries), invalidation before availability events, subscription cancellation, plugin shutdown (idempotent, `PLUGIN_DISABLED` once), listener isolation. |
| `IndividualApiAdapterTest` | Result mapping for every operation and every internal reason, argument and offline checks, stages never exceptional, read-only stages, applied values, favorites changed/unchanged/failed, immutable snapshots, progress. |
| `GroupApiAdapterTest` | Region creation and validation (`INVALID_NAME`, `INVALID_WORLD`, `INVALID_BOUNDS`), every reason mapped, success variants, queries (`regionAt`, `regionOf`, `participants`), mapped events, listener isolation and unsubscribe. |
| `DefaultMusicApiAdapterTest` | Precedence (world, global, none), settings validation and clamping, `INVALID_WORLD`, `PLAYER_OFFLINE`, every reason mapped, sources, events. |
| `ApiCallbackThreadTest` | Immediate refusals on the caller, completion on the internal thread without blocking the caller, listener and availability callback threads, concurrent use. |
| `ExternalApiGroupModuleTest` | The API over the **real** Group module and `ModuleManager`: enable, region creation (incl. real `OVERLAP`, `PLAYLIST_NOT_FOUND`), disable, reload, membership events, fan-out order. |
| `PublicApiBoundaryTest` | API imports and every public signature use JDK and API types only; data types are records/enums/interfaces; the API build has no dependencies; only the plugin bootstrap uses the bridge; the example plugin imports only the API and does not shade it. |
| `PublicApiCompatibilityTest` | The pinned v1 surface (`api-v1-signatures.txt`): no removal or change, no unpinned additions; old internal contracts (`toggleFavorite`, registry) unchanged; new defaults behave for older implementations. |
| `ApiDocumentationTest` | All seven API docs exist; every Java example imports only existing `com.tofemusic.api.v1` types. |
| `:api` `ApiVersionTest`, `PublicModelTest` | Version comparison and parsing; DTO immutability and defensive copies; result invariants; enum coverage of explicit reasons. |

The example plugin (`:example-plugin`) is compiled by every build. Runtime
testing on a Paper or Folia server with a separately built plugin is part of
final release verification. It has not been done yet.
| Slots rewritten per progress tick, tick cost against open sessions vs online players, admin list render time. Numbers are printed as `[perf]` lines. |

## 5. Concurrency Testing

Concurrency in this codebase is tested **structurally** rather than with
race-triggering stress loops, because the design serializes all mutation onto
one thread:

- **Single-owner proof:** `listenersFireOnPlaybackOwnerThread` asserts the
  owner-thread name and that a tick fully completes before a blocking read
  returns — this proves FIFO submission/execution and that listener callbacks
  are not reentrant onto caller threads.
- **Single-flight proof:** the library test asserts two concurrent `loadAsync`
  calls return the *same* `CompletableFuture` and parse exactly once.
- **Reentrancy guard:** paused-loop CPU test runs 1000 ticks to prove no
  runaway scheduling.
- **Generation guards (Default Music):** `MusicTransitionCoordinatorTest`
  drives cancelled callbacks *by force* (`runNextForced`) and asserts they
  cannot stop the newer source; rapid enter/exit tests assert the same default
  engine session survives a superseded fade. Per-player work is serialized by
  a test `TransitionScheduler`, mirroring the entity-thread rule.

**Future direction:** a dedicated stress test that hammers `play`/`pause`/
`resume`/`stop`/`getSession` from many threads through the dispatcher while the
tick runs, asserting (a) no exceptions, (b) session count converges, (c) note
order is non-decreasing per player. Because all mutation is serialized, this
should pass deterministically — which is exactly the point of the design.

---

## 6. Regression Testing Philosophy

When a bug is fixed:

1. **Write the test first** that reproduces the bug on the current code.
2. Fix the code.
3. Keep the test. It is now the guard that the architectural decision (the
   bug's root cause) is never accidentally undone.

This is why the suite contains tests like `snapshotIsImmutable`,
`pausedLoopingSessionDoesNotConsumeCpu`, and
`loadAsyncDistinguishesNotFoundFromParseFailure` — each documents a failure
mode that the architecture now makes impossible, not a feature.

**Rule (from CONTRIBUTING §2.9):** every architectural bug requires a
regression test. The test *is* the acceptance criterion for the fix.

---

## 7. Performance Testing

Current state:

- **Catch-up bound:** `catchUpIsCappedToPreventBursts` proves a stall cannot
  produce an unbounded note burst in one tick (the batching/catch-up design is
  the performance control).
- **No per-note scheduling:** structural — the engine sends one `playBatch`
  per player per tick (asserted by the `NotePlayer` interface shape and the
  counting fake counting batch sizes).
- **Load latency:** the library test asserts parse runs off-thread; the live
  smoke test measured ~150 ms for a 40,033-note song parsed on
  `TofeMusic-SongLoader` while ticks continued.

**Future benchmark strategy** (see ROADMAP Phase 7):

1. **Micro-benchmarks (JMH):** engine tick throughput with synthetic songs of
   increasing note density; `SoundMapper.map` throughput; `TempoMap` lookups.
2. **Scenario benchmarks:** N simultaneous sessions × song length, measuring
   tick latency percentiles and note-batch sizes.
3. **Load benchmarks:** parse time for a fixed corpus across `ParserLimits`
   settings; cache hit-rate curves.
4. **Memory benchmarks:** peak RSS for a fixed corpus at `cache.max-songs` 16 /
   64 / 256; assert no growth across repeated play+stop cycles (leak check).
5. **CI integration:** a `bench` gradle task that fails on throughput
   regressions > 10% vs. a committed baseline, kept out of the default build.

---

## 8. Parser Validation

The parser is the security surface, so its tests are adversarial:

- **Bounds:** each of the four `ParserLimits` dimensions has a dedicated
  rejection test (file size, notes, layers, ticks).
- **Malformed input:** classic-v0 rejection, truncated files (EOF mid-read).
- **String safety:** `NbsBinaryReader` caps string lengths (1 MiB) and rejects
  negative lengths — covered by the truncation/limits family.
- **Round-trip:** `writeNbs` produces files the parser accepts; metadata
  (including loop fields) round-trips exactly.

**Rule:** any new parser must ship equivalent adversarial coverage for *its*
bounds, version handling, and malformed-input cases.

---

## 9. Memory Safety Validation

Memory safety is enforced at the parser boundary and validated two ways:

1. **Structural:** every bounded quantity is checked at read time
   (`LimitedInputStream` byte cap, note/layer/tick counts, string length), and
   the cache is bounded (LRU). These are audited in review.
2. **Behavioral:**
   - `evictsOldestEntry` proves the cache never exceeds its bound.
   - Parser limit tests prove oversize input is rejected *before* allocation
     explodes.
   - Reaping tests prove finished/stopped sessions cannot accumulate
     (`stoppedSessionIsRemovedAndDoesNotLeak`,
     `loopHonoursMaxLoopCountThenFinishes`).

**Future:** a stress test that repeatedly loads + plays + stops many songs and
asserts `SongCache.size()` ≤ max and `activeSessionCount()` returns to 0.

---

## 10. Cache Validation

- **Bound/eviction:** LRU eviction of the eldest entry; hit/miss/hit-rate
  accounting (`SongCacheTest`).
- **Integration:** the library caches on successful parse
  (`loadAsyncParsesOffThreadWithSingleFlight` asserts `getCached` is present);
  cache hits short-circuit parsing (structural, by the `cache.get` first check).

**Future:** an integration test that loads a song, then loads again and asserts
the parse count stays at 1 (cache-hit path).

---

## 11. Loop Validation

Looping is the most stateful engine behavior and has the most dedicated tests:

- Infinite wrap: full pass + wrap remainder. (`loopWrapsWholeSongInfinitely`)
- Loop start: intro (tick < `loopStartTick`) is not replayed on repeat.
  (`loopHonoursLoopStartTickWithoutReplayingIntro`)
- Max count: session terminates after exactly N loops and is reaped.
  (`loopHonoursMaxLoopCountThenFinishes`)
- No CPU burn while paused. (`pausedLoopingSessionDoesNotConsumeCpu`)
- Parser round-trip of loop metadata feeds `LoopPolicy.fromMetadata`
  (parser test + `parsesLoopMetadata`).

---

## 12. Folia Smoke Testing

The out-of-repo harness `/tmp/folia-test/run_smoke.sh` boots a real Folia
server with the built jar and exercises:

1. Plugin enables and reports Folia mode.
2. `/musicdev play` on a large song (40k+ notes) — async parse completes while
   the tick loop keeps running.
3. `/musicdev info` / `reload` / unknown-song behavior.
4. `/music play`/`list`/`info` end-to-end (tab completion, permissions, message
   delivery on the entity thread).
5. Clean shutdown (`stop` stops sessions; disable drains the dispatcher).

This is the **final gate** before releasing a change that touches lifecycle,
scheduling, or platform code. It is manual today; automating it into CI
(Folia download + boot + assert on log) is a Phase 7/8 roadmap item.

---

## 13. Running the Tests

```bash
# Full build (compile + all tests + jar)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean build --no-daemon

# Tests only (the plugin; the API project has its own suite)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew test :api:test --no-daemon

# Reports
open build/reports/tests/test/index.html
open api/build/reports/tests/test/index.html
```

Acceptance criteria for any change:

- `clean build` green, 0 failures (9 skipped is expected and documented).
- A change to `api/` keeps `PublicApiCompatibilityTest` green: pinned
  signatures are never removed or changed in v1, and additions are pinned
  with a minor version bump (see [API_VERSIONING.md](API_VERSIONING.md)).
- New behavior has a deterministic unit test.
- Bug fixes ship with a regression test that failed before the fix.
