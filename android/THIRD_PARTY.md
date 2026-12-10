# Saaaveit for Android — third-party components and licences

This register ships with the APK and is part of the F-Droid review material.
Versions below match the Wave 0 frozen version catalog
(`android/gradle/libs.versions.toml`); pinned versions may be updated by the
coordinator in a later wave.

## Application licence

| Component | Version | Licence | Notes |
|---|---|---|---|
| Saaaveit Android app (`io.saaaveit.app`) | 1.0.0 (versionCode 1) | **GPL-3.0-or-later** | Full official text in `android/LICENSE`. Required by NewPipeExtractor's copyleft (ANDROID_PLAN.md §Gate A / R1). |

## Runtime dependencies

| Component | Version | Licence | Used for |
|---|---|---|---|
| NewPipeExtractor (`com.github.TeamNewPipe:NewPipeExtractor`) | v0.27.1 | **GPL-3.0** | Stream extraction; resolved from JitPack (see F-Droid note). |
| OkHttp | 4.12.0 | Apache-2.0 | Streaming transfers with progress, backoff and cancellation. |
| Jetpack Compose (ui, material3, runtime, tooling-preview) | BOM 2024.12.01 | Apache-2.0 | 100% native UI; no WebView or embedded HTML. |
| Navigation Compose | 2.8.5 | Apache-2.0 | Download / Library / Settings destinations. |
| AndroidX Room (runtime, ktx, compiler) | 2.7.1 | Apache-2.0 | Queue and history persistence. |
| WorkManager (runtime-ktx, testing) | 2.10.0 | Apache-2.0 | Serialised foreground download worker. |
| DataStore Preferences | 1.1.1 | Apache-2.0 | Settings store. |
| Hilt / Dagger + Hilt navigation + Hilt work | 2.56.2 / 1.2.0 | Apache-2.0 | Dependency injection (Hilt chosen over Koin). |
| Coil Compose | 2.6.0 | Apache-2.0 | Locally cached thumbnails only. |
| kotlinx.serialization JSON | 1.9.0 | Apache-2.0 | Engine DTOs and recorded fixtures. |
| Kotlin standard library + coroutines | 2.2.21 / 1.8.1 | Apache-2.0 | Language runtime and concurrency. |
| AndroidX Core, Activity, Lifecycle (runtime/compose/viewmodel) | 1.15.0 / 1.9.3 / 2.8.7 | Apache-2.0 | Activity host and state holders. |
| ffmpeg + ffprobe (`ffmpeg`/`ffprobe` executables, self-built) | **4.4.LTS** (upstream tag `v4.4.LTS`, built with `--disable-gpl`) | **LGPL-3.0** build | Video+audio mux (`-c copy`, `+faststart`) and best-effort probing. Launched from a directory supplied at runtime via `System.getProperty("saaaveit.ffmpeg.dir")` (fallback `filesDir/ffmpeg`, see `di/EngineModule.kt`). Source and artefact verification below. |

### Native ffmpeg — self-built LGPL pin (backlog item 1)

**Decision (2026-11-27): self-build, no Maven dependency.** The engine invokes
standalone `ffmpeg` and `ffprobe` executables through `ProcessBuilder`
(`engine/native/Merger.kt`, `engine/native/VideoProber.kt`) from a directory
passed in by `di/EngineModule.kt`. Verification performed before this decision:

| Candidate | Result |
|---|---|
| `com.arthenica:mobile-ffmpeg-full:4.4.LTS` | Listed by the Maven Central search index, but the POM/AAR and the whole `mobile-ffmpeg-*` / `ffmpeg-kit-*` set return **HTTP 404** from `repo.maven.apache.org` and `repo1.maven.org`. The group directory now contains only `smart-exception-*`. Not downloadable. |
| `com.arthenica:mobile-ffmpeg-*-gpl` / `ffmpeg-kit-*-gpl` | LGPL requirement fails: `-gpl` builds are **GPL-3.0** (upstream licence wiki). |
| `com.github.tanersener:mobile-ffmpeg:4.4.LTS` (JitPack) | POM and AAR exist, but the AAR contains only `AndroidManifest.xml`, `R.txt`, `proguard.txt` and `classes.jar` — **no native `.so` and no executable**. Its `MobileFFmpeg` Java API also does not satisfy the engine's directory/`ProcessBuilder` contract. |
| Maven-hosted Android ffmpeg wrappers in general | They load native code via JNI/API calls; none supplies a `ffmpeg`/`ffprobe` executable directory for the existing engine code. |

