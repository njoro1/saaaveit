# F-Droid metadata (en-US) — skeleton

This directory holds the F-Droid store metadata for the native Android port.
The text files are derived from the desktop `README.md` and `ANDROID_PLAN.md`;
they describe the **actual v1 scope**, not a wish list.

This is a skeleton only. No screenshots, icons or binaries are stored here yet,
and none should be invented.

## Files

| File | Purpose | Status |
| --- | --- | --- |
| `title.txt` | App title (F-Droid limit: 30 characters) | Drafted |
| `short_description.txt` | One-line summary (limit: 80 characters) | Drafted |
| `full_description.txt` | Plain-text long description, privacy note and v1 limits | Drafted |
| `changelogs/1.txt` | Changelog for version code 1 | Drafted |
| `screenshots/` | Store screenshots | **Not present — see below** |

## Facts reflected in the copy

- No account, no telemetry, no network endpoint beyond the video host.
- Files stay on the device, in the save folder the user chooses; settings and
  history stay local too.
- No automatic update check — a manual "Check for updates" link opens GitHub
  Releases; engine changes arrive only with a new APK.
- GPLv3, with `LICENSE` and `THIRD_PARTY.md` shipped in the Android source tree
  (owned by W0-F, not by this workstream).
- One signed APK for GitHub Releases and F-Droid; no Play Store, no AAB.
- Honest v1 scope: core download flow, history and settings. **No command
  palette and no quick-actions sheet on mobile**, no CLI, no playlist browser.

## Screenshots

Screenshots will be **generated from the W4 snapshot tool** (Roborazzi/Paparazzi
snapshots of all screens across dark/light themes, accents and states) after the
single W4 verification gate on the frozen build. Until then this directory
contains no image files; do not add mock-ups, desktop captures or fabricated
screenshots.

When W4 produces them, copy the approved PNGs into `screenshots/` and verify
F-Droid's size and naming requirements before release.

## Related workstreams

- Gradle wrapper, GPLv3 licence and `THIRD_PARTY.md`: workstream W0-F.
- CI compile/lint job: `.github/workflows/android-ci.yml` (this workstream).
- Signed APK / release packaging: later waves; no release binary is stored here.
