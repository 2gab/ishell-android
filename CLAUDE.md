<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# CLAUDE.md — working rules for this repository

## Git and PR flow

- Never commit directly to `main`. One branch per task, prefixed with
  `feat/`, `fix/`, `docs/` or `chore/`.
- Commits in [Conventional Commits](https://www.conventionalcommits.org/), in English.
- Never run `git push`, open a PR or merge on your own. When a task is finished:
  write the PR body in `~/pr-<branch>.md` (sections "O que mudou" and "Como
  testar", with commands and steps) and hand the user the commands ready for
  them to run:
  ```
  git push -u origin <branch>
  gh pr create --base main --title "..." --body-file ~/pr-<branch>.md
  ```
- Subagents only read. No subagent writes files, commits or pushes —
  that is always done by the main agent.
- Untracked files that don't belong to the current task (e.g. material from another
  task in progress) are not added, moved or deleted.

## License

- Every new file carries the header `SPDX-License-Identifier: GPL-3.0-or-later`
  in its first lines (a comment in the format of the file's language).
- ishell desktop is a fork of termusic and is mostly MIT (exception:
  `lib/src/podcast/mod.rs`, GPLv3). MIT code brought from there may be
  incorporated: the file keeps the original copyright notice and
  `SPDX-License-Identifier: MIT` (or `MIT AND GPL-3.0-or-later` if it is
  substantially modified here), and is never silently
  relicensed. When in doubt about the origin or license of a piece of code,
  stop and ask.
- The SPDX script accepts any identifier; the GPL-3.0-or-later rule
  applies to new files.
- `scripts/check-spdx.sh` runs in CI and fails if the header is missing in a versioned `.kt`,
  `.kts`, `.java`, `.rs`, `.sh` or `.xml` (except `build/` and generated files).
- Third-party reference images (moodboards, screenshots of other apps) never
  enter the repository.

## Content

- No downloader in the main app; audio never goes to another person (only
  control/metadata); examples/tests/fixtures only with Creative
  Commons or public domain content; no circumventing DRM — see
  [docs/adr/0001-distribution.md](docs/adr/0001-distribution.md),
  [docs/adr/0003-yit.md](docs/adr/0003-yit.md) and
  [docs/adr/0004-audio-sharing.md](docs/adr/0004-audio-sharing.md).
- Remote sources only from the user themselves, with no proprietary SDK — see
  [ADR 0006](docs/adr/0006-remote-sources.md).

## Environment

- Android SDK in `~/android-sdk`.
- Gradle, the compilers and the unit tests all run on the JDK 27 installed on the
  system, generating Java 17 bytecode (`sourceCompatibility`/`targetCompatibility`
  in each module). No Java toolchain is declared: the `foojay-resolver-convention`
  plugin in `settings.gradle.kts` has nothing to resolve.
- Default emulator: `emulator-5554` (API 36, x86_64).
- `local.properties` is never committed (already in `.gitignore`).
- Don't install anything on the system (`pacman`, `sdkmanager`, `rustup`,
  `cargo install`, etc.) without asking first.

## Mandatory checks before saying it is finished

```
./gradlew assembleDebug testDebugUnitTest lint
```

If the task touched the UI: install on the emulator and take screenshots in portrait and
landscape (`adb exec-out screencap`), listing the paths of the generated files.

Before running the instrumented tests (`connectedDebugAndroidTest`
uninstalls the app and deletes its data): copy the app's data to
`~/ishell-backup/<date>/`. Afterwards, restore it and check each file by hash.
Backups and temporary files always stay in `~/`, which survives a
reboot of the machine.

### Emulator

- Never start the AVD with `-read-only`: it rolls the AVD's disk back to the last
  snapshot and deletes everything that came after. Use `-no-snapshot`.
- Input scripts (`adb shell input`) run in airplane mode and check, before
  **each** input, whether ishell is in the foreground. If it isn't, they stop.
- Never interact with other apps on the emulator.

## Other rules inferred from the docs (`docs/android.md`, `docs/vision.md`, `docs/core.md`)

- `minSdk` 26 / `targetSdk` 37 (`compileSdk` 37.2) — don't lower without a reason.
- ABIs: only `arm64-v8a` in a published build; `x86_64` is only for
  debug/emulator, never published; `armeabi-v7a` is out.
- ishell-core comes in as a git submodule in `third_party/ishell-core`,
  pinned to a commit (never a moving branch), compiled with `cargo-ndk` by a
  Gradle task; for local development, `ishell.core.dir` in
  `local.properties` points to another checkout.
- No telemetry; proximity discovery off by default; default theme
  `ishell`; the visualizer only processes PCM while it is visible on screen
  (battery).
- `jam with me` syncs control, never audio; no social feature
  shares raw history, only aggregated summaries or session state.
