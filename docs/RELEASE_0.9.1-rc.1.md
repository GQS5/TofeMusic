# TofeMusic 0.9.1-rc.1: release candidate notes

0.9.1-rc.1 is the Phase 9 remediation release candidate. Automated
verification passed. It is **not** a final release. Live Paper and Folia
verification must be completed with the checklist below before 0.9.1 ships.

- Plugin: `TofeMusic-0.9.1-rc.1.jar` (`plugin.yml` version `0.9.1-rc.1`).
- Public API: `TofeMusic-API-1.0.0.jar`, unchanged. The `com.tofemusic.api.v1`
  source is identical to 0.9.0, and the plugin jar bundles the same 60 classes,
  byte for byte.
- Example plugin: `TofeMusicExample-1.0.0.jar`. It is not shipped and is built
  only as a consumer check.
- Checksums: `SHA256SUMS`, next to the staged jars.
- Changelog: `docs/CHANGELOG.md`, section `[0.9.1-rc.1]`.

## Upgrade notes

- No configuration or data migration. Existing data files are read as before.
- `messages.yml`: the `playlist.value` `on`/`off` keys are now quoted. A copy
  saved by an older version still works, because the unquoted keys fall back
  to the built-in text. To customise these two texts, quote the keys:
  `"on": ...` and `"off": ...`.
- `/musicdisco` remains a retired pointer to `/music disco`.

## Intentionally deferred issues

Each item was accepted with a documented decision. None is a confirmed
data-loss or permission defect.

