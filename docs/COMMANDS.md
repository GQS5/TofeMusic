# TofeMusic Commands, Permissions & Messages

Reference for the v0.3.2 user-facing command surface. The `/music` command is a
thin consumer of the public `MusicAPI` — it never touches engine internals. See
[ADR-0013](adr/0013-user-command-surface.md) for the design rationale.

---

## 1. Commands

`/music` is registered for both players and console. Player-only subcommands
(`play`, `stop`, `pause`, `resume`) reject console usage; `list`, `info`,
`reload`, and `help` work from the console too.

### 1.1 `/music play <song>`

Play a song. Everything after `play` is treated as the song name, so names with
spaces work directly. Matching ignores case, the `.nbs` extension, and
surrounding whitespace (exact normalized match; no fuzzy matching yet).

- Names with spaces: `/music play Bad Apple` plays `bad apple`.
- Quotes are optional and stripped: `/music play "Bad Apple"`.
- Starts playback for the player who runs it.
- Fails with `play.already-playing` if the player already has an active session.
- Unknown songs → `play.not-found`; parse failures → `play.parse-failed`.
- **Permission:** `tofemusic.play` · **Player only:** yes
- **Examples:** `/music play my_epic_tune`, `/music play Bad Apple`

### 1.2 `/music stop`

Stop the current song for the player.

- No active session → `stop.nothing-playing`.
- **Permission:** `tofemusic.stop` · **Player only:** yes

### 1.3 `/music pause`

Pause the current song.

- Already paused → `pause.already-paused`; nothing playing →
  `pause.nothing-playing`.
- **Permission:** `tofemusic.pause` · **Player only:** yes

### 1.4 `/music resume`

Resume a paused song.

- Not paused → `resume.already-playing`; nothing playing →
  `resume.nothing-playing`.
- **Permission:** `tofemusic.resume` · **Player only:** yes

### 1.5 `/music list [page]`

List available songs, paginated. Page size comes from
`commands.list-page-size` in `config.yml` (default 10).

- `page` defaults to 1; values ≤ 0 or non-numeric → `list.invalid-page`.
- Last page shows a footer with the page range and the next page number.
- No songs → `list.empty` (points at the `songs` folder).
- **Permission:** `tofemusic.list` · **Player only:** no

### 1.6 `/music info <song>`

Show details for a song: title, author, length, tempo, note count, loop
metadata, format, and cache status. Loads the song if it is not cached yet
(async on the loader thread; delivered on the entity thread). Song names with
spaces and optional quotes work as in `/music play`.

- Unknown song → `info.not-found`; parse failure → `info.parse-failed`.
- **Permission:** `tofemusic.info` · **Player only:** no

### 1.7 `/music reload [songs|all]`

Reload the song library from disk: rescans the `songs` folder and clears the
parsed-song cache, so songs added on disk become available, songs removed no
longer resolve, and edited `.nbs` files are re-parsed on the next load. Active
playback sessions are never interrupted — they keep the songs they are playing.

- No scope, `songs`, or `all` all do the same thing. `all` means "every
  reloadable scope", which today is just the song library. Only the song
  library is reloadable at runtime.
- Output is a short summary: the song count before and after (with how many were
  added/removed, or "(unchanged)"), that the cache was refreshed, and whether
  any playback sessions are active (and unaffected).
- `config.yml` and `messages.yml` are read at plugin startup and are **not**
  reloadable at runtime — editing them requires a server restart.
- Unknown scope → `reload.unknown-scope`.
- **Permission:** `tofemusic.reload` · **Player only:** no
- Defaults to operators only; `tofemusic.admin` also grants it.
- **Examples:** `/music reload`, `/music reload songs`, `/music reload all`

### 1.8 `/music help [command]`

Show the command list, or details for one command.

- `help` with no argument → full list with syntax, description, and permission
  per command.
- `help <command>` → description, example syntax, and permission.
- Unknown topic → `help.no-such-command`.
- **Permission:** `tofemusic.use` · **Player only:** no
- **Examples:** `/music help`, `/music help play`

