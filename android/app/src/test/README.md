# Authored test harness — Saaaveit Android (W4 gate)

**Status: AUTHORED ONLY — NOTHING RUNS UNTIL W4.** This directory contains test
sources written during W0–W3. Per `ANDROID_PLAN.md` §9/§11.5/§11.6/§11.8 and
`ANDROID_PROGRESS.md`, CI in the build waves runs **compile, lint and licence
checks only**: no test task, no emulator, no physical device and no live URL.
All suites execute **once**, on the frozen code-complete build, in the single
W4 verification gate. The checklist and procedures live in
`android/qa/W4_CHECKLIST.md` and `android/qa/scenarios.md`.

## Which suites live where

| Source set | Suite | Framework / runner | Role in W4 |
|---|---|---|---|
| `src/test` (JVM) | `engine/native/contract/EngineContractChecksTest` | JUnit4 | Wrapper around A's plain-Kotlin `EngineContractChecks.runAll()`; fixture-only engine contract checks (checklist B) |
| `src/test` (JVM) | `ui/theme/TokenContrastTest` | JUnit4 | C's WCAG token/tint contrast test, mirrors desktop `tests/test_theme_contrast.py` (checklist E-01…E-04) |
| `src/test` (JVM) | `ui/theme/ThemeSnapshotTest` | Robolectric + Roborazzi | Dark/light × six accents + comfortable/reduced-motion snapshots (checklist D) |
| `src/test` (JVM) | `ui/components/ComponentSnapshotTest` | Robolectric + Roborazzi | Component gallery snapshots (checklist D) |
| `src/test` (JVM) | `work/*`, `util/*`, `domain/usecase/*`, `data/repository/*`, `ui/*ViewModelTest` | JUnit4 / Turbine / MockK | B/D and ViewModel suites: queue, SAF, notifications, retry, filename, thumbnail, settings/library/download state |
| `src/androidTest` (device/emulator) | `ui/components/ComponentSemanticsTest` | Compose `createComposeRule` + `AndroidJUnit4` | C's semantics/TalkBack audit: roles, names, progress, touch targets (checklist F) |
| `src/androidTest` (device/emulator) | `ui/{download,library,settings}/*ScreenTest`, `*SnapshotTest` | Compose test rule | E/F UI state and on-device snapshot cases (checklist C/D) |
| `src/androidTest` (device/emulator) | `data/db/*`, `data/prefs/*` | AndroidJUnit4 | Room and DataStore persistence round-trips (checklist A-22/A-23) |

C's original `.kt.template` files remain in `ui/theme/qa/` and
`ui/components/qa/`; the relocated classes above are copies, not replacements.
The relocation targets and required Gradle snippets are specified in
`ui/theme/qa/SNAPSHOT_SETUP.md`.

## W4 execution notes

- Engine, data, UI and worker suites consume the read-only repo-root
  `fixtures/` JSON. No test makes a live network call. The **only** live URL in
  the project is used once in the physical-device pass (checklist section H).
- `EngineContractChecks` resolves `fixtures/` by walking up from the working
  directory; `-Dsaaaveit.fixtures.root=<dir>` overrides it. Do not edit fixtures.
- Snapshot baselines are captured and compared **only in W4**, into
  `android/qa/snapshots/theme/` and `android/qa/snapshots/components/`, on the
  frozen build with reduced motion, fixed locale/timezone/clock and local
  thumbnails. No baseline is committed by the build waves.
- Any W4 failure goes to a fix branch and re-runs the **whole** gate from the
  top — there are no incremental device/test loops.
- Nothing in this directory grants permission to run a test before W4.