| ID | Finding | Decision | Justification |
| --- | --- | --- | --- |
| R-14 (S1-06) | Count-based note drain. Backlogs of 32 notes or fewer replay as a burst. Sustained load above 64 notes per tick keeps a fixed lag of up to about 3.2 s. | Deferred; the pause part (S1-09) is fixed. | Changing the drain rate changes what players hear. It must be tuned with audible listening tests on a live server, not chosen blind. |
| R-15 (S1-07) | `enqueue` allocates a note object for every collected note before trimming. | Deferred. | Performance only, no correctness defect. It needs a profiler on a live server with dense admin songs. |
| R-16 (S1-18) | Synchronous `submit` can block a caller for up to 5 s. | Partially fixed. A timed-out task is now withdrawn, so a play reported as failed never starts later. The bounded wait remains. | Making the remaining sync callers (`MusicCommand`, `NativeMusicEngineService.snapshot`, `PlaylistCoordinator.positionOf`) asynchronous touches the command and API surface. It is scheduled for 0.9.2. |
| R-17 (S1-08) | `Bukkit.getPlayer` is called on the playback thread. | Live Folia check (F-6). | Safety on Folia can only be shown on a Folia server. |
| R-23 (S6-07, S6-10) | A region whose playlist is missing at runtime leaves the player silent. `prepareRegion` has no timeout, and a Folia null handle can orphan the gate. | Deferred. | The intended fallback (Default Music, or silence as configured) needs a product decision. The Folia part needs a live check (F-8). Logged when it happens. |
| R-25 (S7-02, S3-05) | Folia runtime disable: scheduling during `onDisable` may be rejected. | Live Folia check (F-10). | Only reachable with PlugMan-style runtime disable. Shutdown steps are now isolated (R-24). |
| R-27 (S3-08) | Paper 1.21 command-map and Brigadier behaviour. | Partially fixed: a refused plain label is logged. Live Paper check (P-15). | Needs a real `CommandMap`. |
| R-28 (S8-03) | Availability listeners fire inside the `ModuleManager` lock. | Accepted risk. | Not reachable: modules are not changed at runtime. Revisit if runtime module reloads are added. |
| S1-11, S1-12, S1-15 | Profiler and metrics inaccuracies (drift at speed ≠ 1, dropped notes counted, backlog age). | Deferred. | Diagnostics only. |
| S1-14 | `FadeManager` entries pruned by the GUI ticker; possible brief full-volume blip before a stop. | Deferred; live listening check (P-4). | Audible behaviour. |
| S1-16, S1-17 | Loop-wrap cap; `defaultInstruments`, custom instruments ≥ 16, `tickJumps` overflow near `Integer.MAX_VALUE`. | Deferred. | Edge cases with admin-crafted songs. |
| S1-18 (tail), S6-08, Part 52 | Per-player maps (`DispatchGate.generations`, group and transition tokens, player locks, selections) are kept for every player ever seen. | Deferred. | Small and bounded by unique players. Pruning `DispatchGate.generations` safely needs a global generation counter, so it is not a one-line change. |
| S2-09, S2-10, Config | A bad `storage.directory` gives a stack trace. A refused exclusion marks a module FAILED. A malformed `config.yml` falls back to the defaults. | Deferred. | Operator-facing messages; no data at risk. |
| S2-12 | `StatsStore` snapshots can be torn. | Deferred. The `PlayerDataCache.put` part is fixed by R-01 (saves under the lock). | Statistics only. |
| S3-04, S3-06, S3-07, S3-10, S3-11, S3-13 | Command backend polish: `pending` flag, silent `false`, repeated conflict logs, branch-name reservation, uncapped tab completion, `admin` overriding explicit negations. | Deferred. | S3-13 is long-standing documented behaviour (`tofemusic.admin` implies every node). The GUI now follows the same rule (R-10). |
| S4-07, S4-08, S4-09, S4-10 (rest) | Repeat display after rejoin, setting-write feedback, playlist generation, `progress()` with foreign sessions, futures that fail with no reply. | Deferred. "Next at the end leaves PLAYING" is fixed (R-03). | UX polish. |
| S5-14 | Group polish: selection cleanup on quit, corrupt stored mode, `/disco start` on an empty region, `fanOut` reporter, Repeat OFF restart, global `regionAt` monitor. | Deferred. | No data loss. To be confirmed live (P-6, P-7). |
| S6-09, S6-11, S6-12 | Paper `runOnEntity` and `retired`; an `Error` swallowed in a load; repeated `Failed` reconcile notices. | Deferred; S6-09 live check (F-4). | |
| S7-03 | Legacy `&`/`§` formatting in NBS titles and playlist names. | Deferred. | No click or command injection was found; cosmetic only. |
| S7-06, S7-07, S7-08, S7-09 | GUI latch timeout, render failure, shared debounce, off-thread dispose. | Deferred; live GUI checks (P-12, F-9). | |
| S8-04, S8-06, S8-07 | API seeding order and javadoc claims, compatibility pin coverage, `MusicService` wording. | Deferred. | The API surface is unchanged. They are documentation and test-coverage items for API 1.0.1. |
| S8-05 | Favorites can report `STORAGE_FAILURE` while a load is in flight. | Deferred; live check (P-14). | R-01 load states make this a reported state, not data loss. |
| Docs | Older CHANGELOG entries mention `/musicdisco`. | Accepted. | They are historical and were accurate for those versions. `MODULES.md` is corrected. |

## Paper and Folia live verification checklist

Run on a disposable test server with a **backup** of `plugins/TofeMusic/`.
Use two accounts (A, B) unless noted. Record pass or fail and notes for every
row. Any failure in rows marked **(blocker)** blocks 0.9.1.

### Setup

1. Paper 1.21.x and Folia 1.21.x, Java 21. Install `TofeMusic-0.9.1-rc.1.jar`
   and check its SHA-256 against `SHA256SUMS`.
2. Put at least 5 `.nbs` songs in `plugins/TofeMusic/songs/`. Use different
   tempos, one longer than 3 minutes, and one with tempo changes. Also add one
   deliberately corrupt file, `broken.nbs`.
3. Create regions `north` (SYNC) and `south` (ON_ENTRY), and a global default
   playlist.

### Paper

