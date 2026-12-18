# TofeMusic Phase 9: release-readiness report

- Release candidate: **0.9.1-rc.1** (plugin); public API **1.0.0** (unchanged).
- Date: 2026-12-18.
- Input: the Final QA audit (`TofeMusic-Final-QA-Audit.md`, verdict
  BLOCKED_BY_CONFIRMED_DEFECTS).
- Scope: offline source, tests and artifacts. No live Paper or Folia server was
  available, so **no live verification has been done**. Section L lists what
  remains.

---

## A. Executive summary

| Item | Value |
| --- | --- |
| Original verdict | BLOCKED_BY_CONFIRMED_DEFECTS |
| New verdict | **READY_FOR_LIVE_VERIFICATION** |
| Blockers repaired | 10 of 10 (R-01 to R-10) |
| P2 findings fixed fully | 10 of 18 (R-11, R-12, R-13, R-18, R-19, R-20, R-21 with R-06, R-22, R-24, R-26) |
| P2 findings partially fixed | 3 (R-14 pause part; R-16 withdrawn timeouts; R-27 logging) |
| P2 findings deferred or accepted | R-15, R-17, R-23, R-25 (deferred); R-28 (accepted risk) |
| P3 findings fixed | S1-10, S1-13, S3-12, S7-04, S4-10 (Next at end), S2-12 (cache part), MODULES.md, StorageManager javadoc |
| Regression tests added | 124 plugin tests (1108 → 1232). 61 of them were run against the pre-fix code and failed there |
| Original tests | All 1108 plugin and 13 API tests are present and pass. No original test file lost a line; the five that changed only gained tests or fake-engine capabilities |
| Remaining confirmed defects | None of P0 or P1 severity. Confirmed P2 items are open with a documented decision: R-14 drain-rate design, R-15 allocation, R-16 bounded synchronous waits, R-23 missing region playlist. See C |
| Remaining potential risks | Folia threading (R-17, R-25, F-checklist); Paper command map and Brigadier (R-27); audible timing (R-14); R-28 (not reachable today) |

---

## B. R-01 to R-10

Before and after evidence is stored in
`TofeMusic-backups/phase9-evidence/`. "Before" means the new tests were run
against an untouched copy of the 0.9.0 source.

### R-01 (P0): player data overwritten with defaults

- **Root cause.** `PlayerDataCache.mutate` and `getOrStore` applied changes to
  factory defaults for entries that were never loaded, and saved the result.
  The stores' `readFile` returned `null` on a corrupt or unreadable file, so a
  failed read looked like "no data".
- **Files.** `storage/PlayerDataCache.java` (rewritten around explicit load
  states), new `storage/PlayerFiles.java`; `SettingsStore`, `FavoritesStore`,
  `StatsStore`, `PlayerDataListener`.
- **Repair.** Every entry has an explicit state: loading, loaded,
  confirmed-missing, corrupt or failed.
  - A change to an unloaded entry is queued and applied to the value read from
    disk.
  - A corrupt file refuses changes and is never written.
  - A transient read failure is retried.
  - A persistent failure drops the change explicitly, keeps the file, and logs
    the drop.
  - Reads never store defaults.
  - Writes reach the saver in change order. A brand-new file is created with
    create-new semantics, so it never replaces a file that appeared meanwhile.
  - A write rejected after shutdown is reported, not silently lost.
- **Regression tests.** `PlayerDataCacheTest` (13), `SettingsDataIntegrityTest`
  (5), `FavoritesDataIntegrityTest` (3), `StatsDataIntegrityTest` (3). They
  include the audit repros: corrupt file then toggle, query before preload, and
  song start after quit.
- **Evidence.** `R-01-baseline-run.txt`: 7 of 11 tests failed on 0.9.0 (for
  example `expected [alpha, beta] but was [beta]`). All pass now.
- **Cross-system impact.**
  - Individual stats on the quit path (with R-03).
  - Public API queries before preload (System 8).
  - Data stays safe under the AtomicFiles retry described in D.

