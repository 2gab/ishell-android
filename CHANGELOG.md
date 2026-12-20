<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Changelog

Format based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). What comes
next is in [`docs/roadmap.md`](docs/roadmap.md).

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
