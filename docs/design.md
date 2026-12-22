<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# ishell Android — design specification (v1.0)

This is the visual specification that every UI implementation stage of the
Android app must follow. The source of truth is the mockups in
[`docs/design/`](design/) (made on a design canvas, license in
[`docs/design/README.md`](design/README.md)); this document describes what
is in them and fixes the tokens/rules derived from them. Where a mockup is
ambiguous, the doubt is listed in section 12 instead of being settled by
invention; decisions already made in review (not obvious from the mockups)
are in section 11.

Normative context: [`CLAUDE.md`](../CLAUDE.md),
[`docs/roadmap.md`](roadmap.md), [`docs/android.md`](android.md) (section 6,
"Design: traduzindo a estética terminal/ricing para Compose"),
[`docs/vision.md`](vision.md) and the ADRs in [`docs/adr/`](adr/).

## 1. Principle

ishell Android is a **100% Android** app — not a terminal emulator, not a
Termux wrapper. The look is that of **Linux terminal ricing**: tiling window
managers (i3, sway, Hyprland), the `cava` audio visualizer, the `neofetch`
welcome screen, the `ranger` file browser, the `lazygit` terminal git
client. That visual language — bordered panes, monospaced labels,
information density, theme color palette — is rebuilt with native
`compose-foundation` (`Canvas`, `Layout`, `drawBehind`), not with
`androidx.compose.material3` nor with the text rendering of a real terminal.
`termusic` (which ishell desktop is a fork of) is only a reference for
player behavior, not for visuals.

## 2. Tokens of the `ishell` theme

`ishell` is the default theme (see [ADR 0005](adr/0005-defaults.md)). The themes
`tokyonight`, `gruvbox`, `catppuccin`, `nord`, `dracula`, `matrix` and
`discovery` (key `theme`, §6.9; values in §2.1) define the same set of tokens below, only with different values
(`IshellTokens.forTheme`). Importing from `alacritty`/`kitty`/`base16`/`wal`
(seen in [`09-config.png`](design/09-config.png)) is left for after 1.0.
No UI color is fixed outside the theme: `cava`, `PlayingIndicator`,
`ScrollIndicator`, chips, wallpaper, the home's palette strip, pixel covers,
the pickers' scrim and the system bars (status/navigation, with the theme's
`bg`) all come from the tokens.