| # | Scenario | Steps | Expected |
| --- | --- | --- | --- |
| P-1 (blocker) | First join and data | New player A joins; changes volume, favourites a song; restart the server. | Settings and favourite survive. Files are not replaced by defaults. No `.tmp` files are left in the data folders. |
| P-2 (blocker) | Corrupt player file | Stop the server, corrupt A's settings file, start, join as A, change a setting. | The corrupt file is kept or backed up and a SEVERE log line names it. It is never silently overwritten with defaults. |
| P-3 | Individual playback | `/music play`, `/music pause`, `/music resume`, `/music stop`. | Audible, correct state each step. Nothing plays after stop. |
| P-4 | Fade stop vs new play | `/music stop` (with fade), then `/music play <other>` inside the fade. | The new song keeps playing. Listen for a full-volume blip before the stop (S1-14). |
| P-5 (blocker) | Queue and repeat | Queue 3 songs including `broken.nbs`; Repeat ALL; let them finish. | `broken.nbs` is skipped with a log line. Playback continues and loops. |
| P-6 (blocker) | SYNC region | A and B enter `north`, B 30 s later. A has personal speed 2.0. | Both hear the same position (late join lands mid-song). The song ends at its real length for both. |
| P-7 (blocker) | ON_ENTRY, last-player stop | A enters `south` and leaves; B enters, A re-enters. | Each starts from the beginning. When the last player leaves, the region stops (`/music disco info south`). |
| P-8 | Late join with an uncached song | Restart, then enter `north` while the first song loads. | The joiner lands on the correct position after load, not at a 10 tps estimate. |
| P-9 (blocker) | Default Music on join and world change | Join outside regions; go to the nether and back; respawn after death. | Default Music starts on join and follows world changes. A region entered by respawn or teleport takes over. |
| P-10 | Region delete | A inside `north`; `/music disco delete north`. | A hears Default Music. |
| P-11 | Quit during playback | A quits mid-song in `north`, then rejoins. | No error. On rejoin A is re-evaluated. Nothing plays for an offline player. |
| P-12 (blocker) | GUI permissions | Remove `tofemusic.play` (and, separately, `tofemusic.individual.queue`) from B. Click Play, Enqueue, Remove and Next in the GUI. | Every denied click shows the no-permission message, and nothing happens. |
| P-13 | GUI interactions | Fast page-then-row clicks; open GUI during a song change. | No wrong item removed (R-20); no stuck menu. |
| P-14 | External API | Install `TofeMusicExample-1.0.0.jar`; join; run its commands. | Provider found; calls succeed. No duplicate API classes are loaded (the example jar contains none). |
| P-15 | Command registration | Install a plugin that owns `/music` or a module command name. | TofeMusic logs the conflict, and `/tofemusic:<name>` still works. |
| P-16 (blocker) | Shutdown with pending work | During playback and a playlist edit, run `stop`. Restart. | The log shows every shutdown step. The edit is saved, or a failure is logged. No data loss. |

### Folia

Repeat P-1, P-5, P-6, P-7, P-9, P-12 and P-16 on Folia, plus:

| # | Scenario | Expected |
| --- | --- | --- |
| F-1 (blocker) | Region transitions: walk across a region border many times quickly. | The final region's music plays. No orphan song, no exception. |
| F-2 (blocker) | Cross-world teleport into a region in another world. | Membership follows the world; the region in the new world plays. |
| F-3 | Player retirement: quit while an entity task is queued. | No exception; no state for the offline player. |
| F-4 | Entity scheduler cancellation (S6-09): quit during a Default Music transition. | No resurrected playback; no error. |
| F-5 (blocker) | Simultaneous region entry: 3+ players enter `north` at the same moment. | One shared timeline (`/music disco session` shows one session). |
| F-6 (blocker) | Playback thread to player lookup (R-17): play songs to players in different regions. | No `IllegalStateException` or thread-check error in the log. |
| F-7 | Last-exit vs first-entry: A leaves `north` exactly as B enters. | B hears the region. No closed session is reused. |
| F-8 | Default Music transitions, including a region with a missing playlist (R-23). | Transitions work; the missing playlist is logged. |
| F-9 | GUI refresh while the song changes. | Inventory updates without errors. |
| F-10 | Storage callbacks and shutdown, and a runtime disable where supported (R-25). | No rejected-scheduler errors that lose data; all steps are logged. |

### Audible playback

Listen on both platforms: note timing over a 3-minute song, tempo changes,
loop wraps with no burst or gap, and pause/resume with no extra notes after
pause. Check for drain lag under a dense song (R-14). Record any audible
drift.

### Data persistence under real shutdown and restart

Covered by P-1, P-2 and P-16. Also kill the server process (no clean
shutdown) during a settings change. On restart, the last good data or the
new data is present, never a truncated file.
