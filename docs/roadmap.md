<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Roadmap

What each version brings. The design of what already exists is in
[`design.md`](design.md); the rules for anything new are in [`style.md`](style.md).

## 1.0

What exists today:

- Modes `1` ishell (home), `2` player, `3` playlist, `4` library, `6` lyrics,
  `7` monitor, `8` stats and `c` config.
- Themes.
- Touch lock.
- Tab bar and modeline.
- Wallpaper.

## 1.1

- **Podcast** (mode `5`). The search shows only feeds marked as podcasts.
- **Radio** (mode `9`). It only browses stations: favorites, preview, "played on
  this station" and opt-in discovery. No recording. The home and the player
  adapt to it (● live).
- **LRCLIB**, opt-in.
- **AcoustID**.
- **Forgotten tracks**, 90d+.
- **Themes**: rose pine, everforest, kanagawa, synthwave.
- **`:set font=jetbrains|iosevka|fira|plex|system`**: OFL fonts only, validated
  on the screens that are sensitive to width.
- **`wallpaper_style = pixel`**.

## 1.2

- **`:merge`**.
- **Export/import**.
- **Profile** (the `nick` already exists).
- **`cover = ascii`**.
- **Import from yit**: only reads the metadata in `.yit/yithub.db`.

## 1.3

- **Car mode** (with an option to hide the bars).
- **Widget**.
- **Gapless, crossfade, ReplayGain**.
- **EQ**.
- **Sleep timer** in the modeline.

## 2.0

- **Sync with the desktop**, and then **circle** (QR/LAN, identity keys). Circle
  needs a new key, since `9` is now the radio.

## 2.x

- **Jam**.
- **ListenBrainz**.
- **Local recommendations**.
- **MediaSession bridge**, to show and control other players. No Spotify SDK: it
  is proprietary, Premium only, an anti-feature on F-Droid and gives no access
  to the audio.

## Older version numbers

This replaces the previous plan, which had a 1.5 and a 2.5. Accepted ADRs are
not rewritten, so some of them still name those versions: read the order above
instead.