| Token | Value | Use |
|---|---|---|
| `bg` | `#0a0f14` | Screen background, behind the wallpaper |
| `panel` | `#0f1419` @ 80% opacity | Background of each pane (translucent over the wallpaper) |
| `border` | `#26323c` | 1px border of the panes, i3/Hyprland style |
| `surface` | `#1a2229` | Background of a selected/focused row inside a pane (e.g. the playing track's row) |
| `fg` | `#d6e4ea` | Main text |
| `dim` | `#8a9ba6` | Secondary text (pane labels, supporting metadata) |
| `faint` | `#5c6b75` | Supporting decoration/punctuation (see the contrast note in section 8) |
| `accent` | `#2dd4bf` | Primary highlight (titles, active mode, key values) |
| `accent2` | `#22d3ee` | Secondary highlight (variation inside the visualizer/progress) |
| `deep` | `#1e8a9a` / `#18505a` | Dark accent tones (the visualizer's non-peak bars, wallpaper silhouette) |
| `selection` | `#f5c26b` with text `#0f1419` | Selected item only (e.g. a track marked in `library`, ranger style) — never pending/new |
| `warn` | `#fb923c` | Pending/new/in progress/attention: `backup pending`, new episode (`●`), download progress bar, `wait` state in `jobs`, the tab bar's urgency dot (`5•`) |
| `ok` | `#86efac` | Positive/finished state (e.g. `run`/`done` job, acoustid match) |
| `err` | `#fb7185` | Negative/removed state (e.g. the `-1` count of a playlist diff) |

Font: **JetBrains Mono** (OFL) — packaged in the APK (the OFL allows
redistribution), along with the `OFL.txt` file; it is not a system font
dependency. Packaging the font is work for stage 2, not for this document.
**Wallpaper**, between the tab bar and the modeline, in two keys (§6.9):
`wallpaper` (default `mountains`) applies to every mode except `player`;
`player_wallpaper` (default `cava`), only to `player`. Both accept:

- **`cava`**: the visualizer in the style chosen in `viz`, at 45%. With
  `viz = off`, it gives way to the mountains. On the home, it has as many bars
  as the `cava` pane.
- **`mountains`**: three layers of stepped mountains and
  six 2dp stars. The polygons are the board's, at 390×844dp
  (`MountainShape`): x scales with the width, the layers are anchored to the foot
  of the screen. The two at the back are `bg` with 18% and 35% of `deepDark`; the
  front one, `deepDark` at 55%; the stars, `deep` at 50%. In `gruvbox`, where `deepDark`
  is green, the layers are the theme's browns: bg1 (`#3c3836`) at 50% over `bg`,
  bg1 and bg2 (`#504945`).
- **`system`**: the phone's wallpaper, behind the window
  (`FLAG_SHOW_WALLPAPER`). The app asks for no permission and doesn't read the
  image, and a wallpaper change shows up at once. The bars stay solid.
- **`image`**: the image chosen in `:wallpaper pick` or, for the player,
  `:wallpaper pick player`, cropped to fill. Each key has its own. It is a copy, in
  the app's folder; the system's photo picker (or, without one, the document picker)
  asks for no permission either. With no image chosen, or when the key is already
  `image`, setting it to `image` opens the picker. If the copy disappears or can't be
  read, the key's default applies, and the image shows up in `:messages`.
- **`none`**: solid `bg`.

`player_cava` (default `off`) puts the `cava` over the `player_wallpaper`, whichever it
is: the same one, at 45%, drawn after the wallpaper and its `wallpaper_dim`. Over
`player_wallpaper = cava`, or with `viz = off`, it changes nothing.

`wallpaper_dim` (default 40%) darkens `system` and `image` with `bg`: that way `fg`
passes 4.5:1 inside the panes in every theme, even over white. Text
outside a pane (the library's path, the playlist's `[1]`) gets, only over
those two, the solid background of the hints.

**Color check**: the 8 central chromatic tokens (`panel`, `border`,
`dim`, `fg`, `accent`, `accent2`, `deep`, `selection`) were checked
pixel by pixel against the `ishell` theme's sample strip in
[`09-config.png`](design/09-config.png) and match the values
above exactly; `bg`, `ok` and `err` were also checked in other mockups and
match.

**`warn` vs `selection` (decision)**: in the mockups, every indicator of
pending/new/in progress (`backup pending`, new episode, download
bar, a job's `wait` state) was drawn in `selection` (`#f5c26b`),
the same color as the selected item in `library`. That overlap is not the
rule: `selection` means only "this is selected"; any state
of pending/new/attention/in progress uses `warn` (`#fb923c`). The
implementation follows this rule, not the exact pixel of the mockups at those
specific points — see section 11.

### 2.1 Other themes

Values taken from the official palettes (credits and licenses in §13). Each
theme passes the WCAG contrast test (`ThemeContrastTest`): `fg`/`bg` ≥ 7,
`dim`/`bg` ≥ 4.5, `faint`/`bg` ≥ 3, `selectionText`/`selection` ≥ 4.5,
`accent`/`bg`, `err`/`bg` and `warn`/`bg` ≥ 4.5, and, over the background of the bars
(§3), `dim`, `err` and `warn` ≥ 4.5.

| Token | `tokyonight` (night) | `gruvbox` (dark) | `catppuccin` (mocha) |
|---|---|---|---|
| `bg` | `#16161e` bg_dark | `#1d2021` bg0_h | `#181825` mantle |
| `panel` | `#1a1b26` bg | `#282828` bg0 | `#1e1e2e` base |
| `border` | `#414868` terminal_black | `#504945` bg2 | `#45475a` surface1 |
| `surface` | `#292e42` bg_highlight | `#3c3836` bg1 | `#313244` surface0 |
| `fg` | `#c0caf5` fg | `#ebdbb2` fg1 | `#cdd6f4` text |
| `dim` | `#a9b1d6` fg_dark | `#a89984` gray | `#9399b2` overlay2 |
| `faint` | `#737aa2` dark5 ¹ | `#7c6f64` bg4 | `#6c7086` overlay0 |
| `accent` | `#7aa2f7` blue | `#fe8019` orange | `#cba6f7` mauve |
| `accent2` | `#bb9af7` magenta | `#fabd2f` yellow | `#89b4fa` blue |
| `deep` | `#9ece6a` / `#394b70` blue7 | `#b8bb26` / `#79740e` | `#a6e3a1` / `#45475a` |
| `selection` / text | `#e0af68` / `#16161e` | `#8ec07c` / `#1d2021` | `#f9e2af` / `#181825` |
| `warn` | `#ff9e64` orange | `#fabd2f` yellow | `#fab387` peach |
| `ok` | `#9ece6a` green | `#b8bb26` green | `#a6e3a1` green |
| `err` | `#f7768e` red | `#fb513d` ⁴ | `#f38ba8` red |

¹ Change forced by contrast: tokyonight's `comment` (`#565f89`)
gives 2.9:1 over `bg`, below the floor of 3 for `faint`; we use `dark5`
(`#737aa2`, 4.6:1) from the same palette.

⁴ `bright_red` (`#fb4934`) gives 4.3:1 on the echo; lightened in the same hue up to
4.5:1. It is the only official color changed in these three themes.

| Token | `nord` | `dracula` | `matrix` | `discovery` |
|---|---|---|---|---|
| `bg` | `#2e3440` nord0 | `#282a36` | `#020702` | `#0f0c11` |
| `panel` | `#3b4252` nord1 | `#21222c` | `#061206` | `#1c1620` |
| `border` | `#4c566a` nord3 | `#44475a` | `#0f2a12` | `#2c2534` |
| `surface` | `#434c5e` nord2 | `#343746` | `#0a1d0c` | `#17121b` |
| `fg` | `#eceff4` nord6 | `#f8f8f2` | `#b6f5c0` | `#d9cbbb` |
| `dim` | `#d8dee9` nord4 | `#a4aac6` | `#5fbf6f` | `#a3907c` |
| `faint` | `#6f7d98` ² | `#6272a4` comment | `#2f6b38` | `#6b5c4b` ² |
| `accent` | `#88c0d0` nord8 | `#bd93f9` purple | `#00ff41` | `#c99a2e` |
| `accent2` | `#8fbcbb` nord7 | `#8be9fd` cyan | `#22b14c` | `#8ca3c7` |
| `deep` ³ | `#5e81ac` nord10 / `#4b6080` | `#6272a4` / `#44475a` | `#008f11` / `#003b00` | `#8a6b24` / `#4a3a1a` |
| `selection` / text | `#ebcb8b` / `#2e3440` | `#f1fa8c` / `#282a36` | `#b6f5c0` / `#020702` | `#3d3454` / `#d9cbbb` |
| `warn` | `#d99f8c` ² | `#ffb86c` orange | `#ff9f1c` | `#e2591a` |
| `ok` | `#a3be8c` nord14 | `#50fa7b` green | `#00ff41` | `#9fbe84` |
| `err` | `#d89da3` ² | `#ff5555` red | `#ff3b3b` | `#cc5b70` ² |

² Lightened, in the same hue, only until they pass the floor. `faint` is
measured over `bg`; `err` and `warn`, over the echo's background, which is lighter.
`nord`: `faint` was `#4c566a` (1.7:1), `err` `#bf616a` (2.5:1) and `warn`
`#d08770` (3.6:1). `discovery`: `faint` was `#675848` (2.8:1) and `err`
`#c4405a` (3.6:1).

³ The dark tone of the pair (`deepDark`) doesn't exist in every palette: in `nord` and
`discovery` it is derived from `deep`/`accent`.

In `matrix`, `warn` and `err` stay orange and red, and `selection` is not
the green of `accent`: in a single-color theme, that is what keeps the
warning, the error and the selected item readable.

**Live switching**: the tokens arrive through a `CompositionLocal`, so changing
themes recomposes the tree without recreating the `Activity`; the system bars
follow the new `bg` at once.

## 3. Screen structure

Every screen has, from top to bottom: the **tab bar** (§4), the panes of the
current mode, the **modeline** (§3.1) and, on the last line, the **echo**/`:`. It is
the same order in portrait and in landscape. The three bars have a solid background
(`panel` at 92% over `bg`), so that the text passes 4.5:1 in any theme and
over any wallpaper.

**Command/echo**: they are the same line in two states, as in vim. At rest,
it shows the last echo (a system message or the `:` command equivalent to the
last recognized gesture — swipe, tap, long-press — e.g. `: lyrics offset
+100 → +120 ms · tap a line: seek`). Activated by a swipe ↑, by tapping the
line itself or by the `:` key of a physical keyboard, it becomes an input
field (e.g. `: set viz=mirror`), already with focus and keyboard. Any gesture or
tap outside it that produces an echo (a confirmed picker, a button) closes the
open input and shows the echo; echoes of background work (scan,
playback) don't close an input in use and appear when it closes.

`:help` lists the commands; `:messages` lists the files that couldn't be
read, in a scan or when playing. Both open a `RofiPicker` that scrolls.

### 3.1 Modeline

One line in the powerline style, with arrows between the segments:

```
[user] ▶ [MODE] ▶ [⎇ playlist*] ▶ [temporary] … ◀ [context]
```

**The modeline never repeats something the mode's screen already shows.** There is no
track name, time, queue or volume in it. A segment with nothing to say disappears.

- **user**: the `nick` (`:set nick=2gab`), `fg` over `deepDark`. Empty, it disappears.
  Tapping it opens `[sobre]` while the `profile` mode (1.2) doesn't exist.
- **MODE**: `HOME`, `PLAYER`, `PLAYLIST`, `LIBRARY`, `LYRICS`, `MONITOR`,
  `STATS`, `CONFIG`, in bold, `bg` over `accent`. Typing a command,
  `CMD`; with the screen locked (§3.2), `LOCKED` over `warn`.
- **⎇ playlist**: the checked-out playlist, in `ok` italic, with `⎇` in `faint`
  and `*` in `warn` only if there is an uncommitted change. With the loose queue (§6.3),
  it disappears if the queue wasn't edited; edited, it is `⎇ detached*`, in the same style, and
  tapping it opens the `:` with `:branch ` already written and the keyboard.
- **temporary**, only while they happen: `⟳ scan 42%`; `⚠ 2`, how many
  files couldn't be read (tapping runs `:messages`, and opening the list
  clears the warning, not the list); and, outside the home and the player, `▶` or `⏸`.
- **context**, on the right: in `library`, the level and how many there are
  (`artistas · 312`; the names are already in the screen's path); in `stats`, the
  period (`7d`, `30d`, `2026`, `all`); in `playlist`, the playlist being compared
  while a diff is open (`vs estrada`). In the other modes, empty.

**Navigation.** Tapping the MODE chip turns the line into
`✕ ▶ home ▶ play ▶ list ▶ lib ▶ lyr ▶ mon ▶ stat ▶ cfg`: the current mode in the
accent chip, the others alternating two dark tones (`deepDark` at 22% over `panel`, and
`surface`), the `✕` over `deepDark`. The echo says `: toque num modo · ✕ fecha`. A tap
on a mode goes there and the line is the modeline again. The `✕`, a tap on the current
mode, back, 5 s without a touch or a touch anywhere else close it; that touch also
does what it was meant to. It fits in 360dp with the default `font`, the words getting
closer, and scrolls sideways with a larger one.

When width runs short, it is the playlist name that gets shortened. Where `deepDark` or
`surface` don't give 4.5:1 with the text (`gruvbox`, `nord`), the segment's background
darkens towards `bg` only until it passes. `⎇`, `⟳` and `⏸` are drawn:
JetBrains Mono doesn't have them.

### 3.2 Touch lock

Tapping the padlock in the tab bar or `:lock` locks the screen: the padlock and the
`LOCKED` chip turn `warn` and the echo shows `-- LOCKED -- segure 🔒 1s` (with the
padlock drawn). Locked, every touch is ignored, the back gesture too.

- **Unlocking**: hold the padlock for 1 s, with a line in `warn` filling up
  below it, on a 48dp target; letting go earlier cancels. Or `:unlock`, which can
  only be typed with a physical keyboard (bluetooth, DeX, Chromebook).
- **What keeps working**: the volume buttons, the headset's controls and those of the
  notification and the lock screen: they don't go through the app's screen.
- `lock_on_screen_off = on` (default `off`) locks when the screen turns off.
- TalkBack finds only the lock, with the action "destravar".
- The lock isn't saved: the app always opens unlocked.

## 4. Modes and numbering

Fixed numbering, but reorderable by the user in `modes.toml`
(`ishell-core/config`, the same "versioned copy, one parser per
platform" strategy as the rest of the mode definition — [`docs/android.md`,
section 6](android.md#modos-unidade-de-organização-da-ui)):

| Token | Mode | Version |
|---|---|---|
| `1` | ishell (home) | 1.0 |
| `2` | player | 1.0 |
| `3` | playlist | 1.0 |
| `4` | library | 1.0 |
| `5` | podcast | 1.1 |
| `6` | lyrics | 1.0 |
| `7` | monitor | 1.0 |
| `8` | stats | 1.0 |
| `C` | config (scratchpad) | 1.0 |
| `9` | radio | 1.1 |
| `0` | profile | 1.2 |
| to be defined | circle | 2.0 |
| `J` | jam | 2.x (ephemeral) |

The tab bar only shows the modes that exist in the installed version — that is
why [`07-monitor.png`](design/07-monitor.png) and
[`08-stats.png`](design/08-stats.png) end at `8`. **`C` always comes
after the last mode, as a lowercase `c`** in the same style as the numbers
(`dim`, same spacing); open, it gets the `accent` background like any active
mode (stage C1, [`c1-config.png`](design/c1-config.png) — replaces the
earlier rule of only showing up while open). Tapping the `c` runs `:c`. A mode
with something new gets an urgency dot in `warn` attached to its number, seen
in [`04-library.png`](design/04-library.png) and
[`05-podcast.png`](design/05-podcast.png) as `5•` — the same role as i3's
urgent workspace.

Navigation: the back button/gesture leads to mode `1`, except inside an artist or
an album of the library, where it goes up one level (§6.4); from mode
`1`, back leaves the app ([ADR 0005](adr/0005-defaults.md)).

Every mode also opens by name, `:home :player :playlist :library :lyrics :monitor
:stats :config`, and by its short name in the modeline's navigation (§3.1), `:list :lib
:lyr :mon :stat :cfg`, with the same arguments (`:lib add`, `:stat month`). The one
exception is `:play`, which plays: the player is `:player` or `:2`.

### Tab bar

It sits at the top, in every mode: flush with the edge of the screen with
`fullscreen = on` (the default), right below the system bar with `off`. It is
26dp tall and has a border below it.

- **Left**: only the tokens of the modes, `1 2 3 4 6 7 8 c`, with the current one in `bg`
  over `accent`. The mode's name is in the modeline.
- **Right**, separated by `·` in `faint`: the padlock (§3.2), the media
  volume (follows the physical buttons; tapping it opens the system's volume
  panel) and, only with `fullscreen = on`, the battery and the clock, which the system
  bar no longer shows. Drawn icons, in `dim`.

When width runs short, the text shrinks by up to three sizes and, if it still doesn't fit, the
battery goes. Nothing is cut off.

Besides typing `:N`, the bar changes modes by touch. Every change runs the same
`:N` as the command, so the echo (`: 2`) and the TalkBack announcement ("modo player")
are identical to those of the typed command.

- **Tap on a number**: goes to
  that mode. Only the touch area grows, never the drawing: ≥44dp per item
  (the row height in `comfortable`, and a width extended symmetrically
  around the number). Where the extended areas of neighboring numbers
  overlap (narrow numbers 6dp apart), the number with the nearest
  center wins. Each number has the `contentDescription`
  "modo N, label" (e.g. "modo 2, player"), the tab role and the selected
  state on the current mode.

### Gestures

- **← → anywhere on the screen**: `←` goes to the next mode,
  `→` to the previous one, cycling only through the implemented modes (from the last
  back to the first and vice versa). The `c` stays out of this cycle: the drag
  never leads to mode `C`, and from it `←` goes to `1` and `→` to the last
  mode. It counts as a drag from 56dp of
  distance, or from 24dp in a fast gesture (≥800dp/s); below that it is treated
  as a tap, so that a trembling finger doesn't change modes.
- **Where ← → means something else**: on the player's cover it skips the track (§6.2),
  on the progress it seeks, and whatever scrolls sideways scrolls (the modeline's
  navigation, §3.1). In a picker and over the open `:` line it changes nothing behind
  them, and in the full-screen visualizer it skips the track. The edges of the screen
  belong to Android's back gesture: a drag that starts inside the system's gesture
  insets is never a swipe, and the app doesn't ask for system gesture exclusion.
- **↕** scrolls, except in the player, where it is the volume (§6.2). The
  swipe `↑` on the echo line opens the `:` input.
- **Holding first** is for a row's own gestures: in mode `3`'s queue, hold and drag
  `↕` to reorder or `←` to remove (the action row below does both too).

## 5. Panes

Each pane is a box with a 1px border (`border`) and an i3-style
label, always in the top left corner of the border itself, in lowercase `dim`
(`cava`, `queue`, `lyrics`, `monitor`, `preview`, `theme`, `look`, `jobs`,
`output`, `levels`, `waveform` — one per pane, in all the mockups).

Each pane has **a single destination**:

- **↗** — opens the mode that the pane summarizes. Seen in
  [`06-lyrics.png`](design/06-lyrics.png) (mini now-playing with `2 ↗` to
  go back to the player). By the same principle, tapping the cover/album in mode
  `ishell` opens the `player` mode.
- **⤢** — zooms the pane itself to full screen, without changing modes.
  Seen in the corner of the `cava` pane in [`02-player.png`](design/02-player.png)
  (opens [`02b-viz.png`](design/02b-viz.png)) and, for the way back, as `↙` in the corner
  of the full-screen visualizer. `:viz full` opens the same zoom in any mode,
  including `player`, which has no button for it; the `⤢` echoes `: viz full`.
  `↙` and back close it and show the mode from before; going to another mode closes it too.

**A pane only grows if it has more content to show.** A list with
more items than fit goes down to the footer; a short one stops at its last item, and
below it the wallpaper shows. Nothing is stretched to fill the screen, and
a pane with nothing to show (the `preview` with no selection) doesn't appear.

### 5.1 Shared touch components

General rule: **every `:x` command has a touch equivalent, and every touch
echoes the equivalent command** on the echo line (the same principle
as the TalkBack item of section 8 — the echo is always the real effect, never the raw
text of the gesture). Four components cover most of the app's
lists/choices; all four exist as reusable `@Composable`s in
`ui/components/` (Compose `foundation`, without `material3`):

- **`PlayingIndicator`**: a 3-bar mini equalizer, it replaces the old
  static `▶`/`■` glyph on every row that marks the playing track — queue
  (mode `3`), library (mode `4`), `queue` (mode `1`) and, in the future,
  podcast (mode `5`). Playing:
  animated bars in `accent` (they bounce); the animation respects the
  system setting "remove animations" (`ValueAnimator.areAnimatorsEnabled()`),
  falling back to a fixed height when it is off. Paused: bars **still**
  and in a faded tone (`faint`), it doesn't disappear — distinct from "nothing playing", where
  the indicator simply isn't drawn.
- **`ScrollIndicator`**: a thin 3dp bar on the right edge of every scrollable
  list — track in `surface`/`border`, thumb in `accent` — it only appears
  when the content exceeds the visible area (`LazyListState.layoutInfo`).
  Used in every column of `library` (artists/albums/tracks) and in
  panes `[2]`–`[4]` of `playlist` (queue/playlists/commits).
- **`RofiPicker`**: an overlay for every choice among options — named in
  reference to i3/linux's `rofi`, the same role of a modal launcher. Darkened
  background; pane with a 2dp border in `accent`; title bar in
  `accent` with `✕` to close; optional context header (pixel cover
  + title + `artist·album·duration`); filter field with the `›` prefix and a
  block cursor (approximate — the public API of `BasicTextField` doesn't
  expose a real block cursor); option rows with a ≥44dp target (in the
  `selection` color when selected); footer with tappable chips (e.g.
  `[↵ escolher]`/`[esc fechar]`, text configurable per call) and, below
  them, a caption in `faint` with the equivalent command (e.g.
  `= :add-to road-trip`). It closes with the system's back, a tap outside the pane,
  or the `esc` chip; the filter field only opens the keyboard when the picker has
  a text field. The rows scroll, with the `ScrollIndicator` when they don't fit, and the
  list opens with the current one in view; every list filters as you type. With little
  height (landscape with the keyboard open) the footer gives its place to the rows. Uses: a playlist's `⋯` menu, `+ nova playlist…`,
  `+ adicionar a…` (section 6.3).
- **`Stepper`** (`[−] value [+]`, targets ≥44dp even with the box drawn
  smaller; `ui/components/Stepper.kt`): tap = one step, hold = repeats with
  slight acceleration, the side at its limit in `faint`. Used in the `config` mode (§6.9).

## 6. Modes

### 6.1 `ishell` (home)

Mockups: [`01-ishell.png`](design/01-ishell.png) and, with the bars,
[`01c-ishell-bars.png`](design/01c-ishell-bars.png). A "now" panel: only what
is happening at the moment, so as not to clutter the home with the other modes. From
top to bottom, each pane with the height of its own content:

- **`now playing`**: 80dp cover (key `cover`), title, `artist`/`album`/
  `time`/`codec`/`queue` and, on the right, the 32-column ASCII logo (§9).
  The logo only uses space that no text wants: with a long title or a
  narrow screen it shrinks from 108 down to 84dp and, below that, disappears — it never cuts
  or pushes the text. Tapping it opens `[sobre]` (echo `: about`, §6.9).
  Below the metadata, the strip of swatches with the 8 central tokens of the
  current theme (`panel`, `border`, `dim`, `fg`, `accent`, `accent2`, `deep`,
  `selection`), `neofetch` style, drawn from `IshellTokens`;
  it is not a palette extracted from the cover.
- **`cava` | `queue`**, at most 228dp, the height of the mockup. `queue` has
  a past and a future: the last 2 tracks heard in `faint`, with how long ago
  on the right (`12m`, `1h`, `3d`); the current one in `accent` with the
  `PlayingIndicator`, between two dashed lines in `border`; the next ones;
  and, on the last line, `+N · mm:ss`: how many do **not** appear and how long they last
  (only `+N` if the duration of one of them isn't known; `fim da fila` when
  they all fit). When height runs short, the ones already heard go first. They come
  from the listening history and only the plays that count (§6.8) get in. Tapping one
  already heard plays it again: it goes back to its entry in the queue or, if it is no longer there,
  comes in right after the current one. Tapping an upcoming one jumps to it. Both
  echo the equivalent command. The rows are one line of text tall,
  as in the mockup — below the 48dp of section 8, a deliberate exception.
- **`lyrics` | `monitor`**: `lyrics` shows the current line in the chosen
  `lyrics_style` (§6.6), whole (it wraps if needed and, if it still doesn't fit, gets
  smaller) and centered, with the ones already
  sung above in `faint` and the next ones below in `fg` and `dim`, only those that
  fit whole; with no lyrics, `sem letra` in `faint`; plain lyrics show the
  first lines in `dim`. Tapping opens mode `6`. `monitor` summarizes mode
  `7` (§6.7) in four lines, technical ones only: `cpu`, `buf`, `jobs` and `out`
  (`speaker · ~82 ms`). It is read at 1 Hz, only with the home on screen, and doesn't capture
  audio. Tapping opens mode `7`.
- **`playlist · git`**, full width and informational only. Line 1:
  `* <branch>` in `accent` and, with a change in the worktree, `● +A −R` in `warn`
  followed by `· autosave em Ns` (countdown) or, with autosave
  off, `· não commitado · :commit`, in `faint`. Line 2: the last
  commit, `<hash> +A −R · <time> · N branches · M faixas`. With the loose queue
  (§6.3) there is neither commit nor autosave: line 1 is
  `sem playlist · :branch <nome> para salvar`, in `dim`, or, if it was
  edited, `não salvo` in `warn` and `· :branch <nome>` in `faint`; line 2,
  only the counts. Tapping opens mode `3` (echo `: 3`).

The rest of the screen is wallpaper. The home only scrolls if the screen is too short for
the chosen `font`.

In portrait with less than 560dp of usable height, the distance between the panes drops
to 8dp. The text of the `playlist · git` pane shrinks by up to three sizes
before cutting, so that `:commit` fits whole.

**Landscape**: two columns, `now playing` and `playlist · git` | the other
four. It fits without scrolling in 360dp of height; for that `now playing` loses the
strip of swatches.

The identity header (avatar, backup, `0:profile ↗`) belongs to 1.2, along
with the `profile` mode ([`docs/roadmap.md`](roadmap.md)).

### 6.2 `player`

Mockups: [`02c-player-bars.png`](design/02c-player-bars.png) and [`02b-viz.png`](design/02b-viz.png).

[`02-player.png`](design/02-player.png) is the old design. In the new one, only the
`next` line differs from the app: the volume left it.

**No color palette extracted from the cover** (the pixelated cover is decorative, it doesn't
feed the screen's theme). Everything centered and floating over the
`player_wallpaper` (§2, by default `cava`), without a `cava` pane of its own. From top to bottom:

- **Cover** in a 2dp frame in `accent`, up to 80% of the width, with dark
  lines on top like an old TV, `● now playing` interrupting the top
  border and the position in the queue (`1 / 14`) the bottom one. Playing, the `●` is in
  `ok` with a light glow, fading to 35% and back every 2.4 s (always lit with "remove
  animations" on); paused, it stands still in `faint`. Dragging sideways
  changes the track, and the echo also shows the gesture, with the command in `ok`
  (`: next ← swipe na capa`). Dragging up or down, on the cover or anywhere else on
  the player, changes the volume.
- **Title** in bold `accent`, `artist · album · year` and
  `mp3 320k 44.1k · plays 9`, centered on a `panel` background.
- **Progress** in `■`, with the times at the ends; tapping or dragging seeks.
- **Buttons** previous, play/pause and next, with drawn icons. The middle
  one is wider, in `accent`.
- **`next` line**: `next <track> · ⇄ off · ↻ all`. The volume is in the tab
  bar.

When height runs short, it is the cover that shrinks. In landscape it goes to the left and
everything else to the right; it fits in 360dp of height with the default `font` and,
with a larger one, the right column scrolls instead of cutting.

[`02b-viz.png`](design/02b-viz.png) is the full-screen visualizer (through the
`⤢` of the home's `cava` pane, or `:viz full` in any mode): a header with title/artist/time and a `↙` target for the way back; inside the
pane, a state label (`viz · mirror · auto gain`) and a frequency range
(`30 Hz – 16 kHz · log`); a style selector (`bars`, `blocks` — icon
▁▃▅▇, bars drawn with Unicode block characters (▁▂▃▄▅▆▇█), like
`cava` in a terminal —, `mirror` selected, `wave`); footer hint
`rotate for landscape · ← → skip · ↕ sensitivity`.

### 6.3 `playlist`

Mockup: [`03-playlist.png`](design/03-playlist.png). `lazygit` style, with the panes numbered `[1]`–`[4]`:

- `[1]` header: current playlist (`daft-mix *`) and remote reference
  (`↓2 @ana/road-trip`).
- `[2]` **queue = working tree**: rows with a `+`/`-` prefix for
  added/removed (color `ok`/`err`), diff count in the corner (`+2
  -1`), playing track marked with `PlayingIndicator` (section 5.1, replaces
  the old `▶`). Below the list, a single-line **action row** (see
  [`03b-actions.png`](design/03b-actions.png)): `▶ tocar · ↑↓ mover · +
  adicionar a… · ✕ remover`, acting on the selected item and echoing,
  respectively, `:play`/`:mv up`/`:mv down`/`:add-to <target>`/`:rm`.
  `ScrollIndicator` (section 5.1) on the edge of the list when it exceeds the visible
  area.
- `[3]` **playlists = branches**: current playlist marked with `*`, track
  count on the right; the pane's header with a `[+ nova]` button and `⋯` per
  row (see [`03d-playlist-menu.png`](design/03d-playlist-menu.png) and
  [`03e-new-playlist.png`](design/03e-new-playlist.png)):
  - **`⋯`** opens a `RofiPicker` titled `<nome> · N faixas` with `abrir`
    (checkout), `renomear`, `duplicar`, `apagar`. `apagar` requires a
    second tap to confirm ("toque de novo para apagar") and echoes
    `:delete!`; the equivalent command of each action appears in the picker's
    caption.
  - **`[+ nova]`** opens a `RofiPicker` with two options — "criar a partir
    da fila" (echoes `:branch <nome>`, asks for the name in a second step) or
    "criar vazia" — followed by a name field. A duplicate name shows
    the `DuplicateName` error in the echo area **without closing the picker**.
  - **`ScrollIndicator`** (section 5.1) in this one and in the commits column `[4]`
    when they exceed the visible area.
- `[4]` **history = commits**: short hash in `selection`, message,
  relative time.
- Bottom contextual pane, which changes with the selection: in the state captured
  by the mockup, a track is selected and the pane shows a **preview**
  (cover + metadata + `state: added, not committed`).
- For a **playlist** or **commit** selection (not captured in a PNG, but
  present in the interactive canvas), the pane becomes a **diff**: title
  `diff · <current>..<selected>` for a playlist, or `commit <hash>` for a
  commit; lines `+ track` in `ok`, `− track` in `err`; a final line in
  `faint` with the selection's context (`11 unchanged`, `merged from
  road-trip`, `playlist created`). Selecting the current playlist itself
  shows `no changes vs itself`.
- **Heights**: in portrait the queue gets everything the others don't use, down to
  the footer (a short queue stops at its last item); `playlists` and `commits`
  take 19% of the height. The contextual pane only exists with something selected and
  has the height of its content, at most 40% (a larger diff scrolls inside it).
- **Automatic saving by default**: with an active playlist and a dirty
  worktree, the commit happens by itself, grouping the changes — it fires after mode `C`'s
  `autosave_interval` (30s by default) without new edits, on leaving mode `3`, on switching playlists (before the
  checkout) and when the app goes to the background; message in the core's own
  automatic format (`+N -M`). A burst of edits produces a single
  commit; a change that leaves no balance (e.g. adding and removing the same
  track before the commit) produces no commit at all. Playing from the library with a dirty
  queue also commits first and only then detaches the playlist — without the
  `E37` echo. The timer also starts when
  the app opens with pending changes and when `autosave` is turned on; turned off,
  nothing is committed by itself, at any of those moments. The manual `:w` (or `:commit`)
  and the `E37`/`E32` block still exist as an optional
  mode (`autosave = off` in mode `C`, section 6.9).
- **Loose queue** (no playlist checked out): playing from the library detaches the
  playlist, which stays at its last commit. Changes made in the loose queue never
  go back to it; only `:branch <nome>` saves them, in a new playlist. The loose
  queue remembers, also between launches of the app, whether it was **edited by hand**: a track
  added, removed or moved. Playing from the library, skipping, changing tracks and
  replaying one already heard (§6.1) don't count.
  - **Unedited**: playing something else from the library or `:co <playlist>` replaces the
    queue directly.
  - **Edited**: `E37: fila não salva · :branch <nome> ou !`.
    Tapping again within 5 s, or `:co!`, discards it.
- `:checkout` is the same as `:co`, as `:commit` is of `:w`.

### 6.4 `library`

Mockup: [`04-library.png`](design/04-library.png), updated in
[`04b-library-refb.png`](design/04b-library-refb.png). `ranger` style:
navigation columns (breadcrumb `~/music/Daft Punk/
Discovery` at the top; left column = albums of the current artist, right
column = tracks of the selected album). Selection uses the `selection` token
(`#f5c26b`, text `#0f1419`) — seen on the track `Digital Love`. Playing track
marked with `PlayingIndicator` (section 5.1) and title in `accent`, in place
of the old `▶`. `ScrollIndicator` (section 5.1) in the album and
track columns when they exceed the visible area. Bottom `preview` pane with cover,
duration/codec, play count and date, identity status (`mbid ✓`) and
`[+ adicionar a…]` (opens the "adicionar a…" `RofiPicker` described below,
for the track in the preview). Footer: `back: up a level · tap: open ·
hold: queue`.

The columns have the height of their own rows, up to the limit of the screen, and the
`preview` only appears with a track selected. In landscape it is the third
column, and the root lists the artists in two columns, read from left to
right.

**Going up.** A tap on the upper level, be it its column on the left or the path at the
top, goes up one level, and so does Android's back, until the root; there, back leads to
mode `1` as everywhere (§4). The upper column opens where it was.

**Scan.** The library keeps itself up to date: it looks for changes when the app
opens or comes back to the front and, while it is open, when MediaStore says its
audio changed (notices are gathered for 2 s). It shows as `⟳ scan N%` in the
modeline; if nothing changed, nothing shows. `:scan` (or `:rescan`) looks at
everything now, and tells its progress in the echo too.

It is incremental. Listing the files (address, size, modification time) is cheap
and comes first; a source that looks as it did in its last scan is left alone. In one
that changed, only the new or changed files are opened. MediaStore already has the
tags in its columns; only the files of an added folder are opened for them. A folder
that can't be listed (its card is out) keeps what it had.

**Audio hash and genres.** Both take reading each file, so they are left out of the
scan: once it ends, the job `audio hash` (§6.7) reads the files that don't have them
yet, one at a time, first the ones the playlists, the queue and the history need. A new
scan stops it, and it goes on afterwards from where it was. The hash is of the audio alone,
so another name or other tags don't change it. A file without one (a format the core
doesn't know, a damaged file) stays without it, and nothing is said.

**Missing tracks.** A track whose file is gone stays in the playlists as unavailable.
When a file comes in that is certainly it (same MBID, audio hash, or a single one with the
same tags or in the same place), the core links it by itself, and the scan's echo says so:
`: scan +1 ~0 -1 · 1 religada`. When more than one could be, none is chosen:
`· 1 em dúvida, :relink`.

`:relink` opens a `RofiPicker` with the missing tracks, those of the queue and the playlists
first: title, artist, album and duration, what needs it (`na fila · 2 playlists · 14 plays`)
and how many candidates it has (`2 candidatos`, `sem candidatos`). Tapping one shows its details,
where it was, if that is known, and its candidates, the most likely first, or `nenhum candidato na
biblioteca`. Each candidate is two lines: its path; then its format and rate, only what differs
from the missing track (duration, title, artist, album), and why it is there (`mesmo áudio`,
`mesmas tags`, `mesmo título`…). No line wraps, and a long path loses its beginning (`…`), not
the file's name. Tapping a candidate links it, in every
commit and in the history, and goes back to the list. `esc` goes back one step.

**Roots.** Root 1 is always there: the device's music as MediaStore lists it,
`Music/` and the rest. `:library add` opens Android's folder picker and adds one more,
on the device or on a card; the app keeps a permission to read that folder only.
`:library ls` lists them, numbered, and `:library rm <n>` takes one out of the library
and gives its permission back: the files stay, and its tracks stay in the playlists as
unavailable until they are found again. `:add-folder` and `:sources` still work, as
`:library add` and `:library ls`.

**`+ adicionar a…`** (see [`03c-add-to.png`](design/03c-add-to.png)),
reachable from the queue (mode `3`, action row) and from the library's preview
(mode `4`): a `RofiPicker` with a context header (cover + track) and the options
`fila (tocar depois)`, each existing playlist (the active one marked with `*`), and
`+ nova playlist…`. Choosing the queue or the active playlist writes directly to the
worktree (`QueueController.queueAddRecording`, already supported); choosing
another playlist or "criar vazia" goes through `PlaylistOps`
(`queue/PlaylistOps.kt`), whose only implementation today
(`UnsupportedPlaylistOps`) echoes `requer ishell-core atualizado` — the
current `ishell-core` doesn't insert into a playlist that isn't checked
out, nor creates an empty playlist with no source, without touching the worktree or the
active checkout; see section 12.

### 6.5 `podcast`

Mockup: [`05-podcast.png`](design/05-podcast.png). Subscription tabs at the top (`[podcast A] 3`, `[podcast B] 1`, `[podcast
C]`, `...`), count = unheard. Episodes pane with a state legend
by glyph: `●` new (`warn` — the mockup uses `selection`, but it is
a state of novelty, not of selection; see section 2), `↓` saved, `◐` started,
`✓` finished (`dim`, faded row). Detail pane of the selected
episode: date, duration+size, download progress bar
(`warn`, same reason), playback speed and `skip silence` toggle, link
`[show notes]`. Action row (`play`/`queue`/speed). The echo shows the
download progress live (`↓ ep.42 38% · 4.1 MB/s · eta 0:12`).

### 6.6 `lyrics`

Mockups: [`06-lyrics.png`](design/06-lyrics.png) (approved layout),
[`06a-lyrics-cursor.png`](design/06a-lyrics-cursor.png) (`cursor` style,
the default) and [`06b-lyrics-typewriter.png`](design/06b-lyrics-typewriter.png)
(`typewriter` style). The PNGs use a substitute font and the old status
line (section 4's is the valid one); the times `1:010`, `1:014`… in `06-lyrics.png`
are a mockup error — the right ones are `1:10`, `1:14`. All lyrics in the mockups,
tests, fixtures and screenshots are invented: **never real song lyrics**.

It opens with `:6`, `:lyrics`, the tab bar's `6`, the circular drag
(between `4` and the way back to `1`) or a tap on the home's `lyrics` pane.

**Layout**, from top to bottom (in landscape, mini now playing and buttons
stacked on the left, the lyrics in the rest):

- **Mini now playing**: cover, title in `accent`, `artist · 1:12 / 5:20`
  and `2 ↗`. Tapping anywhere opens mode `2` (echo `: 2`).
- **Lyrics pane** (2dp `accent` border, like the main pane of
  mode `C`): label `lyrics · synced`, `lyrics · sem sincronia` or just `lyrics` on the
  left; on the right, the origin and the granularity — `lrc · linha`,
  `lrc · palavra`, `tag · linha`, `tag · palavra` or `plain`.
  - **Synced**: the line's time on the left (`faint`, the current one's in
    `accent`), already sung ones in `faint`, the current one highlighted (larger, bold,
    style below), the next two in `fg` and the rest in `dim`. The
    scroll follows the current line near the center; if the user drags
    the list, the automatic scroll pauses and smoothly comes back 5 s after
    letting go. Tapping a line seeks to it (echo `: seek 1:12`, with the
    time written on the line; the seek itself lands exactly where the line
    becomes current with the offset applied). A line without text (instrumental
    pause) appears as `·`.
  - **Plain** (no times): static scrollable text in `fg`, with
    `sem sincronia` in `faint` in the label, so that it doesn't look like a
    synced one that got stuck; a `.lrc` next to the audio takes its place. The offset buttons are disabled (`faint`).
  - **No lyrics**: in `faint`, centered,
    `sem letra · coloque <nome-do-arquivo>.lrc ao lado do áudio` (with the
    file's real name); with no track, `sem letra · nada tocando`.
- **Offset**: `−100 ms` · `offset +N` · `+100 ms`. The middle one (`surface`
  background, `accent` border) shows the user's offset and, tapped, resets it.
  Echoes: `: lyrics offset +100 → +120 ms`, `: lyrics offset -100 → +20 ms`,
  `: lyrics offset 0`.

**Sources and priority** (local only in 1.0, nothing from the network):

1. **`.lrc` next to the audio** — same base name, same folder
   (`faixa.flac` → `faixa.lrc`, name compared case-insensitively).
   Read through the same folder permission the library already uses:
   in a SAF folder, among the children of the audio's folder, through the scanner's
   persisted grant; for a MediaStore track, the file's path
   is mapped to the SAF folder that covers it, if there is one. `READ_MEDIA_AUDIO`
   (API 33+) gives no access to text files, so a library made only
   of MediaStore needs the folder added once with `:library add`
   to see `.lrc`; on API ≤ 32 reading the file directly also
   works. Files above 512 KiB are ignored. All the
   recording's locations are tried, the preferred one first. Opening
   mode 6 searches again, so a `.lrc` just put there shows up.
2. **Embedded synced** — ID3 `SYLT` (with time in ms; `SYLT` in
   MPEG frames is not supported). If the `SYLT` entries are syllables
   (line breaks at the start of the entries), they become timed words.
   A text tag whose content is an LRC also counts as synced
   (taggers often write the `.lrc` in `LYRICS`/`USLT`).
3. **Embedded plain** — ID3 `USLT`, Vorbis/FLAC/Opus `LYRICS` and
   `UNSYNCEDLYRICS`, MP4 `©lyr`.

The tags come from the read the player already does: `PlaybackService` takes the
lyrics entries from the `Metadata` of the audio format selected in
ExoPlayer (Media3 keeps `USLT`/`SYLT` as `BinaryFrame`, `©lyr` as a
`USLT` `TextInformationFrame` and the Vorbis comments as `VorbisComment`)
and hands them to the app in the same process; the app decodes them
(`EmbeddedLyricsDecoder`). No file is opened twice, no new
library. Online search (LRCLIB) is left for 1.1
([`roadmap.md`](roadmap.md)).

**LRC parser** (`LrcParser`, pure Kotlin, no Android, documented so it can
move to `ishell-core` later): `[mm:ss]`, `[mm:ss.x]`, `[mm:ss.xx]`,
`[mm:ss.xxx]` (also `:` before the fraction; minutes with up to 3 digits);
several marks per line (`[00:12.00][01:30.00]text` becomes one line per
mark, sorted stably); `[offset:±ms]`; `[ar:]`, `[ti:]`,
`[al:]`, `[length:]` (other `[xx:…]` tags ignored); per-word time
of enhanced LRC (`<00:12.50>word`, text before the first mark starts
at the line's time, a final mark without text closes the last word; in a
line with several marks, the word times follow each copy);
a line with a mark and no text becomes a pause; CRLF/CR/LF; UTF-8/UTF-16 BOM;
UTF-8 with a fallback to Latin-1; invalid lines (`[00:75.00]`,
`[refrão]`, loose text) ignored one by one, without bringing the file down. A
`.lrc` with no time mark but with text becomes plain lyrics.

**Current line and offset** (`LyricsTimeline`): a line is current from
`position + offset ≥ time` — a positive offset brings the lyrics forward (same
convention as LRC's `[offset:]`). Before the first line there is no current
line; after the last, the last one stays; lines with the same time: the
last of them in the file is the valid one. The effective offset is the `.lrc`'s `[offset:]`
**added** to the user's. The user's is saved **per recording** (recording
id) in the app, in `files/lyrics_offsets.tsv` (atomic write, like
`config.toml`), never in the `.lrc`; it comes back by itself when the track plays
again, applies to every copy of the same recording and stays within ±30 s.

**Style of the current line** (`[look] lyrics_style`, section 6.9):

- **`cursor`** (default, 06a): `> ` before the current line in `accent`,
  bold, with a blinking `█` at the end; the other lines indented by the
  width of `> `.
- **`typewriter`** (06b): the current line fills from left to right,
  from `faint` to `accent`, following the time of each word; the cursor
  goes at the tip of the fill as an inverted block over the next
  character (so the line doesn't move while it fills) and becomes `█` at the end
  when it finishes.
- **Fallback**: with `typewriter` and lyrics **without** per-word time, it uses
  `cursor` automatically — it never fills by interpolation. The corner of the
  pane says `linha` or `palavra`, so it is clear which one applies. In
  lyrics with per-word time, a line that has no per-word time
  is also drawn as `cursor`.
- **Remove animations** (system animation scale 0): the `█` stays fixed
  and `typewriter` fills word by word, without a continuous transition; the
  automatic scroll jumps instead of sliding.

`typewriter`'s continuous fill only runs frame by frame while
the track plays and the style is active; stopped (or with `cursor`), the app only
recomposes on the normal position updates.

**Commands** (touch and typed command echo the same text):

| Command | Effect |
|---|---|
| `:6`, `:lyrics` | opens mode `6` |
| `:lyrics offset +N` / `-N` | adds `N` ms to the user's offset (echo `: lyrics offset +100 → +120 ms`) |
| `:lyrics offset N` | sets the offset (`0` resets; echo `: lyrics offset 0`) |
| `:seek m:ss` | seek; tapping a line echoes the same |

Without synced lyrics, `:lyrics offset` echoes in `warn`
`: lyrics offset +100 · sem letra sincronizada` and changes nothing.

### 6.7 `monitor`

Mockup: [`07-monitor.png`](design/07-monitor.png). The look of the monitor is
inspired by btop (braille graphs and block meters); none of its code,
font or images is here. It solves the first gap of
`docs/roadmap.md`. It opens with the tab bar's `7` (between `6` and `8`,
inside the swipe ← →), `:7`, `:monitor` or through the home's `monitor` pane. On
entering, the echo counts the jobs: `: jobs · 1 run · 3 done` (with `· 1 wait` in the
middle only when one is waiting). It is the same count as the `jobs` pane's, and the
two change together until another echo takes the place.

General rule: only what the app really knows appears. What can't be
known becomes `—`; nothing is looked up on the network and nothing is read through a hidden API.

Panes like those of `stats` (square corners, 1px `border`, `panel` background),
6dp from each other, with the label in `faint` 10sp and the keys in bold
`accent`. From top to bottom:

- **`audio · 30s`**: the peaks of the last 30 s, mirrored around the
  center, on a grid of dots (2×4 cells, like braille) that is **drawn**
  — never braille characters, which the font may not have. The color changes with the
  distance from the center: `deep` → `accent2` → `accent` → `ok` (at 25%, 50% and
  70% of half the height). It is the pane that grows: it takes the screen's leftover. In the
  corner, the track's `fmt`; below, `−30s · −15s · now`. Until the 30 s
  fill up, the part without data shows a dotted baseline in
  `faint` at the center. Paused, the graph
  stops where it was.
- **`levels`**: RMS of each channel over the last 300 ms, from −60 to 0 dB, in
  `■`: `ok` up to 60%, `warn` up to 85%, `err` above. In the corner, `rms` of the two
  channels and `peak` (the largest sample), over the same window. With no audio going through,
  everything off and `—`.
- **`track · <title>`**: `codec` and `fmt` come from Media3's `Format`.
  `cbr`/`vbr` only appear when the MP3's first frame says so (`Info` or
  `Xing`/`VBRI`). `rate` is the `Format`'s bitrate in kbps (`320k`); without it
  (FLAC, for example), it is the average size × 8 ÷ duration, with `~`. The bits
  (`16b`) only when the format reports them — MP3 and the like have none. `mbid` and
  `acoustid` say whether the **file** carries the identifier: `✓ tag` in `ok`,
  or `—`. The online AcoustID lookup is left for 1.1.
- **`output`**: `media3→track→<route>`, with the real route
  (`AudioTrack.getRoutedDevice()`): `speaker`, `wired`, `bt`, `usb`; any
  other is `—`.
  - `latency ~82 ms` is the distance between the frame the mixer has already consumed
    (`playbackHeadPosition`) and the one coming out of the speaker
    (`AudioTrack.getTimestamp()`), both public APIs. It covers mixer, HAL and
    device, and not Media3's own buffer. It is not the estimate that the
    visualizer compensates for (section 7). Without a valid timestamp, `latency —`.
  - `buffer ■■■■■□□□ 32s` is what is loaded **ahead** of the position
    (`bufferedPosition − currentPosition`), with the 8 `■` relative to Media3's
    target for a local file (50 s). Dropping is normal: Media3 loads
    up to the target and only loads again when it is almost at the end.
  - `cpu` is the app process's usage divided by the number of cores, with
    the last 12 s in dots, on a scale of 10, 25, 50 or 100% (the first
    one where everything fits).
  - `bat` is the battery drop of the **device** in %/h (Android doesn't give that of
    a single app). It appears after 5 minutes of samples, adding up only the
    time with mode `7` or the home on screen; before that, or if the gauge
    hasn't moved, `bat —`.
    Charging, `bat +`.
- **`jobs`** (2dp `accent` border): the background jobs the
  app really has: `library scan`, `audio hash`, `lyrics load`, `playlist autosave`,
  `history checkpoint` and `history record`. `id` is a sequential number.
  Order: `run`, `wait`, `done`, newest first; of each type only
  the last finished one stays. `run` in `ok`, `wait` in **`warn`** (never in `selection`'s
  yellow, section 2) and `done` in `dim`. The 6-cell bar follows the
  percentage: `ok` running, `deep` finished, `faint` dots waiting.
  The rows have section 8's list height (44dp), not the mockup's 32dp,
  because they are touch targets. Below, the totals: `1 run · 1 wait · 5`.
  - `hold :kill`: holding a row is equivalent to `:kill <n>`. Only
    `library scan` and `audio hash` can be stopped (echo `: kill 3`; the row becomes
    `done` with the percentage it reached, and what already entered the library stays). The
    others answer `: job 4 não pode ser parado`, in `warn`, because
    interrupting them would lose data or save nothing.

`audio` and `levels` use the same PCM capture as the visualizer (section 7),
without a new permission, but don't depend on it: they work with `viz off`. The
capture only runs with mode `7` on screen, at 10 Hz; the rest is read at 1 Hz, and
off screen everything stops.

**Landscape**: two columns that fit without scrolling in 360dp of height: `audio`
over `jobs` | `levels` over `track` and `output`. `jobs` has 24dp rows,
without the totals line (the echo already says it), and scrolls inside its own pane when
it goes past 45% of the height.
In portrait, if there isn't enough height for `audio` to have 120dp, the whole screen scrolls.

### 6.8 `stats`

Mockup: [`08-stats.png`](design/08-stats.png) (the current tab bar
applies, section 4, not the PNG's). It solves the second gap of
`docs/roadmap.md`. It opens with the tab bar's `8` (which sits between `6`
and `c` and is part of the swipe ← →), `:8` or `:stats`. On entering, the echo sums up
the day: `: 31 plays today · 2h14 · streak 6d`.

From top to bottom, as in the mockup:

- **Period**: `week` (last 7 local days, today included), `month`
  (last 30), `<year>` (the current calendar year; the label is the year itself and
  turns over by itself at New Year) and `all` (the whole history). The active one has a 2dp
  `accent` border over a light tint of `accent`; the default is the year. Tapping
  echoes `: stats month` etc. The period changes `totals` (except `trend`),
  `top`, `by hour`, `playlists · git` and `mais puladas` — not the heat
  map — and is kept in the session (rotation and process death), not in
  `config.toml`.
- **`totals`**: `time` (the period's raw time: `412h`; below 1h,
  `42m`), `plays` (only those that count, with the daily average: `6830 · 19/d`),
  `streak` (`6d · best 41`, always over the whole history) and `new` (`1104
  tracks`: recordings whose first counted play fell in the period).
  - The average divides by the days of the period that have already gone by; in `all`, since
    the first day with a play. Less than half a play per day is `<1/d`.
  - `trend`: the time listened in each of the last 26 weeks, the same
    columns as the heat map's (the last one is the current week, partial), in
    `accent2`. One 2×4-dot cell per week, drawn, relative to the
    week with the most time; a week with nothing is just the base in `border`.
  - In the corner, the time against the equivalent previous period: `vs 7d
    antes`, `vs 30d antes` or `vs 2025`, with `▲ 18%` in `ok` or `▼ 35%` in
    `warn` (0% without an arrow). The year compares with the previous year **up to the same
    date**. In `all`, or with no data in the previous period, nothing appears.
- **`listening · last 26 weeks`** (`accent` border): 7 rows (days) × 26
  columns (weeks; 52 in landscape), the column on the right is the current week,
  the first day of the week follows the device's locale and the future days
  of the current week are empty. It doesn't change with the period. The color comes from the
  time listened on the day (`listening_ms`, raw time): `surface` with nothing, and
  3 levels relative to the largest day of the visible window (each one, a third
  of it) — `deepDark`, `deep` and `accent`. Beside it, the days of rows 2, 4
  and 6 (`seg qua sex` in pt-BR); below, each month at its 1st day and, on the
  next line, on the right, the legend `menos ■■■■ mais`. Tapping a day
  echoes `: 12 dez · 1h40 · 23 plays`. Day and month names follow the device's
  locale (abbreviated, lowercase, no period); the legend is in Portuguese
  or, in the other languages, `less`/`more`.
- **`top · artists albums tracks`**: the active one in `fg`, the others in
  `faint`. 5 rows with a `■` meter relative to the first, which is
  `accent`; the others are `deep`; the count in `dim`. Tapping the title
  cycles `artists → albums → tracks` and echoes `: stats top albums`. Tapping
  a row opens the artist or the album in the library (a track opens its
  album with the track focused) and echoes the path the library shows at the top
  (`: ~/music/Artista/Álbum`). Plays of files that left the library
  appear by the tags recorded in the play, but open nothing: they echo
  `: arquivo não está mais na biblioteca` in `warn`.
- **`by hour`**: 24 solid bars with the **time listened** per local
  starting hour (`0h 6h 12h 18h 23h` below), in a gradient from `deep` to
  `accent2`, or to `accent` in the hours above ⅔ of the largest; below ⅓,
  only `deep`; an hour with nothing is a `surface` dash. In the corner, `pico 22h`, the
  hour of the highest bar. Tapping a bar echoes `: 22h · 41 plays ·
  2h10`. It is the pane that takes the screen's leftover.
- **`playlists · git`**: `commit` and `branch` (playlists created) with
  `■` meters relative to the larger of the two, and `diff +A −R faixas`, with
  `+` in `ok` and `−` in `err`. The core also counts merges, which don't appear:
  there is no way to make one yet.
- **`mais puladas`**: up to 4 tracks that the user skipped 2 times or more
  before they counted as a play, with a bar of dots relative to the first
  and `×14` in `warn`. Tapping opens it in the library, like `top`. With none,
  `nada pulado` in `faint`.

**Which graph to use** (across the whole app):

| Language | Used for | Examples |
|---|---|---|
| Braille | signals that change over time | audio, cpu, trend |
| Solid bars | static distributions with an axis | by hour |
| ■ meters | quantities | levels, buffer, top, git, progress, volume |
| ishell language | music | cava, pixel cover, lists |

btop elements belong to metric modes; music modes stay with the ishell language.

**Landscape**: two columns that fit without scrolling in 360dp of height: the
periods, the 52-week map and `totals` | `top` and `by hour` side by side,
over `playlists · git` and `mais puladas`. The nine rows on the right share
the height (from one line of text up to portrait's 24dp), the text is one
size smaller, the map's legend moves up to the corner of the pane, `by hour` goes
without the `23h` and the period buttons are ~38dp on a 360dp screen, 44 on taller
ones. It only scrolls if the `font` is too large for the screen. In portrait, it scrolls
when `by hour` would have less than 130dp.

**States**: with no history, the panes appear empty in the same layout
and the echo says `: toque play — o histórico começa aqui`. With `history = off`
it shows what already exists and the echo warns, in `warn`,
`: histórico desligado · :set history=on`. The background is the config's
`wallpaper`, as in any mode other than `player`.

**Data**: the core's queries (`summary`, `new_recordings`,
`listening_streak`, `plays_by_day`, `plays_by_hour`, `top_*`,
`most_skipped`, `playlist_activity`) run off the main thread, only with the
mode on screen: on entering, on changing the period and when a play is recorded
or the playlist changes with the mode open. A quick change of period
cancels the previous load. The device's UTC offset is read once per
load and goes to all of its queries (ranges, map, hours,
streak, today), so that they all agree on where a day starts.

**Commands** (touch and typed command echo the same text):

| Command | Effect |
|---|---|
| `:8`, `:stats` | opens mode `8` |
| `:stats week` / `month` / `year` / `all` | opens mode `8` on that period |
| `:stats top artists` / `albums` / `tracks` | opens mode `8` with that `top` |

Errors in `err`: `E474: Invalid argument: stats fortnight` (unknown period or
`top`, an extra argument) and `E471: Argument required: stats
top`.

**Listening history** (the basis of `stats`). Local and private: it lives in the `ishell-core` database on the device, nothing
leaves it. The core keeps each raw event and decides on reading whether it
counts:

- **Counting rule**: *time is always raw* — every `played_ms`,
  skips included, goes into the time totals; *counts follow
  `counts_as_play`* — a play counts if the track is ≥ 30 s long and at
  least half of it, or 4 min, was heard. A track < 30 s is recorded but never
  counts. Changing the rule is code in the core, without migrating data, and applies to the
  whole history.
- **What the tracker records and when** (`PlayTracker`, in `PlaybackService`,
  not in the UI — it applies with the app in the background): one session per track,
  opened when it *starts playing* (`started_at`; loaded and never
  played records nothing). `played_ms` is the time the audio was in
  fact playing (monotonic clock): pause and buffering don't count, seeking
  forward doesn't count the skipped stretch, going back and listening again does. The session
  ends with an `end_reason`: `completed` (the track played to the end, also the
  last of the queue; with `repeat one` each complete lap is a separate play), `skipped` (only
  when the user skips: next, previous or another chosen track; it is what
  feeds `mais puladas`), `stopped` (interrupted: stop, queue cleared,
  the current track removed from the queue, checkout of another playlist, service
  shut down, app killed), `error` (player error). `context_playlist_id` is the playlist checked out
  when the session opened. A rebuild of the queue that keeps the same
  entry playing doesn't split the session.
- **Recording**: `record_play` off the main thread, in a single, ordered
  queue (`PlayHistoryRecorder`); a failure becomes an echo in `warn`, never a crash.
  Tracks the core doesn't know (not indexed) produce no play.
- **Checkpoint**: every ~30 s the session in progress is written to
  `files/play-checkpoint.txt` (atomic write). When the app opens, a
  pending checkpoint (the app died in the middle of the track) is recorded as
  `stopped` with the checkpoint's `played_ms` and time, and the file is
  deleted. With `history = off` there is no checkpoint, and a pending one is
  discarded.
- **Where it appears**: mode `8` itself (above), the library's preview
  (`plays 9 · last 2d`; `plays 0 · nunca` with no counted play — section 6.4)
  and the player's `track` pane (`1 / 14 · plays 14` — section 6.2). All of them
  count only plays that count and update when a play ends, without
  reopening the screen.

### 6.9 `config` (`C`, scratchpad)

Mockups: [`c1-config.png`](design/c1-config.png) (screen),
[`c4-config-reset.png`](design/c4-config-reset.png) (restore defaults),
[`c5-config-about.png`](design/c5-config-about.png) (`[sobre]`, at the top there only
for emphasis: in the app it is the last section);
[`c2-config-theme.png`](design/c2-config-theme.png) and
[`c3-config-viz.png`](design/c3-config-viz.png) are from stage C2. The PNGs
use a substitute font and the old status line; what applies is the layout and the
colors, and the bars as described in sections 3 and 4. The original
[`09-config.png`](design/09-config.png) (panes `theme`/`look`,
`layout`, `ansi`, `image`, sub-screens) remains as the long-term direction,
not as 1.0 scope.

It opens with `:c`, `:config` or the tab bar's `c`. It is a list in the style
of a `config.toml`: a header with the file's path and the saving
state, and the sections `[look]`, `[playlist]`, `[history]`, `[lock]` and `[sobre]` in a pane with
an `accent` border (`ScrollIndicator` if it scrolls). Each row is `key = value`:

- **choice** (`value ›`): the whole row is tappable and opens a
  `RofiPicker` with the options, the current one marked with `●` (the filter field
  doesn't ask for focus by itself, so the keyboard doesn't open);
- **number**: `Stepper` `[−] value [+]`, the side at its limit in `faint`;
- **boolean**: `on`/`off` inline, the active side in `accent`.

| Section | Key | Values | Default |
|---|---|---|---|
| `[look]` | `theme` | `ishell` / `tokyonight` / `gruvbox` / `catppuccin` / `nord` / `dracula` / `matrix` / `discovery` | `ishell` |
| `[look]` | `density` | `comfortable` / `compact` | `comfortable` |
| `[look]` | `viz` | `bars` / `blocks` / `mirror` / `wave` / `off` | `bars` |
| `[look]` | `cover` | `pixel` / `full` | `pixel` |
| `[look]` | `wallpaper` | `cava` / `mountains` / `system` / `image` / `none`, in every mode except `player` (§2) | `mountains` |
| `[look]` | `player_wallpaper` | `cava` / `mountains` / `system` / `image` / `none`, only in `player` (§2) | `cava` |
| `[look]` | `player_cava` | `on` / `off`, the `cava` over the `player_wallpaper` (§2) | `off` |
| `[look]` | `wallpaper_dim` | 0–90% (step 10), how much `system` and `image` darken (§2) | 40% |
| `[look]` | `lyrics_style` | `cursor` / `typewriter` | `cursor` |
| `[look]` | `font` | 11–17 (step 1), base text size in sp | 13 |
| `[look]` | `panes` | 60–100% (step 5), opacity of the panes' background | 80% |
| `[look]` | `fullscreen` | `on` / `off`, hides the system's status bar (a drag from the top brings it back for a moment) | `on` |
| `[playlist]` | `autosave` | `on` / `off` | `on` |
| `[playlist]` | `autosave_interval` | 10–120s (step 10), the autosave's wait | 30s |
| `[history]` | `history` | `on` / `off`, records the listening history | `on` |
| `[lock]` | `lock_on_screen_off` | `on` / `off`, locks touch when the screen turns off (§3.2) | `off` |
| `[profile]` | `nick` | one word of up to 16 characters, or empty; only through `:set`, with no row on the screen | empty |

**Theme picker** ([`c2-config-theme.png`](design/c2-config-theme.png)):
each row is the name and a strip with the theme's palette, `●` on the current one.
Moving the selection (↑/↓/tab, or typing in the filter) applies a
**live preview** to the whole app, system bars included, without
saving; `↵` or a tap on a row confirms, saves and echoes
`: set theme=<name>`; `esc`, a tap outside or back undoes the preview. The
`theme` row shows the current theme's strip next to the value.

**Viz picker** ([`c3-config-viz.png`](design/c3-config-viz.png)): name and
a static thumbnail of the style (`off` without a thumbnail), `●` on the current one;
confirming echoes `: set viz=<name>`.

**`lyrics_style` picker**: name and a static sample of the style
(`> linha█` for `cursor`, half filled for `typewriter`), `●` on the
current one; confirming echoes `: set lyrics_style=<name>` (§6.6).

**`[history]`** (privacy of the listening history, section 6.8):
`history = on|off` — `off` stops recording (and checkpointing), it doesn't
delete anything; echoes `: set history=off`. Below, `✕ apagar histórico` in
`err` opens the same two-tap confirmation `RofiPicker` as
restoring, already armed, with `playlists, biblioteca e config não são
apagados`; the second tap (`✕ toque de novo para apagar` or `↵ apagar`)
calls `delete_all_history` (all the plays, counted or not) and echoes
`: history clear`. `:history clear` typed opens the same confirmation.

**`[sobre]`** ([`c5-config-about.png`](design/c5-config-about.png)), `neofetch`
style: the 40-column ASCII logo on the left (§9) and, on the right,
`ishell@android`, a dash line, and `version`, `core` (the short hash of the
embedded `ishell-core`), `os`, `theme`, `font`, `library`, `plays` (the ones that
count, over the whole history) and `license`, with the keys in bold
`accent`; below, seven colors of the theme, the repository and `:sponsor · apoiar o
projeto` (only the text: the command doesn't exist yet). If less than 96dp is left
beside the text, the logo goes above it. `:about` opens the config already
positioned here. After it comes only the `✕ restaurar padrões` button in `err`.

**What each key does across the whole app:**

- `density = compact`: list rows with 36dp (44dp in `comfortable`) and
  half the spacing between/inside the panes. Buttons, `Stepper`, the `on`/`off`,
  the `RofiPicker`'s rows and the tab bar's numbers keep a touch
  area ≥44dp in both densities; the bars don't shrink.
- `font`: all of the app's text scales proportionally from it (what
  was designed at 12sp with `font = 13` becomes ~15.7sp with `font = 17`).
  It is still in sp, so the system's font scale adds to it.
- `cover`: every place that shows a cover (home, player, library,
  queue preview, header of `+ adicionar a…`). `pixel` is the
  16×16 filter; `full` is the art without a filter, cropped to the center. Without embedded
  art, both show the same placeholder.
- `wallpaper`, `player_wallpaper`: behind the modes' area, never behind the
  bars. A `config.toml` from before the two keys keeps the `wallpaper` it
  had, and `player` gets the `cava`.
- `lyrics_style`: the current line of mode `6` and of the home's `lyrics` pane
  (§6.6), with a fallback to `cursor` in lyrics without per-word time.
- `panes`: alpha of the `panel` token; the rest of the theme doesn't change.
- `autosave`/`autosave_interval`: section 6.3. The interval is read at each new timer,
  so a change applies from the next edit on.

**Saving at once** (no `:w`): every change is applied at once and written right
after; the header shows `salvo` in `ok`, or `erro ao salvar` in `err`
if the write fails (the change stays in effect until the app closes, and the
next change tries to write again). Each change echoes the equivalent
command: `: set density=compact`, `: set font=14`, `: set autosave=off`.

**Commands** (the touch and the typed command echo the same text):

| Command | Effect |
|---|---|
| `:c`, `:config` | opens mode `C` |
| `:about` | opens mode `C` already at `[sobre]` |
| `:theme`, `:viz` | open the key's picker |
| `:theme nome`, `:viz nome` | shortcuts for `:set theme=nome` / `:set viz=nome` |
| `:viz full` | opens the full-screen visualizer, without changing modes (§5) |
| `:set chave=valor` | changes and saves; `panes`/`autosave_interval` accept `80%`/`60s`, `autosave` accepts `on`/`off`/`true`/`false` |
| `:set nick=2gab` | the name in the modeline; `:set nick=` clears it |
| `:lock`, `:unlock` | locks and unlocks touch (§3.2) |
| `:messages` | lists the files that couldn't be read (§3) |
| `:relink` | lists the missing tracks, to choose the file of each (§6.4) |
| `:wallpaper pick [player]` | chooses the image of `wallpaper = image`, or of `player_wallpaper = image` (§2) |
| `:help` | lists the commands |
| `:set chave?` (or `:set chave`) | shows `: chave=valor` in the echo area, without changing anything |
| `:set all&` | asks for the same confirmation as the button and then restores the defaults |
| `:history clear` | asks for the confirmation of `✕ apagar histórico` and then deletes the listening history |

Errors in `err` in the echo area, vim style: `E518: Unknown option:
chave` and `E474: Invalid argument: chave=valor` (value outside the list, outside
the range or off the step, e.g. `panes=82`).

**Restoring defaults** ([`c4-config-reset.png`](design/c4-config-reset.png)):
two taps. The first (the button, or `:set all&`) opens the confirmation already
armed, with `playlists, histórico e biblioteca não são apagados`; the second
(`✕ toque de novo para restaurar` or `↵ restaurar`) restores, `theme` and
`viz` included (`ishell` and `bars`). Only what is in `config.toml` goes back to
its default (`history` goes back to `on`) — playlists,
commit history, listening history and library live in the `ishell-core`
database and aren't touched; keys the
app doesn't know are also kept in the file.

**Where and how the config is saved**: `config.toml` in the app's `filesDir`
(`/data/data/com.ishell.app/files/config.toml`, shown as
`files/config.toml`), outside external storage. A simple subset of
TOML (sections, `key = "text"`/integer/`true`/`false`, `#` comments),
with no external dependency. `schema_version = 1` at the root. The write is atomic
(temporary file in the same directory, `fsync`, `rename` over it). Unknown
keys and sections are preserved on every write (comments aren't).
A `schema_version` higher than the app's is read as far as possible, with a warning, and never
downgraded. Unreadable or corrupt file: the app opens with the defaults,
shows a warning in `warn` in the echo area, keeps a copy in
`config.toml.corrupt` and only overwrites the file on the first change (the
header shows `padrões` in `warn` until then); it never crashes. An invalid
value in a known key becomes that key's default, with a warning. On the
first run with `config.toml`, the old `autosave` (SharedPreferences)
is migrated. The key `[playlist] intervalo`, the name used before
`autosave_interval`, is migrated on opening: the value is read, the file is
rewritten at once with `autosave_interval` and the old key goes away (if both
exist, `autosave_interval` is the valid one).

**Export and import**: `:export` saves one file where the system's picker says
(`ishell-<date>.zip`), with no password. Inside: `library.sqlite3`, a copy of the core's
database (playlists with all their commits, the queue, the listening history and the index they
refer to), `config.toml` and `ishell-export.txt`, with `format = 1`, the database's schema and the
app's version. No audio, no wallpaper images and no lyrics offsets. `:import` only says
`use :import! para confirmar` in `warn`, since it replaces all of it; `:import!` opens the picker.
The file is read and checked whole first (a newer format or schema, an incomplete one or one
that doesn't open is refused in the echo, with nothing changed; an older schema is migrated), then the app opens again
with it in place: the core keeps its database open while the app runs, so the swap is made at
the start. The next scan reads everything again; on another device, the tracks link to the
files there by their tags (§6.3), and added folders have to be added again.

## 7. Visualizer

A reusable pane (it appears in mode `1` and in full screen, through its `⤢` or through
`:viz full` in any mode — it has no state of its own per mode).
`cava` style:

- Logarithmic bands, frequency range `30 Hz – 16 kHz` (label seen
  in [`02b-viz.png`](design/02b-viz.png)).
- Four render styles: `bars`, `blocks` (bars drawn with
  Unicode block characters ▁▂▃▄▅▆▇█, like `cava` in a terminal),
  `mirror`, `wave`, plus `off`. The `viz` key (§6.9) applies at the same time
  to the `cava` of the home, of the player and of the full screen.
- `off`: the pane shows only `viz off` in `faint` and the capture really
  stops — the `VisualizerGate` turns off the PCM capture and the FFT
  (`VisualizerDisplay.enabled = false`), the ring buffer is emptied and nothing
  subscribes to the flow of bars; it comes back by itself when another style is chosen.
- With "remove animations" on in the system, the pane draws a static
  spectrum in the chosen style and doesn't subscribe to the flow (no capture).
- Automatic gain (`auto gain`).
- Smooth gravity/fall (decay visible in the height difference between neighboring
  bars in the mockups, without an abrupt cut).
- Compensation for the output latency, in sync with what is heard (it is a
  fixed estimate for the device; mode `7`'s `latency`, §6.7, is measured and
  isn't the same calculation).
- Processes PCM only while it is visible on screen, for battery
  ([ADR 0005](adr/0005-defaults.md)).

## 8. Density and accessibility

- **Density**: `comfortable` by default (text 13sp, rows ≥44dp), `compact`
  optional (list rows 36dp, half the spacing) — both chosen in
  mode `C` (section 6.9), as is the base font size
  ([ADR 0005](adr/0005-defaults.md)).
- **Touch targets**: ≥48dp always, even when the visual row in `compact`
  mode is smaller than that — the touch area goes beyond the visible height
  of the row (in the period buttons of `stats` in landscape, for example).
- **Contrast (WCAG AA)**, computed from the tokens of section 2 over `panel`
  (`#0f1419`):

  | Pair | Contrast | AA normal text (4.5:1) | AA large text (3:1) |
  |---|---|---|---|
  | `fg` over `panel` | 14.2:1 | ✅ | ✅ |
  | `dim` over `panel` | 6.5:1 | ✅ | ✅ |
  | `faint` over `panel` | 3.4:1 | ❌ | ✅ |
  | `accent`/`accent2` over `panel` | ~9.9–10.2:1 | ✅ | ✅ |
  | `ok`/`warn`/`err` over `panel` | 8.2–13.2:1 | ✅ | ✅ |
  | text `#0f1419` over `selection` | 11.3:1 | ✅ | ✅ |

  **`faint` doesn't pass AA for normal text** — its use is allowed only in large
  text (≥18pt, or ≥14pt bold) or in purely decorative elements
  (separator punctuation, like the faint dots seen between rows
  in the mockups), never in body text or a label read as information.
- **System font**: sizes in `sp`, never `dp`, to respect the
  user's font scale (checked at 1.0, 1.3 and 2.0, from
  360×640dp up). Nothing is cut without a `…`: what doesn't fit disappears whole, from the least
  important to the most important (`FirstThatFits`). In the modeline what disappears, in that
  order, is the user, the context, the playback icon and the playlist; in the tab
  bar, the battery, the volume's number and the clock. Panes side by side (`track`
  and `output`, `playlists · git` and `mais puladas`) go one under the other,
  and the library in portrait shows only the current column.
- **TalkBack**: every pane and control carries a `contentDescription`
  (the pane's label + a summary of the content, e.g. "now playing, One More Time,
  Daft Punk, 1:12 de 5:20"); the gesture echo in the command area is also
  announced (e.g. a swipe that echoes `: next` announces "próxima faixa", not the
  raw text of the command).

## 9. Logo and icon

Source: [`docs/design/brand/`](design/brand/) — `ishell_icon_1024.png` (with a
background) and `ishell_mark_1024.png` (only the mark: shell spiral + three waves,
transparent background). `scripts/gen-launcher-icon.sh` generates all of the app's
PNGs from it.

- **Adaptive icon**: `foreground` is the **whole** mark (the spiral and the
  three waves) in a 62dp circle, inside the 66dp safe zone of the 108dp
  canvas; `background` is the `bg` of the `ishell` theme (`#0a0f14`).
- **Monochrome version** (themed icons, Android 13+): the same
  silhouette in a single opaque color; the waves don't depend on transparency.
- **In ASCII**: `assets/ascii/ishell-small.txt` (32 columns, home) and
  `ishell-large.txt` (40, `[sobre]`), made by `tools/ascii-logo/convert.py`.
  Markers `{1}`–`{4}` before each stretch say the color, always from the current
  theme: `accent` (spiral) and `accent2` at 100, 80 and 60% (waves). It is a drawing,
  not text: it scales with the width, not with `font`, and TalkBack ignores it.
- **License**: the mark is not GPL. The PNGs, the mark and the `.txt` files carry
  `LicenseRef-ishell-trademark` (REUSE standard: a `.license` file next to it
  or, in `res/`, where Android doesn't accept one, the `REUSE.toml`), and
  `scripts/check-spdx.sh` requires the marking.

## 10. Out of 1.0

Without an approved design in the final style — only the scope and the version, from
[`docs/vision.md`](vision.md) and [`docs/roadmap.md`](roadmap.md):

- **`0` profile** (1.2): identity/account mode — master and
  per-device Ed25519 key, recovery phrase backup, phone↔desktop
  sync/streaming.
- **circle** (2.0; it needs another key, because `9` is the radio): a temporary social circle by proximity —
  fastdream, decentralized scrobbling.
- **`J` jam** (2.x, ephemeral): synchronization of control (not audio) among
  participants — see [ADR 0004](adr/0004-audio-sharing.md). "Ephemeral":
  unlike the other numbered modes, `jam` only exists while there is an
  active session, without taking a permanent fixed number in the tab bar
  outside it.

## 11. Decisions made in review

1. **`warn` vs `selection`**: `selection` is only for a selected item;
   pending/new/in progress/attention (incl. the urgency dot `5•`) uses
   `warn` — the mockups use `selection` at those points, but the implementation
   follows this rule (section 2).
2. **No identity in 1.0**: there is no identity
   header nor `0:profile ↗` link (the current `01-ishell.png` is already like that), and the tab bar shows only `1`–`8`
   (+`C` while open); the header comes in 1.2 along with the
   `profile` mode (section 6.1).
3. **The visualizer's fourth option is `blocks`**: bars in Unicode
   block characters (▁▂▃▄▅▆▇█), like `cava` in a terminal (sections 6.2, 6.9,
   7).
4. **The contextual pane of `playlist`/`commit` is a diff**: title
   `diff · <current>..<selected>` or `commit <hash>`, `+`/`−` lines in
   `ok`/`err`, a final line in `faint` with context; the current playlist
   shows `no changes vs itself` (section 6.3).
5. **Wallpaper in two keys**: `mountains` in every mode, as in the
   mockups, except `player`, which has its own (`player_wallpaper`, `cava`). It
   used to be a single key, with default `none` (sections 2 and 6.9).

## 12. Open questions

Doubts raised in future reviews go here, one per item, without
settling them by invention.

None pending at the moment. `+ adicionar a…` for a playlist that isn't checked
out (section 6.4) and "criar vazia" in `+ nova playlist…` (sections 5.1, 6.3)
were listed here while `ishell-core` had neither `PlaylistSource::Empty`
nor `append_to_playlist`; solved with the bump to `ishell-core` f26b905
(`2gab/ishell-core#5`) — see `QueueController.appendToPlaylist`/`createEmptyPlaylist`.

## 13. Palette credits

Only the hexadecimal values of the palettes were used (no code or
file of the projects below enters the repository); see the table in §2.1.

- **Tokyo Night** — [folke/tokyonight.nvim](https://github.com/folke/tokyonight.nvim),
  `night` style (`lua/tokyonight/colors/night.lua`, which inherits from
  `storm.lua`). License **Apache-2.0** (compatible with GPL-3.0).
- **Gruvbox** — [morhetz/gruvbox](https://github.com/morhetz/gruvbox), dark
  with `hard` contrast for `bg`. License **MIT/X11** (the project's README).
  `err` lightened (§2.1).
- **Catppuccin** — [catppuccin/palette](https://github.com/catppuccin/palette),
  `mocha` flavor. License **MIT**, © 2021 Catppuccin.
- **Nord** — [nordtheme/nord](https://github.com/nordtheme/nord), by Arctic
  Ice Studio & Sven Greb. License **MIT**. `faint`, `err` and `warn` lightened
  (§2.1).
- **Dracula** — [dracula/dracula-theme](https://github.com/dracula/dracula-theme),
  by Zeno Rocha / Dracula Theme. License **MIT**.
- **Matrix** — inspired by
  [iruzo/matrix-nvim](https://github.com/iruzo/matrix-nvim) (**MIT**):
  `#00ff41`, `#008f11` and `#003b00` are from there, the rest is ishell's.
- **Discovery** — the `veridis-quo` palette of 2gab-themes, by 2gab. License
  **GPL-3.0-or-later**. `faint` and `err` lightened (§2.1).