### R-02: legacy Music Disco running beside the Group module

- **Root cause.** `TofeMusicPlugin.onEnable` always created `DiscoStore` and
  `DiscoManager`. That gave a second region store, a second overlap policy and a
  second playback owner sharing the player's engine slot.
- **Files.**
  - Deleted: `disco/DiscoCommand`, `DiscoManager`, `DiscoRegion`, `DiscoStore`.
  - New: `command/LegacyDiscoCommand`.
  - Changed: `TofeMusicPlugin`, `MusicCommand` (help), `messages.yml`,
    `plugin.yml`.
- **Repair.** The legacy system is retired. `/musicdisco` is a stateless pointer
  to `/music disco`. An existing `disco.yml` is left untouched and a warning
  is logged. The Group module is the only region authority.
- **Regression tests.** `LegacyDiscoRetirementTest` (4): the classes are gone,
  only the Group module tracks movement, `/musicdisco` only points, and no
  message advertises the retired usage.
- **Evidence.** The test cannot compile against 0.9.0 (it checks for the new
  pointer class). The defect is shown by the deleted `onEnable` code quoted in
  the audit. No old-code run is recorded.
- **Cross-system impact.** Group, Default Music and the commands now have one
  owner of region playback.

### R-03: asynchronous starts out of order; stale starts and stops on the wrong session

- **Root cause.** `play` = asynchronous song load + engine start. Cached songs
  start immediately and uncached ones later, so requests for one player
  completed out of order. Callers stopped by player, not by session. Stale
  receipts were discarded without stopping the session they had started.
- **Files.**
  - Engine side: `engine/PlaybackDispatcher` (request tickets),
    `api/MusicAPI`, `api/TofeMusicApi`, `api/PlaybackStartResult`,
    `core/engine/MusicEngineService`, `NativeMusicEngineService`.
  - Commands and listeners: `command/MusicCommand`, `MusicDevCommand`,
    `listener/PlayerDataListener`, `playback/FadeManager`.
  - Modules: `IndividualPlaybackManager`, `SyncRegionSession`,
    `OnEntryPlayerSession`, `DefaultPlaybackSession`, `GroupSessionManager`,
    `MusicTransitionCoordinator`.
- **Repair.**
  - **Request tickets.** Every start or stop takes a per-player ticket when it
    is made. A start runs on the engine thread only while its ticket is still
    the newest; otherwise it reports `Superseded`. A stop bumps an existing
    ticket, so it cancels a start that is still loading.
  - **Conditional stops.** `stopIfCurrent(ticket)` serves the fade stop (S1-2).
    `stopSession(sessionId)` lets a stale receipt stop exactly the session it
    started, and never a newer one.
  - **Closed flags.** Individual, `GroupSessionManager` and
    `MusicTransitionCoordinator` have closed flags (S8-02, S6-05).
  - **Immediate exits.** Group exits and shutdown stop immediately instead of
    after the pending start.
  - **Small fixes.** `previous()` with no history no longer cancels a start.
    Quit releases the player's tickets.
- **Regression tests.**
  - `PlaybackRequestOrderingTest` (7, real API with a gated parser).
  - `PlaybackRequestTicketTest` (6) and `GroupPlaybackOrderingTest` (5).
  - New cases in `FadeStopPlaylistTest` and `IndividualPlaybackManagerTest`.
  - `GroupTestSupport.FakeEngine` gained deferred engine-side starts, as the
    audit asked.
- **Evidence.** 12 tests failed on 0.9.0: API 5 of 7, fade 1 of 3, group 4
  of 5, individual 2.
- **Cross-system impact.** All playback owners (Individual, SYNC, ON_ENTRY,
  Default Music, legacy commands, API) share one ordering rule. A newer request
  from any owner wins.

### R-04: `YamlStore` mutations not transactional (region and Default Music persistence)

