# Workstream E — Download screen

Production files here are the only files this workstream owns under `src/main`.
Tests are authored in the mirrored packages:

- `src/test/java/io/saaaveit/app/ui/download/` — ViewModel behaviour
- `src/androidTest/java/io/saaaveit/app/ui/download/` — Compose UI states and snapshots

Nothing was executed; no device, live URL or commit was involved.

## What is implemented

- `DownloadViewModel`: `StateFlow<DownloadUiState>` with 600 ms URL debounce, an
  `AtomicInteger` generation token that drops stale inspections, preselection
  from `defaultSubtitleMode`, one shared format-selection store (BoundComboBox
  invariant), composite `code|kind` subtitle selection, SAF folder state,
  download/queue/start/completed primary-action semantics, and a blocked reason.
- `DownloadScreen`: Video / Format / Subtitle / Save cards, skeleton hero,
  locally cached thumbnail only, Best-first format table, None + English +
  More-subtitle picker, "Fetch subtitle only", SAF folder row, honest stages and
  progress, per-leg StatusMark rows, Open actions, structured failure banner and
  a pinned Download/Cancel bar. Single column on phones, two columns at >=600 dp.

## Contract patches (applied at W3 integration)

1. **Shared primary action**: `DownloadPrimaryAction` now lives in
   `navigation/Routes.kt`; `DownloadFormatting.kt` keeps only a typealias for
   authored tests/previews. `DownloadUiState.pendingCount` mirrors the queue,
   so "Add to queue" while a job runs is derived from the one state flow.
2. **Cached thumbnail**: `DownloadUiState.cachedThumbnailPath` is published by
   `HiltDownloadViewModel` via D's `ThumbnailCache`; the host `thumbnailPath`
   parameter remains only as a preview/test fallback. Remote http(s) values are
   never used as an image model.
3. **Readiness blocking**: `blockedReason` currently covers folder, selection,
   inspection error and active failure. Engine/ffmpeg readiness lives in workstream
   F's Settings state; a shared readiness use case should feed it here.
4. **Status vocabulary**: `Tokens.StatusMarkState` has no `INFO`, so a running job
   maps to `OK`. Add `INFO` if the status dot must distinguish running from done.
5. **DI / ports (done)**: `DownloadRoute` uses `hiltViewModel<HiltDownloadViewModel>()`;
   `DownloadJobController` is bound in `di/AppBindings.kt` over D's queue. A
   factory-based seam (`DownloadRouteWithViewModel` / `DownloadScreen`) remains
   for Compose tests.
6. **Filename template (done)**: `outBaseName` is rendered by D's
   `util/FilenameTemplate.renderBase(...)`; the local renderer was removed.
7. **Snapshot harness**: no Roborazzi/Paparazzi dependency exists in the frozen
   catalog, so `DownloadSnapshotTest` uses Compose `captureToImage()` and only
   asserts a stable non-empty frame. Workstream H records baselines and wires the
   comparison library in W4.
8. **Build files (G)**: if snapshots are to keep `captureToImage`, no change is
   needed; if Roborazzi is adopted, add its plugin/dependency there — not here.
