# Third-party components and licences

Saaaveit itself is free software under the **GNU General Public License
v3.0 or later** (see [`LICENSE`](LICENSE)). The components below keep their
own licences; this register summarises them for redistributors. The full
Android register, including the FFmpeg build verification, is in
[`android/THIRD_PARTY.md`](android/THIRD_PARTY.md).

## Android app (`android/`)

| Component | Version | Licence | Used for |
|---|---|---|---|
| NewPipeExtractor | v0.27.1 | GPL-3.0 | Stream extraction (YouTube) |
| OkHttp | 4.12.0 | Apache-2.0 | Streaming transfers |
| Jetpack Compose + Material 3 (BOM) | 2024.12.01 | Apache-2.0 | Native UI |
| Navigation Compose | 2.8.5 | Apache-2.0 | Screen navigation |
| AndroidX Room | 2.7.1 | Apache-2.0 | Queue/history persistence |
| AndroidX WorkManager | 2.10.0 | Apache-2.0 | Serialised download worker |
| AndroidX DataStore | 1.1.1 | Apache-2.0 | Settings store |
| Hilt (Dagger) | 2.56.2 | Apache-2.0 | Dependency injection |
| Coil Compose | 2.6.0 | Apache-2.0 | Locally cached thumbnails |
| kotlinx.serialization | 1.9.0 | Apache-2.0 | Engine DTOs / fixtures |
| Kotlin + coroutines | 2.2.21 / 1.8.1 | Apache-2.0 | Language runtime |
| AndroidX Core/Activity/Lifecycle | 1.15.0 / 1.9.3 / 2.8.7 | Apache-2.0 | App framework |
| desugar_jdk_libs | 2.1.5 | Apache-2.0 | Java 8+ API desugaring |

Bundled native binaries and fonts:

- **FFmpeg / ffprobe 4.4** (`android/app/src/main/assets/ffmpeg/`):
  self-built from <https://ffmpeg.org/releases/ffmpeg-4.4.tar.xz> with
  `--disable-gpl --disable-nonfree` — **LGPL-2.1-or-later**. Licence text
  and build notice ship alongside the binaries
  (`COPYING.LGPLv2.1.txt`, `NOTICE.txt`); build flags and verification
  notes are recorded in `android/THIRD_PARTY.md`.
- **Hanken Grotesk** and **IBM Plex Mono** fonts: **SIL Open Font
  License 1.1** — see `android/app/src/main/assets/fonts/NOTICE.txt`.

## Desktop app

| Component | Licence | Used for |
|---|---|---|
| PySide6 (Qt for Python) | LGPL-3.0-or-later (also GPL/commercial from upstream) | GUI framework |
| yt-dlp | Unlicense | Stream extraction and downloads |
| imageio-ffmpeg | MIT (the `ffmpeg` executable it positions is governed by FFmpeg's own licensing; Saaaveit only shells out to it) | Audio/video merging |
| Hanken Grotesk, IBM Plex Mono (bundled in `ui/fonts/`) | SIL OFL 1.1 | UI fonts (`ui/fonts/*-OFL.txt`) |

## Test-only dependencies

JUnit 4, AndroidX Test/Espresso, Turbine, MockK, Robolectric and
Roborazzi (Android); pytest (desktop). Not shipped in release artefacts.
