<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
# Releasing

How to build, sign and check a version, and what to do for a new one. Distribution is
through GitHub Releases and F-Droid ([ADR 0001](adr/0001-distribution.md)).

## Version

Both values are literals in `app/build.gradle.kts`, where F-Droid reads them.

`versionCode = MAJOR * 1_000_000 + MINOR * 10_000 + PATCH * 100 + N`, where `N` is the
release candidate's number (1 to 98), or 99 in the final version:

| `versionName` | `versionCode` |
|---|---|
| `1.0.0-rc1` | 1000001 |
| `1.0.0-rc2` | 1000002 |
| `1.0.0-rc3` | 1000003 |
| `1.0.0` | 1000099 |
| `1.0.1` | 1000199 |
| `1.1.0-rc1` | 1010001 |
| `2.0.0` | 2000099 |

So a final version always replaces its candidates, and a new version always replaces
the one before. `MINOR` and `PATCH` go up to 99.

## Signed build

The key is only named by the environment. Nothing about it goes in a file of the
project, and Gradle prints none of it:

| Variable | Value |
|---|---|
| `ISHELL_KEYSTORE` | absolute path of the keystore (PKCS12) |
| `ISHELL_KEYSTORE_PASSWORD` | its password |
| `ISHELL_KEY_ALIAS` | `ishell` |
| `ISHELL_KEY_PASSWORD` | the key's password; in PKCS12, the same one |

Read the password with `read`, so that it is neither on the screen nor in the shell's
history, and build from a clean checkout of the tag:

```sh
export ISHELL_KEYSTORE="/path/to/keystore"
export ISHELL_KEY_ALIAS=ishell
read -rs ISHELL_KEYSTORE_PASSWORD && export ISHELL_KEYSTORE_PASSWORD
export ISHELL_KEY_PASSWORD="$ISHELL_KEYSTORE_PASSWORD"
./gradlew --no-daemon clean assembleRelease
unset ISHELL_KEYSTORE ISHELL_KEYSTORE_PASSWORD ISHELL_KEY_ALIAS ISHELL_KEY_PASSWORD
```

The APK is `app/build/outputs/apk/release/app-release.apk`, for `arm64-v8a` only.

- With **none** of the variables, the build works and gives `app-release-unsigned.apk`.
  This is what F-Droid builds.
- With **only some** of them, it stops and says which are missing.
- Don't set `ishell.core.dir` in `local.properties`: the release uses the pinned
  `third_party/ishell-core`.
- Keep `app/build/outputs/mapping/release/mapping.txt` of each published version: R8
  renames classes, and a crash report only makes sense with it
  (`cmdline-tools/latest/bin/retrace mapping.txt trace.txt`).

## Checking the signature

```sh
~/android-sdk/build-tools/36.0.0/apksigner verify --print-certs app-release.apk
```

`Signer #1 certificate SHA-256 digest` has to be:

```
7c90d199a63a1e7ed1ecab039aa72fcba38496b312ad1a0e75057221a4d7acf5
```

The same fingerprint with colons, as `keytool` writes it:

```
7C:90:D1:99:A6:3A:1E:7E:D1:EC:AB:03:9A:A7:2F:CB:A3:84:96:B3:12:AD:1A:0E:75:05:72:21:A4:D7:AC:F5
```

## Checking that it is reproducible

The same commit has to give the same unsigned APK, byte for byte. F-Droid can then
build it, compare it with the published one and distribute it with ishell's own
signature.

Build twice, in two worktrees in different paths. `--no-build-cache` matters: with the
cache, the second build would just copy the first.

```sh
for dir in ~/repro-a "$HOME/another place/repro-b"; do
  git worktree add --detach "$dir" HEAD
  git -C "$dir" submodule update --init
  cp local.properties "$dir"/
  (cd "$dir" && ./gradlew assembleRelease --no-build-cache)
done
sha256sum ~/repro-a/app/build/outputs/apk/release/*.apk \
  "$HOME/another place/repro-b/app/build/outputs/apk/release"/*.apk
```

If the two hashes differ, compare the entries:

```sh
diff <(unzip -lv a.apk) <(unzip -lv b.apk)
```

What keeps them equal:

- **Rust** (`core-ffi/build.gradle.kts`): `--remap-path-prefix` for the cargo home and the
  core's checkout, `SOURCE_DATE_EPOCH` from the core's commit, the toolchain pinned by
  the core's `rust-toolchain.toml`, and its `Cargo.lock`.
- **Native libraries**: one NDK, pinned in `gradle/libs.versions.toml`, builds the core
  and strips the libraries of the dependencies.
- **APK** (`app/build.gradle.kts`): no commit (`vcsInfo`), no dependency block for Google
  Play (`dependenciesInfo`). `BuildConfig` only has the core's commit.

**The JDK that runs Gradle matters.** It compresses the APK with its own zlib or, in some
Linux distributions, with the system's, and another zlib may give other bytes for the same
content. In that case every entry still has the same CRC and only the compressed sizes
differ. So far the comparison was made on one machine, with a single JDK (27).

## A new version

1. `versionName` and `versionCode` in `app/build.gradle.kts`.
2. `CHANGELOG.md`, and `fastlane/metadata/android/{en-US,pt-BR}/changelogs/<versionCode>.txt`
   (up to 500 characters). New screenshots if the screens changed, only with invented names.
3. The checks:
   ```sh
   ./gradlew assembleDebug assembleRelease testDebugUnitTest lint
   ./scripts/check-spdx.sh
   ./gradlew connectedDebugAndroidTest
   ```
4. Smoke test of the minified APK, which the tests above don't cover: sign a **copy** of the
   unsigned one with the debug key, install it on the emulator, play something, go through
   every mode, `:lock`, `:viz full`. Never publish that copy.
5. Check that it is reproducible.
6. Merge the PR, tag the merge commit `v<versionName>` and push the tag.
7. Build the signed APK from the tag and check the signature.
8. Install it over the previous version on a phone: it has to update and keep the data.
9. GitHub release from the tag, with the APK as `ishell-<versionName>.apk`, its SHA-256
   and the changelog. Mark a release candidate as a pre-release.
10. Keep `mapping.txt`.

The debug build is another app, `com.ishell.app.debug` ("ishell debug"): it installs next to
the release and has its own data.
