# Player guide — the music menu

Open the menu with `/music gui` (permission `tofemusic.gui`, granted by default).

Every screen shares the bottom bar:

| Button | What it does |
| --- | --- |
| Repeat | Turns repeat of the current song on or off. For repeat-all, use `/music repeat all`. |
| Previous | Goes back to the previous song. Greyed out when there is no history. |
| Now Playing | Opens the player screen from anywhere. |
| Next | Skips to the next queued song. Greyed out when nothing is queued. |

**Back** (top-left) returns to the previous screen. On the main menu it closes the menu.

## Main menu

Four cards: **Songs**, **Favorites**, **Statistics** and **Settings**.

## Songs

- **Click** a song to play it.
- **Shift-click** a song to add it to your queue.
- **Right-click** a song to add it to or remove it from your favorites.

Each row shows artist, length, notes and tempo. A song whose file is missing or unreadable is marked *Unavailable*. Use the arrows to change page.

## Favorites

Favorites uses the Songs screen, filtered to your favorites. A right-click removes a song, and the list updates immediately. If you have no favorites yet, the screen says how to add one.

## Statistics

Six cards: listening time, songs played, most played song, most played artist, recent plays, and what is playing now (updated live).

## Settings

Four categories: Audio, Playback, Appearance and Advanced.

- **Click** a value to move it forward.
- **Right-click** a value to move it back.

Changes are saved automatically.

## Now Playing

- The **top row** has Pause/Resume, Stop and Clear queue.
- The **cards** show the song, artist, state and repeat mode, plus a progress bar that updates every second.
- The **queue** lists upcoming songs in order. Click one to remove it. If the queue changed since the screen was drawn, nothing is removed and the list refreshes.

## When the server manages the music (Group mode)

Some servers play music by area instead: Music Disco regions and the default soundtrack. There, Now Playing shows what the area is playing and where it comes from, but it has no player controls. Clicking a song or Repeat explains that the server picks the music. Favorites, Statistics and Settings still work.