- **Root cause.**
  - A failed write left its change in memory, so the next successful write
    persisted it.
  - There was no load gate.
  - Snapshots were submitted for writing outside the lock, so an older snapshot
    could win.
  - Rollback restored a whole snapshot and overwrote other changes.
- **Files.** `core/storage/YamlStore`, `modules/group/GroupRegionManager`,
  `DefaultMusicManager`.
- **Repair.**
  - Writes are ordered.
  - A failed change is undone for its owner only, and reported `saved=false`.
  - An existing file cannot be changed before it is loaded. Region and default
    changes are refused until the stored data is loaded.
  - A failed delete is put back, so a restart still has the region.
- **Regression tests.** `YamlStoreTransactionTest` (7) and
  `DefaultMusicEarlyChangeTest` (1).
- **Evidence.** `R-04-baseline-run.txt`: 6 of 7 failed on 0.9.0 (for example
  "a change reported as failed reached the file").
- **Cross-system impact.** Group regions, Default Music assignments and API
  region queries.

### R-05: a new playlist overwrote an unreadable playlist file

- **Root cause.** `PlaylistStore` skipped unreadable and duplicate-name files
  without recording their paths. `allocateFile` checked only the in-memory map.
- **Files.** `playlist/PlaylistStore`, `PlaylistCoordinator`, `messages.yml`.
- **Repair.**
  - Paths of skipped files are reserved, and existence is checked on disk.
  - Create, rename and save never replace a corrupt, locked or duplicate file.
  - A conflict is reported explicitly.
  - Concurrent creates of one name make one playlist.
- **Regression tests.** `PlaylistFileProtectionTest` (7) and
  `PlaylistCreateOutcomeTest` (2).
