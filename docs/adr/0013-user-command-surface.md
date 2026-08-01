# ADR 0013: User-facing command surface

## Status
Accepted

## Context
TofeMusic reached v0.3.0 with a complete engine, public API, and a developer
`/musicdev` command, but no way for a server owner to actually use it. The
roadmap's Phase 2 goal is to turn the engine into a plugin a normal server owner
can install, drop `.nbs` files into a folder, and immediately use. The design
tension is between keeping the engine architecture inviolate and delivering a
production-grade command layer that cannot leak engine state, throw stack traces
to players, or hardcode user-visible text.

## Decision
Add a production `/music` command as a **thin consumer of `MusicAPI`**, never of
the engine, with the logic separated into pure, testable pieces:

- **`MusicCommandParser` + sealed `ParsedCommand`** — pure argument parsing into
  a typed, exhaustive result (`Play`, `Stop`, `Pause`, `Resume`, `List`, `Info`,
  `Reload`, `Help`, `Error`). Parse failures carry a message key, not a string.
- **Pure formatters** — `MusicHelpFormatter`, `SongListFormatter`,
  `SongInfoFormatter` render help/list/info output from `Messages` and model
  types only; no Bukkit types, so they are unit-testable headless.
- **`MusicTabCompleter`** — pure permission- and prefix-aware completion for
  subcommands and song names, with no per-keystroke allocations.
- **`Messages`** — all user-facing text lives in `messages.yml` with
  `{placeholder}` substitution and code-side fallbacks, so localization and
  server-owner tweaks never touch code.
- **`MusicCommand`** — the only Bukkit-glue class. It delegates to `MusicAPI`
  for playback, renders via the formatters, delivers async results on the
  entity thread, and wraps execution so no exception reaches a player.

Permissions follow the pattern `tofemusic.<subcommand>` (`use`, `play`, `stop`,
`pause`, `resume`, `list`, `info`, `reload`) with `tofemusic.admin` implying all
and player-facing commands defaulting to `true`. `/musicdev` stays available,
gated behind `tofemusic.dev`, for diagnostics.

## Alternatives considered
- **Reuse `MusicDevCommand` as the player command**. Rejected: its messages are
  hardcoded, it exposes cache stats and session internals unsuitable for
  players, and its behavior is tuned for debugging, not UX.
- **Put all logic in the executor class**. Rejected: untestable without a
  server; violates the Phase 2 acceptance criterion that command logic is
  factored into pure helpers.
- **Inline English strings in code**. Rejected: makes localization and server
  customization impossible and forces code changes for text edits.

## Consequences
- Players get a complete, documented, permissioned command surface with tab
  completion, pagination, and friendly failure messages.
- The engine is untouched: `PlaybackDispatcher`, `PlaybackEngine`,
  `SessionState`, the parser, `LoopPolicy`, and the song model are unchanged.
  All playback control goes through `MusicAPI`.
- Messages are localized by editing `messages.yml`; no code recompilation.
- The pure parse/format/completion logic is covered by deterministic unit tests
  (parser, permissions, message formatting, tab completion, failure cases),
  keeping the suite green at 74 tests.
- Cost: a modest new `command` surface plus `messages.yml`; discipline required
  to keep Bukkit types out of the pure helpers and to never bypass `MusicAPI`.

## Rationale
Phase 2's whole point is that the command layer is a *client* of the existing
public API ([ADR-0009](0009-public-api-boundary.md)). Keeping it thin and pure is
what makes it testable, localizable, and future-proof — a GUI in Phase 3 can
reuse the same formatters and `MusicAPI` without backend changes, and future
localization only touches `messages.yml`.

## Notes
See `docs/COMMANDS.md` for the full command/permission/message reference and
TESTING.md for the command test coverage. The `/music` command is registered in
`plugin.yml`; message keys must always be added to `messages.yml` when the
fallback table in `Messages` is extended.
