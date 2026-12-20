<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# ishell style

This guide says what "doing it the ishell way" means. It applies to new screens, new modes,
messages and product decisions. The details of each mode are in `docs/design.md`;
here are the principles that apply to all of them.

> **In one sentence:** a music player that looks like a well-configured terminal:
> everything is a command, nothing is decoration, and every pixel has a reason.

---

## 1. Principles

1. **Everything is a command.** Every action has an equivalent `:` command, and every tap shows
   that command in the echo. People who only use their fingers learn the commands without noticing.
2. **No useless data.** A pane only exists if it answers a question or leads to an action.
   A number that is always zero, that repeats another one or that nobody uses, goes away.
3. **Grow with content, not with space.** A pane only gets bigger if it has more to show
   (more tracks, more lines, more detail in the graph). Stretching an empty pane doesn't
   count. Where there is real space left over, the wallpaper shows.
4. **Nothing leaves the device unless you ask.** No account, no mandatory server. Audio
   is never shared. Network features are optional and start turned off.
5. **ishell borrows and combines.** Terminal, i3, git, btop, neofetch. The identity
   is in the combination and in the rules, not in any single piece. Inspirations are credited.

## 2. Screen structure

- **Tab bar**, flush with the top: only the mode numbers on the left (the active one on an
  `accent` background) and, on the right, `🔒 · volume · battery · clock` (battery and clock with `fullscreen=on`).
- **Modes numbered like i3 workspaces**: `1 2 3 4 6 7 8 c` (`5` podcast and `9` radio
  arrive in 1.1). A tap on the number, a ← → swipe on the tab bar, or the command. `c` (config)
  stays out of the swipe.
- **Modeline**, at the bottom, powerline style: `nick ▶ MODE ▶ ⎇ playlist*`, temporary segments
  (`⟳ scan`, `⚠ N`, `▶`/`⏸` outside the home and the player) and, on the right, the mode's context.
  **The modeline never repeats something the mode's screen already shows.**
- **Echo** `:` is always the last line of the screen.
- The bars appear in every mode, in portrait and in landscape.
- **Panes**: square corners, 1dp `border` border, translucent `panel` background, a small label
  in `faint` in the top left corner. Extra text in the right corner, in `dim`.
- **An interactive pane** (one that responds to touch/selection) has a 2dp `accent` border.
- **Key/value**: the key in `dim` (information) or in bold `accent` (metric).
- **Pickers** use the RofiPicker: search, selected row, chips, and the `= :cmd` line
  showing the command that will run.
- A minimum touch area of 48dp on buttons (the visual may be smaller; the target may not). Dense lists may use less, as long as there is
  an equivalent command.

## 3. Color

Colors always come from the **theme tokens**, never from a hex value fixed in the code.

| Token | Use |
|---|---|
| `bg`, `panel`, `surface`, `border` | background, panes, empty tracks, borders |
| `fg`, `dim`, `faint` | main text, secondary text, labels |
| `accent`, `accent2` | brand, track title, focus, graphs |
| `selection` | **only the selected item.** Never decoration, never state |
| `ok` | running, finished successfully, good values |
| `warn` | waiting, attention, peak (orange) |
| `err` | errors and destructive actions (`:kill`, `apagar`, `restaurar padrões`) |

Every new theme passes the WCAG contrast test and keeps `ok`, `warn` and `err` distinct
(in a monochromatic theme like matrix, `warn` and `err` stay orange and red).

## 4. Graphs

| Language | Used for | Examples |
|---|---|---|
| **Braille** (2×4 dots) | signals that change over time | 30 s audio, cpu, trend |
| **Solid bars** | static distributions, with an axis | by hour |
| **■ meters** | quantities | levels, buffer, top, git |
| **Block heatmap** | days across weeks | listening · last 26 weeks |
| **ishell language** | music | cava, pixel cover, lists, logo |

Braille graphs and meters are drawn on the Canvas, never as text.
Metrics use the btop language; music never does.

## 5. Text and echo

- Lowercase, short, no final period: `: scan 1500/3000`, `: job 3 não pode ser parado`.
- The echo shows the command or the result, never a paragraph.
- Errors follow the vim pattern (`E474`, `E518`) with the short message after it.
- Pane and modeline labels in short English (`now playing`, `up next`, `jobs`);
  echo messages in the device's language.
- Dates and months follow the device's locale.
- Test data, screenshots and examples use **invented names** and never real lyrics.

## 6. Brand

- The logo is the spiral shell with three waves. The spiral uses `accent`, the waves use
  a fading `accent2` (100%, 80%, 60%), so it tints itself in any theme.
- **Graphic** where it is small (home), **ASCII** where there is room (`[sobre]`, `:about`).
- The logo goes away if it doesn't fit; it never pushes or cuts information.

## 7. Checklist: "is this ishell?"

- [ ] Does it have an equivalent `:` command, and does the tap show that command in the echo?
- [ ] Does every pane answer a question? Is any number always zero or repeated?
- [ ] Is any pane stretched without content?
- [ ] Do all colors come from tokens? Does yellow appear on something that isn't a selection?
- [ ] Does the graph use the right language (braille, bars, ■ or music)?
- [ ] Does it work in every theme, at 360dp, in landscape and with a large system font?
- [ ] Does the modeline show something the screen already shows?
- [ ] Does anything leave the device? If so, is it optional and off by default?
- [ ] Do the examples use invented names?