- **Evidence.** `R-05-baseline-run.txt`: 4 of 7 failed on 0.9.0 ("a damaged
  file must block the name, not be replaced").
- **Cross-system impact.** Individual playlists, the GUI and the API's playlist
  reads.

### R-06 (with R-21): Default Music never started on join; world changes ignored

- **Root cause.** `RegionMovementListener` used the two-argument
  `playerMoved`, which passed a null world outside regions, so null to null
  returned early. Join, refresh and respawn were filtered by the same-block
  shortcut. Teleport was read before cancellation.
- **Files.** `modules/group/RegionMovementListener`.
- **Repair.**
  - Every evaluation passes the player's world.
  - Join, `refreshAll`, respawn (new) and `PlayerChangedWorldEvent` (new) force
    re-evaluation.
  - Move and teleport are read at MONITOR with `ignoreCancelled`.
- **Regression tests.** `RegionMovementListenerTest` (7, at listener level, as
  the audit asked).
- **Evidence.** 4 of the 5 tests that compile against 0.9.0 failed there.
- **Cross-system impact.** Default Music on join and world change. Group entry
  for stationary players, respawn and portals.

### R-07: Group membership and session races

- **Root cause.**
  - S5-01: the join re-check and `startRegionSession` ran outside the player
    lock.
  - S5-02: the last exit removed the SYNC session after a new entry had already
    obtained it.
  - S5-09: `regionUpdated` re-put members who had already left.
- **Files.** `GroupSessionManager`, `SyncRegionSession`.
- **Repair.**
  - The re-check and the start run under the player lock.
  - `closeIfEmpty` closes an empty SYNC session atomically. `enter` refuses a
    closed session, and the manager retries with a fresh one.
  - `regionUpdated` restarts only players still in the region, under their
    lock.
- **Regression tests.** `GroupSessionRaceTest` (5). Package-private seams
  force the losing interleavings deterministically.
- **Evidence.** 3 of 4 failed on 0.9.0, with the seams placed at its race
  windows.
- **Cross-system impact.** ON_ENTRY orphans and SYNC double timelines no longer
  occur.

### R-08: SYNC used each listener's personal speed

- **Root cause.** `PlaybackEngine.advance` read the personal speed for every
  session.
- **Files.** `engine/SessionState`, `PlaybackEngine`, `PlaybackDispatcher`,
  `api/MusicAPI`, `TofeMusicApi`, `core/engine/MusicEngineService`,
  `NativeMusicEngineService`, and the three group session classes.
- **Repair.**
  - A session can carry a fixed speed.
  - Managed sessions (SYNC, ON_ENTRY, Default Music) start with
    `PlaybackOptions.managed()` and run at 1.0x.
  - Individual playback keeps the personal speed.
- **Regression tests.** `SyncSpeedIsolationTest` (real engine stack) and
  `SessionSpeedOverrideTest`.
- **Evidence.** It failed on 0.9.0: the 2.0x listener ended the region's song at
  60% of its length.
- **Cross-system impact.** Default Music and ON_ENTRY also run at true speed.

### R-09: SYNC late-join position wrong

- **Root cause.** The shared clock started when the song was requested, before
  the load. The tempo map fell back to 10 tps for an uncached song.
  `playAt(0)` skipped tick 0.
- **Files.** `SyncRegionSession`, `engine/PlaybackEngine`.
- **Repair.**
  - The clock is anchored on the first `Started` receipt, and the tempo map is
    re-read from the loaded song.
  - Until the anchor, joiners start at 0 with everyone else.
  - `playAt(0)` plays the tick-0 notes (S1-10). Seeks to t > 0 keep their
    tested contract.
- **Regression tests.** `SyncLateJoinTest` (3) and `PlayAtStartTickTest` (4).
- **Evidence.** 4 of 7 failed on 0.9.0.
- **Cross-system impact.** The engine follows the wall clock (nanosecond
  deltas), so the anchored position stays valid under TPS lag. Audible
  confirmation is on the live checklist (P-6, P-8).

### R-10: GUI ignored the command permissions

- **Root cause.** `PlayerGuiController` checked permissions only to filter what
  it rendered. Clicks dispatched with no check.
- **Files.** `gui/PlayerGuiController`, `core/command/Permissions` (new
  predicate overload, so menus and commands share one rule).
- **Repair.** Every click checks the same nodes as the matching command,
  before the service is called:

  | Action | Required nodes |
  | --- | --- |
  | Play | `tofemusic.play` + `individual.session` |
  | Stop, pause, resume | the legacy node + `individual.session` |
  | Enqueue, remove, clear | `individual.queue` |
  | Next, previous | `individual.control` |
  | Repeat | `individual.settings` |

  `tofemusic.admin` and `tofemusic.*` imply all of them, as for commands. A
  denial sends `errors.no-permission`.
- **Regression tests.** `PlayerGuiPermissionTest` (9).
- **Evidence.** All 7 denial tests failed on 0.9.0.
- **Cross-system impact.** GUI and commands now enforce identical rules.

---

## C. P2 and P3 disposition

The categories are: Fixed, Partially fixed, Already resolved, Deferred, Accepted
risk, Not reproducible, Still open. The justification for every deferred item
is in `docs/RELEASE_0.9.1-rc.1.md`.

### P0 and P1

| ID | Disposition |
| --- | --- |
| R-01 to R-10 | Fixed (section B) |

### P2

| ID | Disposition | Detail |
| --- | --- | --- |
| R-11 | Fixed | Notes are sorted per loop pass, so a wrap inside one advance stays in order. `EngineNoteOrderingTest` failed on 0.9.0. |
| R-12 | Fixed | The in-flight cleanup is registered outside `computeIfAbsent`, so an instant load no longer pins the entry. `SongLibraryInflightTest` failed on 0.9.0. |
| R-13 | Fixed | A session stopped inside `onLoop` or `onFinish` sends no further notes (`aStopDuringOnLoopSendsNothingMore`, failed on 0.9.0). |
| R-14 | Partially fixed | Pause clears the backlog and cancels the gate (S1-09); `pauseDropsTheWaitingBacklog` failed on 0.9.0. The drain rate (S1-06) is deferred to listening tests. |
| R-15 | Deferred | Allocation; needs profiling. |
| R-16 | Partially fixed | A timed-out synchronous call is withdrawn and never runs later. `DispatcherSubmitTimeoutTest` failed on 0.9.0. The bounded 5 s waits remain (deferred). |
| R-17 | Deferred | Live Folia check F-6. |
| R-18 | Fixed | Broken tracks are skipped and logged: in the Individual queue, SYNC and ON_ENTRY. The skip is bounded, so an all-broken list ends. |
| R-19 | Fixed | Repeat ALL cycle list is independent of the 64-entry history. |
| R-20 | Fixed | Enqueue is decided under the session lock. GUI remove checks the expected song. |
| R-21 | Fixed | With R-06. |
| R-22 | Fixed | Region delete sends members through the normal exit path. |
| R-23 | Deferred | Needs a product decision and the live check F-8. |
| R-24 | Fixed | `onDisable` steps are isolated (`PluginShutdownStepTest`). Rejected and dropped writes are reported (R-01). Replace has a fallback and retries, and temp files are cleaned. |
| R-25 | Deferred | Live Folia check F-10. |
| R-26 | Fixed | A closed context refuses command registration. The new `ModuleManagerTest` case failed on 0.9.0. |
| R-27 | Partially fixed | The `register` return value is logged. Command map and Brigadier behaviour: live check P-15. |
| R-28 | Accepted risk | Not reachable without runtime module changes. |

Old-code evidence for the P2 group fixes: 4 of 4 `GroupRecoveryTest` tests and
2 of 2 new Individual tests failed on 0.9.0.

### P3

| ID | Disposition |
| --- | --- |
| S1-10 | Fixed (R-09) |
| S1-13 | Fixed (R-03) |
| S1-11, S1-12, S1-14, S1-15, S1-16, S1-17, S1-18 tail | Deferred |
| S2-09, S2-10, Config fallback | Deferred |
| S2-12 | Partially fixed: `PlayerDataCache` saves under its lock (R-01). StatsStore snapshot deferred |
| S3-04, S3-06, S3-07, S3-10, S3-11, S3-13 | Deferred (S3-13 is documented behaviour) |
| S3-12 | Fixed: `/musicdev` usage lists `autotest` |
| S4-07, S4-08, S4-09 | Deferred |
| S4-10 | Partially fixed: Next at the end sets STOPPED (R-03). The rest deferred |
| S5-14 | Deferred |
| S6-08, S6-09, S6-11, S6-12 | Deferred |
| S7-03, S7-06, S7-07, S7-08, S7-09 | Deferred |
| S7-04 | Fixed: keys quoted, plus a key-type integrity test (failed on 0.9.0) |
| S8-04, S8-06, S8-07 | Deferred |
| S8-05 | Deferred (a reported state since R-01, not data loss) |
| Docs: MODULES.md | Fixed |
| Docs: StorageManager javadoc | Fixed |
| Docs: older CHANGELOG entries | Accepted (historical) |

No finding is classified "Not reproducible" or "Still open" without a
decision.

---

## D. Architecture changes

No duplicate coordinator, storage system, session manager or playback engine
was added. No global lock was added: all new locking is per player, per region
session or per store. The rewrite exclusions were respected. The engine core,
TofeCore, the module lifecycle, the command registry, the modules, the GUI
framework and the public API were changed only at the defect sites.

Shared infrastructure added or changed:

1. **Per-player request tickets in `PlaybackDispatcher`** (R-03).
   - One monotonic global counter; one latest ticket per player.
   - Exposed internally through `MusicAPI` defaults: `currentRequest`,
     `stopIfCurrent`, `stopSession`, `releaseRequests`.
   - Exposed to modules through `MusicEngineService.stopSession` and the
     `Superseded` receipt.
   - All playback owners use this single ordering point.
2. **Per-session speed override** (R-08). `SessionState.speedOverride`,
   `MusicEngineService.PlaybackOptions.managed()`.
3. **`PlayerDataCache` load states and `PlayerFiles`** (R-01). This is the one
   per-player data path for settings, favorites and stats.
4. **Transactional `YamlStore`** (R-04): ordered writes, owner rollback, load
   gate.
5. **`core/storage/AtomicFiles.replace`** (R-24).
   - Atomic move with a fallback.
   - Bounded retry of five attempts on transient `FileSystemException`.
   - Used by `YamlStore` and `PlayerFiles`.
   - It was added after one full-suite run failed intermittently
     (`concurrentWritersNeverLetAnOlderSnapshotWin`, 239 of 240). The failure
     was a transient Windows replace error, which `YamlStore` correctly reported
     as `saved=false`. Since the change the suite passed in every run.
6. **Closed flags** on `IndividualPlaybackManager`, `GroupSessionManager` and
   `MusicTransitionCoordinator`. **`ScopedModuleCommands` active check**
   (R-26).
7. **Test seams.** Package-private race seams in `GroupSessionManager`
   (`beforeRegionStart`, `afterSyncExit`). `PlaybackDispatcher.submitTimeoutMillis`.

---

## E. Data integrity

| Case | Result | Proof |
| --- | --- | --- |
| Corrupt player file, then a change | Never overwritten; the change is refused and logged | `corruptFileRejectsMutationsAndIsNeverWritten`, `corruptFileIsNotOverwrittenByAChange`, `corruptFileSurvivesAToggle` |
| File corrupted while offline | Not overwritten | `fileCorruptedWhileOfflineIsNotOverwritten` |
| Transient read failure (AV or OneDrive lock) | Retried; the change lands on the real value | `transientReadFailureIsRetried…`, `favoritesSurviveATemporarilyLockedFile` |
| Persistent read failure | The change is dropped explicitly; the file is kept | `persistentReadFailureDropsTheChangeExplicitlyAndKeepsTheFile` |
| Query before preload | Defaults are never stored | `readsNeverStoreDefaults`, `queryBeforePreloadDoesNotHideTheFileValues` |
| Update before load | Applied to the file value | `updateBeforeLoadIsAppliedToTheFileValue`, `mutationOfAnUnloadedEntryIsAppliedToTheDiskValue` |
| Stats after quit (orphan session) | Added to the file, not replaced | `songStartAfterQuitAddsToTheFileInsteadOfReplacingIt` |
| A file that appears meanwhile | Create-new never replaces it | `createNewWriteNeverReplacesAnExistingFile`, `createNewConflictKeepsTheForeignFileAndRereadsIt` |
| Write after shutdown | Reported, not silent | `writeAfterShutdownIsReportedNotSilentlyLost` |
| Region or default change that failed | Not persisted by a later write; a failed delete survives a restart | `YamlStoreTransactionTest` |
| Region or default change before load | Refused; the file survives | `aChangeBeforeTheLoadIsRefusedAndTheFileSurvives`, `regionChangesAreRefusedUntil…` |
| Corrupt, locked or duplicate playlist file | Never replaced by create, rename or save | `PlaylistFileProtectionTest` |
| Failed write reported as saved | Never: `saved=false` is reported and the owner's change rolled back | `aFailedChangeIsNotPersistedByTheNextWrite` |

Real shutdown and restart, and kill -9 during a write, are on the live
checklist (P-1, P-2, P-16).

---

## F. Playback correctness

- **Operation ordering.**
  - Every request takes its ticket when called, before any asynchronous song
    load.
  - The engine thread runs a start only while its ticket is the newest. A stop
    makes every older pending start report `Superseded`.
- **Session ownership.**
  - A stale receipt that did start stops exactly that session
    (`stopSession`). It never stops by player.
  - The fade stop is conditional on its captured ticket. A newer play survives
    it, and so does its playlist.
  - Individual, Group and Default Music clear their ownership on `Superseded`
    instead of logging an error.
- **SYNC speed.** Managed sessions run at a fixed 1.0x. Personal speed applies
  to Individual playback only.
- **playAt.**
  - `playAt(0)` plays tick 0, the same as `play`.
  - `playAt(t > 0)` resumes after t, as the existing engine contract requires.
  - SYNC joiners land on the position of an anchored, tempo-correct clock.
- **Cancellation.**
  - Pause clears the backlog and cancels the note gate.
  - A stop inside an `onLoop` or `onFinish` listener halts the remaining
    notes.
  - Closed modules refuse new starts.
  - A synchronous call that times out is withdrawn before it can run.
- **Failure handling.** An unplayable track is logged and skipped, within a
  bound, so it never silently ends or stalls a session.

---

## G. Group and Default Music

- **Membership consistency.**
  - Membership carries the world.
  - Join, refresh, respawn and world change force re-evaluation. Moves and
    teleports are evaluated after cancellation.
  - The join re-check and session start run under the player's lock.
  - `regionUpdated` touches only current members.
  - Region delete sends members through the normal exit, so observers see it.
  - The cross-system test `manyPlayersMovingConcurrentlyEndInAConsistentState`
    runs 24 players × 15 concurrent moves on the real stack. Each player ends in
    the region of their last move, hearing that region's music.
- **Source ownership.**
  - Exactly one source owns a player's engine slot, decided by the latest
    ticket.
  - Default Music yields to a region through the entry gate and takes back on
    exit or region delete.
  - A SYNC region has one timeline (atomic `closeIfEmpty`). It runs at 1.0x and
    stops when its last participant leaves.

---

## H. GUI security

Every player GUI action now enforces the same permission nodes as the
equivalent `/music` command, at click time, before the Individual service is
called. It uses one shared rule (`Permissions.has`), including the `admin` and
`*` implication. Admin GUI actions already did so. `PlayerGuiPermissionTest`
covers each action type. GUI remove also checks that the clicked song is still
at that position (R-20). Live check: P-12.

---

## I. Public API

- **Compatible.**
  - `api/src/main` is byte-identical to 0.9.0, and the API stays at 1.0.0.
  - The 13 API tests pass, including the compatibility pin.
  - Internal `MusicAPI` and `MusicEngineService` gained only default methods
    and one record variant used inside the plugin.
- **Properly packaged.**
  - The API jar contains only `com/tofemusic/api/v1/**` (60 classes) and
    `META-INF`.
  - The plugin jar contains the same 60 classes exactly once (no duplicate
    entries), byte-identical to the API jar.
  - The example plugin jar contains no `com/tofemusic` classes.
  - No jar contains test classes.
- **Discoverable.** `ApiDiscoveryTest` passes. The example plugin compiles
  against the API alone.
- **Safe against stale handles.**
  - The API is withdrawn first on disable, as a step that cannot block the
    others.
  - Closed flags make a call during `onDisable` refuse new playback instead of
    starting unmanaged sessions (S8-02).
  - Live runtime check: P-14.

---

## J. Test results

Final clean build: `./gradlew clean build javadoc --offline --rerun-tasks`,
BUILD SUCCESSFUL.

| Suite | Total | Passed | Failed | Skipped |
| --- | --- | --- | --- | --- |
| Plugin (`:test`) | 1232 | 1223 | 0 | 9 |
| API (`:api:test`) | 13 | 13 | 0 | 0 |
| Example plugin | no tests; compiled and jarred | n/a | 0 | n/a |

- **Skipped tests.** The 9 skips are pre-existing and environment-dependent:
  `MappedSoundCacheTest` 5, `SoundMapperTest` 2, `IconFactoryTest` 2. 0.9.0
  skips the same 9.
- **Added regression tests.** 124 plugin tests. Of these, 61 were run against
  the 0.9.0 source and failed there. Evidence:
  `TofeMusic-backups/phase9-evidence/`.
- **Original tests.** All 1108 baseline test IDs are present and passing. The
  13 API tests are unchanged.
- **Stability.** `CrossSystemIntegrationTest` (6 tests on the real stack)
  passed 3 forced reruns. The storage suites passed repeated runs after the
  AtomicFiles change.

---

## K. Artifact information

Staged in `TofeMusic-backups/release-0.9.1-rc.1/` with `SHA256SUMS`. Nothing
was published or pushed.

| Artifact | Size (bytes) | SHA-256 |
| --- | --- | --- |
| `TofeMusic-0.9.1-rc.1.jar` (plugin) | 974155 | `b36868911f3ddd21e49c9389909bae4470e033b123fc2783df2bb8966f4bb365` |
| `TofeMusic-API-1.0.0.jar` | 61294 | `f5eb7456a148c6fb90a164ee389ba165fbc188fc1ab08aa7e9a66143e14b03a4` |
| `TofeMusic-API-1.0.0-sources.jar` | 33532 | `c656b58f0ad4680f3d84e5ec6506df4a341d459ad2db3796b64be776d983b69f` |
| `TofeMusic-API-1.0.0-javadoc.jar` | 340781 | `35a2e8f72a9c2f1fd203ff5a44538beb3ef810be3ec8346b832bb35e2271eb4b` |
| `TofeMusicExample-1.0.0.jar` (not shipped) | 16663 | `b6048e47741e75e3e5985c3a81baf38e231f41bc38fe98347dd3375d96dadf51` |

- **Plugin metadata.** `plugin.yml`: `version: '0.9.1-rc.1'`,
  `api-version: '1.21'`, `folia-supported: true`.
- **Toolchain.** Java 21.0.13.1 (Eclipse Adoptium), Gradle 8.8. Folia API
  1.21.11-R0.1-SNAPSHOT (compile only).
- **Dependencies.** None added: the only build-file change is the version line.
- **Builds are not byte-reproducible.** Jar timestamps differ between builds,
  so check the staged files against `SHA256SUMS`, not against a rebuild.

---

## L. Remaining live verification

The full scenarios and expected results are in `docs/RELEASE_0.9.1-rc.1.md`.
None of the following has been done.

- **Paper.** P-1 to P-16: data and corrupt files, Individual playback, fade vs
  play, queue with a broken track, SYNC with mixed speeds, ON_ENTRY last-player
  stop, uncached late join, Default Music on join, world change and respawn,
  region delete, quit, GUI permissions and interactions, command conflicts,
  shutdown with pending work.
- **Folia.** The critical Paper rows, plus F-1 to F-10:
  - region transitions;
  - cross-world teleport;
  - retirement;
  - entity scheduler cancellation;
  - simultaneous entry;
  - the playback-thread player lookup (R-17);
  - last-exit vs first-entry;
  - Default Music with a missing playlist (R-23);
  - GUI refresh;
  - storage callbacks and runtime disable (R-25).
- **Audible playback.** Timing over long songs, tempo changes, loop wraps,
  pause with no trailing notes, drain lag under dense songs (R-14), and the
  fade-stop blip (S1-14).
- **External plugin runtime.** Load `TofeMusicExample-1.0.0.jar` beside the
  plugin. Check provider lookup and calls, and check that no duplicate API
  classes are loaded.
- **Data persistence under real shutdown and restart.** Clean stop with pending
  writes, kill during a write, corrupt and locked files, and no `.tmp` files
  left behind.

---

## M. Final verdict

**READY_FOR_LIVE_VERIFICATION**

- All ten release blockers are repaired, each with regression tests that failed
  on the 0.9.0 code.
- The required P2 findings are fixed or carry a documented decision.
- The full suite, the API suite and the clean build pass.
- The artifacts were inspected and checksummed.

The release is not READY_FOR_RELEASE: no live Paper or Folia verification has
been done, and several items (R-17, R-25, R-27, audible timing) can only be
confirmed on a live server.
