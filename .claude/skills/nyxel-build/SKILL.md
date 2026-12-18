---
name: nyxel-build
description: Build, test and install the Nyxel Android app on the maintainer's aarch64 host (POCO F8 Ultra running Termux + Ubuntu PRoot). Use before any Gradle build, unit test run, lint, APK install or device check in this repo.
---

# Building Nyxel

Verified 2026-12-07 on the maintainer's host: Gradle 9.7.0 (wrapper), AGP 9.5.3, Kotlin 2.4.21, JDK 21.

## One-time setup

- Android SDK at `/root/android-sdk` (platforms `android-37.2`, build-tools 35/36). Point Gradle at it with an untracked
  `local.properties` containing `sdk.dir=/root/android-sdk` (git-ignored; never commit it).
- No aapt2 workaround is needed: AGP 9.5.3 downloads a native `linux_arm64` aapt2 from Maven by itself.
- Never apply `org.jetbrains.kotlin.android`: AGP 9 compiles Kotlin itself and refuses that plugin.

## Running Gradle

Every build, lint, test run over more than five files, and every browser or device run goes through the machine-wide
queue `f8-heavy` (it admits a job only when free RAM allows; exit 75 = not admitted, retry later, never bypass it).
Use `--no-daemon` so no daemon keeps holding RAM afterwards. A cold build takes about 13 minutes, a warm one a few
minutes: run it in the foreground with a long tool timeout (up to 10 minutes), or in the background and wait for its
completion notice. Never wait with a `while pgrep -f …; do sleep …; done` loop: `pgrep -f` matches the loop's own
command line, so it never ends and keeps running after the agent that started it is gone.

```bash
f8-heavy ./gradlew --no-daemon --console=plain :core:test :app:assembleDebug
```

| Goal | Tasks |
|---|---|
| JVM tests of one module | `:core:test`, `:engine-ytdlp:testDebugUnitTest`, ... |
| Everything CI runs | `test assembleDebug lint` |
| Debug APK | `:app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk` (about 90 MB, arm64 only) |

Checks that need no Gradle (fast, run them before pushing):

```bash
python3 -I scripts/check_governance.py .
python3 -I scripts/check_module_deps.py .
python3 -I scripts/check_dependencies.py .   # docs/DEPENDENCIES.md vs gradle/libs.versions.toml
```

After `:app:assembleRelease`, CI also checks the merged release manifest against `governance/manifest-allowlist.json`:
`python3 -I scripts/check_manifest.py . <path to merged release AndroidManifest.xml>`. Lint treats warnings as errors and
prints every issue to stdout.

## Adding a module

1. Create `<module>/build.gradle.kts` with one convention plugin from `build-logic/src/main/kotlin/`:
   `nyxel.jvm` (pure Kotlin), `nyxel.android.library`, `nyxel.android.compose` (library + Compose),
   `nyxel.android.feature` (screen module; adds `:core`, `:ui` and Compose deps), `nyxel.android.application` (`:app` only).
   Plugins that live only on build-logic's classpath (for example the Compose compiler plugin) cannot be applied by id
   from a module; wrap them in a convention plugin.
2. Add it to `include(...)` in `settings.gradle.kts` and to `governance/module-deps.json`, else CI fails.
3. Update docs/ARCHITECTURE.md in the same PR.

## Releasing

Signed APKs are published on GitHub Releases by `.github/workflows/release.yml` when a tag `v<versionName>` is pushed.

- The release key is a PKCS12 keystore (alias `nyxel`, one password for store and key) kept outside the repo, with an
  offline backup: losing it means later versions can no longer update an installed app in place. The maintainer creates
  it and types the password; agents never handle the password.
- Repository secrets: `NYXEL_KEYSTORE_BASE64` (the keystore, base64) and `NYXEL_KEYSTORE_PASSWORD`.
- `app/build.gradle.kts` signs the release build only when `NYXEL_KEYSTORE_FILE` is set (plus `NYXEL_KEYSTORE_PASSWORD`,
  optional `NYXEL_KEY_ALIAS`); otherwise it stays unsigned, which is what `ci.yml` builds.
- To release: bump `versionCode` and `versionName` in a PR, merge it, then push the tag from `main`
  (`git tag v0.1.0 && f8-ship push --tags`). 0.x tags are published as pre-releases.
- Debug builds (local or the CI artifact) are signed with a different key: switching an install between debug and
  release, or between two CI debug artifacts, needs an uninstall first, which deletes the app's data.

## Installing on the phone

Follow the global memory `f8-adb` (`/root/.serena/memories/global/f8-adb.md`): native Termux adb only, server lane port
5038 (never 5037), re-probe the wireless endpoint each time, assert the serial, one device command at a time.
HyperOS needs "Install via USB" enabled in developer options, otherwise install fails with `INSTALL_FAILED_USER_RESTRICTED`.

## Known build output

- "Unable to strip the following libraries ... libpython.so, libffmpeg.so ..." is expected: youtubedl-android ships
  prebuilt binaries; they are packaged as-is.
