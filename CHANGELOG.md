<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Changelog

Format based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). What comes
next is in [`docs/roadmap.md`](docs/roadmap.md).

## 1.0.0-rc3

Installs over 1.0.0-rc2, keeping its data. The first start updates the database, and the
library is read again once.

### Added

- Tracks keep their identity: a file that was renamed, moved or tagged again goes back to
  its place in the playlists, their commits and the history. When in doubt, nothing is
  chosen for you.
- `:relink` lists the missing tracks and the files each may be, for you to choose.
- The hash of each file's audio and all of its genres are read in the background (`audio
  hash` in the monitor's jobs), without holding the scan.
- `:wallpaper pick player`: the player has its own picture.

### Changed

- `:export` files from rc2 can still be imported, and are updated on the way in. rc2 refuses
  the ones from this version.
- The queue takes in tracks that came back without stopping the music.

### Fixed

- With `wallpaper = image` or `player_wallpaper = image`, choosing `image` again opens the
  picker, in the config and with `:set`.

## 1.0.0-rc2

Installs over 1.0.0-rc1, keeping its data.

### Added

- The library updates itself: when the app opens or comes back, and when music arrives
  while it is open. `:scan` does it now, and `⟳ scan` in the modeline shows it running.
  Only new and changed files are opened.
- `:library add`, `:library ls` and `:library rm <n>` for the library's folders.
- Tapping the mode in the modeline shows all of them, to switch with one more tap.
- Every mode opens by name (`:home`, `:player`, `:playlist`…), with short names too
  (`:list`, `:lib`, `:lyr`, `:mon`, `:stat`, `:cfg`).
- `:export` and `:import!`: playlists with their commits, listening history and config in
  one file, without a password.
- `player_cava`: the visualizer over any player wallpaper.
- The player's `●` is green and pulses while it plays.

### Changed

- Swiping sideways changes modes on the whole screen, and swiping up or down anywhere in
  the player changes the volume. In the library, tapping the upper level or going back goes
  up one; in the playlist's queue, reordering and removing by dragging start by holding.
- `:library` without an argument opens the mode.

### Fixed

- Long lists, like the themes, scroll to the end, open on the current item and filter as
  you type.
- Lyrics without times say `sem sincronia` instead of looking stuck.
- A `.lrc` in an added folder is found whatever app the folder comes from.
- A three-digit streak no longer touches the next column in stats.

## 1.0.0-rc1

First release candidate of 1.0.

### Added

- **Commands**: every action is a `:` command, and every tap echoes its own.
- **Home** (`1`): what is playing, the queue with what came before, the current lyrics
  line, the monitor and the state of the playlist.
- **Player** (`2`): pixel or full cover, progress, gestures, and a cava-style visualizer
  in four styles, also in full screen (`:viz full`).
- **Playlist** (`3`): versioned like git, with commits, branches, checkout, log and diff,
  and automatic saving.
- **Library** (`4`): artists, albums and tracks, from the device's media or a chosen
  folder.
- **Lyrics** (`6`): synced, word by word or plain, from `.lrc` files or tags, with an
  offset per recording.
- **Monitor** (`7`): audio, levels, codec, output, latency and background jobs.
- **Stats** (`8`): time, streak, 26-week heat map, top artists, albums and tracks, hours,
  most skipped. The listening history stays on the device and can be turned off or deleted.
- **Config** (`c`): everything saved at once in a `config.toml`.
- Eight themes: ishell, tokyonight, gruvbox, catppuccin, nord, dracula, matrix, discovery.
- Wallpapers: cava, mountains, the system's or an image of your own.
- Touch lock, tab bar and modeline.
- Background playback with the system's media controls.

### Security and privacy

- No internet permission, no account, no telemetry.
- The unsigned APK is reproducible: see [`docs/release.md`](docs/release.md).