---

## 2. Permissions

| Node | Grants | Default |
| --- | --- | --- |
| `tofemusic.use` | Access to `/music` and `/music help` | `true` |
| `tofemusic.play` | `/music play` | `true` |
| `tofemusic.stop` | `/music stop` | `true` |
| `tofemusic.pause` | `/music pause` | `true` |
| `tofemusic.resume` | `/music resume` | `true` |
| `tofemusic.list` | `/music list` | `true` |
| `tofemusic.info` | `/music info` | `true` |
| `tofemusic.reload` | `/music reload` | `op` |
| `tofemusic.admin` | Implies all of the above | `op` |
| `tofemusic.dev` | The internal `/musicdev` diagnostics suite | `op` |

Notes:

- The base `music` command's plugin-level permission is `tofemusic.use`; if a
  player lacks it, Bukkit blocks the command entirely.
- `tofemusic.admin` is declared with `children: true` and grants every
  `tofemusic.*` node including `tofemusic.dev`.
- Subcommand permissions are checked in addition to `tofemusic.use`.
- Tab completion respects permissions: subcommands the sender cannot use are
  never suggested.

---

## 3. Messages

All user-visible text lives in `plugins/TofeMusic/messages.yml`. On first start
the plugin writes the default file; edits there **override** the built-in
fallbacks and do not require recompiling the plugin. `&` color codes are
translated (`&a`, `&c`, `&f`, `&7`, ...); `&r` resets formatting.

### 3.1 Placeholders

| Placeholder | Meaning |
| --- | --- |
| `{prefix}` | The global prefix (from the `prefix` key) |
| `{song}` | A song name |
| `{count}` | A count (songs, loops, ...) |
| `{page}` / `{pages}` / `{next}` | Current / total / next page |
| `{value}` | A field value (info lines, invalid page input) |
| `{max}` | Maximum loop count |
| `{version}` | Plugin version |
| `{permission}` | A permission node |
| `{reason}` | An error reason (e.g. parser message) |
| `{sub}` | An unknown subcommand name |
| `{before}` / `{after}` | Song count before / after a reload |
| `{added}` / `{removed}` | Songs added / removed by a reload |

### 3.2 Top-level structure

```
prefix: "&8[&bTofeMusic&8]&r "
errors:      no-permission, player-only, unknown-subcommand, invalid-page, internal
play:        started, already-playing, not-found, parse-failed, usage
stop:        stopped, nothing-playing, usage
pause:       paused, already-paused, nothing-playing, usage
resume:      resumed, already-playing, nothing-playing, usage
list:        header, entry, empty, page, usage
info:        header, title, unknown-author, length, length.minutes, length.seconds,
             tempo, notes, loop, loop.off, loop.infinite, loop.count, format,
             cache, cache.cached, cache.not-cached, not-found, parse-failed, usage
reload:      complete, songs, songs-unchanged, cache, cache-refreshed, playing,
             playing-unaffected, playing-none, usage, unknown-scope
help:        header, subheader, line, footer, no-such-command,
             detail.description, detail.syntax, detail.permission,
             desc.{play,stop,pause,resume,list,info,reload,help}
```

Every message key also has a code-side fallback, so even an empty or partially
overridden `messages.yml` degrades gracefully instead of printing raw keys.

### 3.3 Example edit

```yaml
prefix: "&7[&6♪&7]&r "
play:
  started: "&2♪ Now playing &f{song}"
```

---

## 4. Config

The only addition in v0.3.0 is pagination size:

```yaml
commands:
  list-page-size: 10   # songs per page for /music list
```

---

## 5. Behavior notes

- Playback, loading, and info lookups are async where required; messages are
  always delivered on the calling player's thread (or directly to the console),
  never cross-thread.
- Internal errors are caught and reported as `errors.internal` ("check the
  server console"); the underlying exception is logged, never shown to players.
- Player sessions are per-player: each player's `/music play` is independent,
  and `/music stop`/`pause`/`resume` only affect the caller.