Therefore there is **no suitable downloadable LGPL artefact**. The pinned build
is produced from source:

- **Source:** <https://ffmpeg.org/releases/ffmpeg-4.4.tar.xz> (SHA-256 and
  per-ABI binary hashes recorded below once the build completes). Built with
  `--disable-gpl --disable-nonfree`, so no GPL library is enabled.
- **Licence confirmation:** upstream
  <https://github.com/tanersener/mobile-ffmpeg/wiki/License> — "MobileFFmpeg is
  licensed under the LGPL v3.0. However, if source code is built using the
  optional `--enable-gpl` flag or prebuilt binaries with `-gpl` postfix are used,
  then MobileFFmpeg is subject to the GPL v3.0 license." This build uses neither.
  FFmpeg itself is LGPL-2.1-or-later without `--enable-gpl`.
- **Artefacts/version pin in the catalog:** `ffmpeg = "4.4.LTS"` in
  `libs.versions.toml` is a documentation pin only; deliberately **no library
  alias or `implementation(...)`**, because no artefact is downloadable.
- **Build recipe (reproducible):**
  - Host: Windows 10 x64, no MSYS2. Portable
    [w64devkit 2.11.0](https://github.com/skeeto/w64devkit/releases/tag/v2.11.0)
    supplies `sh`, `make`, `sed`, `awk`, etc.
  - NDK: **28.2.13676358**, `toolchains/llvm/prebuilt/windows-x86_64`.
  - The NDK's `aarch64-linux-android26-clang` wrapper is a bash script, and
    w64devkit ships no bash, so the build invokes `clang.exe` directly with
    `--target=<triple><api>`.
  - Configure (per ABI): `--target-os=android --enable-cross-compile
    --disable-gpl --disable-nonfree --disable-doc --disable-ffplay
    --disable-avdevice --disable-postproc --disable-debug --disable-shared
    --enable-static --disable-symver --enable-small --enable-ffmpeg
    --enable-ffprobe --disable-decoders --disable-encoders --disable-hwaccels
    --disable-indevs --disable-outdevs --disable-filters
    --enable-filter=null --enable-filter=anull --enable-filter=copy
    --disable-x86asm`, with `--extra-cflags="--target=… -O2 -fPIC"` and
    `--extra-ldflags="--target=… -pie -Wl,-z,max-page-size=16384"` (16 KB page
    support for Android 15+ devices).
  - Decoders/encoders/filters are deliberately disabled: the engine only ever
    does `-c copy` muxing and container-level `ffprobe` reads. This keeps each
    binary a few MB instead of ~13 MB.
  - ABIs: `arm64-v8a` (`aarch64-linux-android26`), `armeabi-v7a`
    (`armv7a-linux-androideabi26`), `x86_64` (`x86_64-linux-android26`).
  - Each binary links only `libc`, `libm` and `libz` — all provided by Android,
    so no extra shared libraries ship.
- **Packaging:** executables live under `app/src/main/assets/ffmpeg/<abi>/`
  as `ffmpeg` and `ffprobe` (no `.exe`; the engine chooses by `os.name`, which
  is `Linux` on device). `engine/native/BundledFfmpeg.kt` unpacks them into
  `filesDir/ffmpeg` on first use, marks them executable, and re-extracts after
  an app update (tracked by a `.version` stamp).
- **Runtime override:** `di/EngineModule.kt` reads
  `System.getProperty("saaaveit.ffmpeg.dir")`; pass
  `-Dsaaaveit.ffmpeg.dir=/absolute/path` to a W4 test JVM to point at a local
  build. `gradle.properties` documents the same property. Do not commit a
  machine-specific path.
- **F-Droid:** the exact NDK version, w64devkit release, configure flags and
  per-ABI hashes are recorded above and below so a reviewer can rebuild the
  binaries reproducibly.
- **Artefact verification (2026-11-30):**
  - `ffmpeg-4.4.tar.xz` SHA-256:
    `06b10a183ce5371f915c6bb15b7b1fffbe046e8275099c96affc29e17645d909`
  - All binaries are ELF with every `LOAD` segment aligned to `0x4000`
    (16 KB page size, required on Android 15+ arm64 devices).

  | Path (`app/src/main/assets/ffmpeg/…`) | SHA-256 | Size |
  |---|---|---|
  | `arm64-v8a/ffmpeg` | `e35ef5e1787d6bfe0e956c7d8c5c8d82339dd744eef2895682041ad51584a70f` | 3,943,264 |
  | `arm64-v8a/ffprobe` | `1dac44652cf4858bc5e7313d8472587112d33ff9a7b454d4911ca7d8fa5d059a` | 3,846,552 |
  | `armeabi-v7a/ffmpeg` | `1b4a04348ea1afec65b0b1dfb8320d4ae2e980e08625f51585e34ccb31e75837` | 3,742,720 |
  | `armeabi-v7a/ffprobe` | `6e4f27397615a6410380155b149fbe41618cf69b3666640a8cd3692a01ff4ed4` | 3,638,304 |
  | `x86_64/ffmpeg` | `4c1aec46db7bd9557b7659c91afcb3165a320c10297d3d0d5daa2eb7e5b29272` | 4,364,472 |
  | `x86_64/ffprobe` | `ee54e1dc413dbfcd4fa5682ba4517606a7fc1009bfd6860694bd9cb70fb6c3a6` | 4,254,928 |

  The build itself is reproducible from the recipe above; the per-ABI hashes
  will differ only if the NDK/w64devkit pin changes.

## Bundled fonts

Both families ship with the desktop app and may be shipped as Android resources
under `res/font/` by workstream C. The full OFL text is in each font's upstream
`*-OFL.txt` file; that licence notice must accompany the resource copies.

| Font | Upstream copyright | Licence |
|---|---|---|
| Hanken Grotesk | Copyright 2021 The Hanken Grotesk Project Authors (https://github.com/marcologous/hanken-grotesk) | SIL Open Font License 1.1 |
| IBM Plex Mono | Copyright © 2017 IBM Corp. with Reserved Font Name "Plex" | SIL Open Font License 1.1 |

## Build-time and test-only tools (not shipped in the APK)

| Component | Version | Licence |
|---|---|---|
| Android Gradle Plugin | 8.11.1 | Apache-2.0 |
| Kotlin Gradle plugins (Android, Compose, serialization) | 2.0.21 | Apache-2.0 |
| KSP Gradle plugin | 2.0.21-1.0.25 | Apache-2.0 |
| detekt | 1.23.7 | Apache-2.0 |
| ktlint + ktlint Gradle plugin | 12.1.1 (plugin) | MIT |
| JUnit 4 | 4.13.2 | EPL-1.0 |
| Turbine | 1.2.0 | Apache-2.0 |
| MockK | 1.13.13 | Apache-2.0 |
| Robolectric | 4.15.1 | Apache-2.0 |
| Roborazzi (+ compose, junit-rule, Gradle plugin) | 1.43.0 | Apache-2.0 |
| AndroidX Test / Espresso | 1.2.0 / 3.6.1 | Apache-2.0 |

Robolectric and Roborazzi are JVM-only snapshot tools: their suites are authored
now and execute only in the single W4 gate — never in W0–W3 CI.

## F-Droid compatibility

- All runtime dependencies are free/open source: GPLv3, LGPL, Apache-2.0 and
  SIL OFL 1.1. There is **no** proprietary SDK, no Google Play Services, no
  Firebase/analytics, no in-app update library and no telemetry.
- One signed APK is built from source for GitHub Releases and F-Droid. No AAB,
  no product flavours, no Play Store gate. Signing keys stay out of tree as CI
  secrets (`SAAAVEIT_RELEASE_*`); F-Droid signs with its own key.
- Build reproducibility: dependency versions are pinned in the version catalog;
  CI in W0–W3 runs compile, lint and licence checks only (no test runs, no
  device). `fastlane/metadata/android/` is owned by workstream G.
- **Open items for the coordinator before release:** (1) build/package the
  pinned LGPL ffmpeg 4.4.LTS `ffmpeg`/`ffprobe` executables (source URL and flags
  above; no downloadable artefact exists) and record the exact NDK/build
  commands for F-Droid's reproducible-build review; (2) confirm how F-Droid's
  reproducible-build reviewer wants the JitPack-hosted NewPipeExtractor
  dependency resolved (current `android/settings.gradle.kts` scopes `jitpack.io`
  to `com.github.TeamNewPipe` only); (3) confirm that the OFL notices are
  included alongside the shipped font resources.
