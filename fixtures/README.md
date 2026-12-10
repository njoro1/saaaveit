# Fixtures — frozen Wave-0 behavioural oracle

These files record the shape and values of the desktop app's inspection and
failure payloads for the native Android port. They are **read-only after Wave 0**.

- Consumed by the **engine, data, UI and worker** test suites via
  `FixtureMediaEngine` and the shared `ContractTest`; no suite may invent its own
  payload shape.
- **Changing a fixture is a contract patch**, not a local edit: propose it to C0.
  A breaking change re-opens Wave 0 and must be acknowledged by every agent
  (see `ANDROID_PLAN.md` §11.4 and §11.6).
- No file here is a live URL. The `thumbnail` strings are recorded test values;
  tests cache or stub them and never fetch them. No network, device or test run
  is involved in producing or consuming these files during the build waves.

## Provenance

Values and shapes are taken from the desktop test payloads, which remain the
behavioural oracle:

- `tests/test_youtube_media.py` — format list (ids 616/398/270/136/18/140),
  heights, codec preference order, identity fields, duration coercion, error
  translation.
- `tests/test_subtitle_tracks.py` — manual-first ordering, duplicate codes with
  different kinds, `Name · manual/auto` labels, original-language and
  region-variant default rules, `live_chat` exclusion.
- `tests/test_downloader_bridge.py` — payload identity, codec/resolution matrix,
  per-leg outcomes, queue/retry semantics and the failure-banner fields.
- Failure wording follows `src/media_source.py::_translate_ytdlp_error` and
  `app/bridge.py::_classify_failure` / `_set_failure`. `throttled` is the
  Android-new code required by `ANDROID_PLAN.md` §5.2 (the current desktop
  classifier has no 429 branch).

## `InspectionResult` shape (ANDROID_PLAN.md §5.1)

Top level, camelCase to match the frozen Kotlin DTO:

| Field | Type | Notes |
|---|---|---|
| `title` | string | Video title. |
| `videoId` | string | Stable id, also the thumbnail cache key. |
| `thumbnail` | string | Recorded http/https value; cached locally before display. |
| `duration` | int | Whole seconds; `0` when unknown/unusable. |
| `uploader` | string | Channel; `""` when absent. |
| `language` | string | Service original language code; `""` when unknown. |
| `codecs` | string[] | ids in preference order: `av1`, `vp9`, `h264`. |
| `resolutions` | int[] | Heights, descending; synthesize `best` in the UI. |
| `formats` | FormatOption[] | Best row first, then height desc, then AV1→VP9→H.264. |
| `subtitleTracks` | SubtitleTrack[] | Manual tracks first, then auto, each group sorted by code. |
| `defaultSubtitleTrack` | string | Default **code**; `""` means none. Manual wins over auto. |

`FormatOption`: `key`, `codec`, `height`, `ext`, `fps`, `sizeBytes`,
`mergeRequired`, `label`.

- `key` is the stable persisted stream key, not a yt-dlp `-f` string:
  `v:<videoId>` for a muxed stream, `v:<videoId>+a:<audioId>` for a video-only
  stream that needs an ffmpeg mux, and `best` for the synthesized row. Retry
  replays this key verbatim.
- `height` is `null` only on the `best` row. `fps` and `sizeBytes` are `0` when
  unknown. For merge rows `sizeBytes` is the desktop's video + best-audio
  estimate.
- `mergeRequired = true` means ffmpeg `-c copy` muxing is needed.

`SubtitleTrack`: `code`, `name`, `kind`, `label`, `isOriginal`.

- `kind` is `manual` or `auto`. The same `code` may appear twice with a different
  `kind` — these are different files. **Selection must carry code *and* kind**
  (`code + "|" + kind`); `defaultSubtitleTrack` records only the code as the
  desktop does, so it is not sufficient on its own to identify a track.
- `isOriginal` uses base-language matching (`pt` matches `pt-BR`). `live_chat`
  is never a track.

## Failure shape (`fixtures/failures/*.json`)

`code`, `title`, `detail`, `remediation`, `sourceLine`. `code` is one of
`throttled`, `restricted`, `unavailable`, `network` (ANDROID_PLAN.md §5.2);
`sourceLine` is the raw recorded error line that the `ErrorMapper` must classify,
and the other four fields are what the structured failure banner renders. The
detail/remediation strings are human-facing and must not be replaced by raw
stack traces.

## File catalogue

| File | Purpose |
|---|---|
| `inspection_standard.json` | AV1/VP9/H.264 matrix, manual + auto English/Japanese tracks with duplicate codes, Japanese original, two merges plus one muxed row. |
| `inspection_auto_only.json` | Auto-captions only, many languages, `pt-BR` original via base-language match. |
| `inspection_video_only.json` | No subtitle tracks — empty picker / video-only leg state. |
| `failures/throttled.json` | HTTP 429 on a subtitle fetch. |
| `failures/restricted.json` | Sign-in / bot-check gate. |
| `failures/unavailable.json` | Removed or private video. |
| `failures/network.json` | Connection dropped / 503. |
