# Administrator guide — Music Disco and Default Music menu

Open the menu with `/music admin`.

## Requirements

- **Group mode** must be enabled (`modules.group.enabled: true`). Otherwise the command explains this and opens nothing.
- **Permissions:**

| Permission | Grants | Default |
| --- | --- | --- |
| `tofemusic.gui.admin` | Opening the admin menu (also needs one of the two below). | op |
| `tofemusic.disco` | Region screens: list, inspect, control, create, delete. | op |
| `tofemusic.default` | Default Music screen. | op |

Permissions are checked on every click. An admin who loses them is closed out on the next action or refresh. If the Group module is disabled while the menu is open, the menu closes with a message.

## Home

Three cards:

- **Regions**: how many there are, and how many are playing.
- **Create region**: whether your selection is ready.
- **Default music**: the global playlist and the number of world assignments.

## Regions

The list shows every region with its world, mode, playlist, repeat and session state. Click a region to inspect it.

### Region screen

- **Info cards:** bounds, session (song, position, listeners, last error), and the participants inside.
- **Controls:** Start, Previous, Stop, Next. They act on everyone in the region.
- **Settings:**
  - **Playlist** opens the playlist picker.
  - **Mode** switches between *Sync* (one shared timeline) and *On entry* (each player starts from the beginning). Playback restarts.
  - **Repeat** cycles Off → One → All.
  - **Silent** mutes region and default music inside the region.
- **Delete** opens a confirmation screen. Nothing is removed until you confirm. Cancel returns to the region.

If another admin deleted the region meanwhile, any action returns you to the list.

## Create region

This screen uses the same selection as `/music disco pos1|pos2`. You can set the corners in two ways:

- **With the selection tool** (default: blaze rod, setting `group.selection-item`):
  - right-click a block for Position 1;
  - left-click a block for Position 2.
- **With the buttons:** the Position 1 and Position 2 buttons use the block you are looking at, within 8 blocks, or else where you stand.

The middle card shows whether the selection is ready, incomplete or invalid, and why. **Create** makes a *Sync* region named `disco-N` with no playlist and opens it, so you can assign a playlist next.

## Default Music

- **Global** chooses the fallback playlist used outside regions in worlds without their own playlist. *No playlist* removes it.
- **What plays for you** shows the playlist that applies in your world, whether it comes from the world or the global setting, and what you hear right now.
- **Fade**: left-click adds 0.5 s, right-click removes 0.5 s. This is the pause between fading one source out and the next one in.
- **Repeat** cycles Off → One → All for default playlists.
- **Worlds**: one card per world. Click a world to assign a playlist, or *No playlist* to fall back to the global one.

Every change goes through the Default Music service. That service saves it and re-evaluates what online players hear. The chat confirmation shows the new state.
