# Building Saaaveit

Saaaveit has two front-ends over the same idea — inspect a video's served
formats and subtitle tracks, pick one of each, download. The desktop app
is Python/PySide6; the Android app is native Kotlin/Jetpack Compose.

## Desktop (Windows)

Requirements: Python 3.10+.

```powershell
pip install -r requirements.txt
python main.py
```

Without `ffmpeg` on `PATH` (the `imageio-ffmpeg` package from
`requirements.txt` provides one), separate video and audio streams cannot
be merged.

Tests (no network, no display required):

```powershell
pip install -r requirements-dev.txt
python -m pytest -q
```

Standalone executable (PyInstaller onedir → `dist\Saaaveit\Saaaveit.exe`):

```powershell
build.bat
```

## Android

Requirements:

- JDK 17
- Android SDK with platform 36 and build-tools (compileSdk/targetSdk 36,
  minSdk 26)
- No network access to this repo is needed to build: the LGPL FFmpeg
  binaries are checked in under `android/app/src/main/assets/ffmpeg/`
  (see `THIRD_PARTY.md`).

```powershell
cd android
# Windows: .\gradlew.bat …   Linux/macOS: ./gradlew …
.\gradlew.bat assembleDebug
```

Outputs a debug APK at `app/build/outputs/apk/debug/app-debug.apk`.

Checks and tests:

```powershell
.\gradlew.bat ktlintCheck detekt testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest   # needs an emulator or a physical device
```

### Release signing (never commit key material)

Release signing is configured out-of-tree. Supply these four properties
via environment variables or your user-level `~/.gradle/gradle.properties`
— never in this repository:

- `SAAAVEIT_RELEASE_STORE_FILE` — path to your release keystore
- `SAAAVEIT_RELEASE_STORE_PASSWORD`
- `SAAAVEIT_RELEASE_KEY_ALIAS`
- `SAAAVEIT_RELEASE_KEY_PASSWORD`

With them set, `./gradlew assembleRelease` (or `bundleRelease`) produces
the signed artefact. Without them the release build stays unsigned by
design (`app/build.gradle.kts`).

## Layout

```
app/            desktop bridge, queue, workers
src/            desktop engine (yt-dlp), store, self-update
ui/             desktop QML UI, branding, fonts
android/        Android app (Kotlin/Compose), qa harness, handoff docs
fixtures/       recorded engine fixtures shared by test suites
fastlane/       store listing metadata (F-Droid / GitHub Releases)
tests/          desktop pytest suite
tools/          desktop screenshot/audit helpers
```
