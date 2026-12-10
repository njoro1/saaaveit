# Device Harness

Visual, interactive harness for testing Saaaveit on a real Android device. Use this instead of guessing from code: capture screenshots, inspect UI, tap/swipe/type like a user.

## Prerequisites

- Android SDK platform-tools (`adb`) installed. Harness auto-detects `$LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe` or uses `adb` on PATH.
- Device connected/authorized. Set `ANDROID_SERIAL` or pass `--serial`.
- Python 3.

## Quick start

```powershell
$env:ANDROID_SERIAL='LG-US998 (serial redacted)'
python android/qa/harness.py launch
python android/qa/harness.py observe
```

`observe` saves a screenshot to `android/qa/.harness/screens/` and prints a compact UI element summary (from uiautomator dump when available). **Read the screenshot path with the Read tool to view it visually.**

## Commands

| Command | Purpose |
|---|---|
| `screenshot [--out PATH]` | Capture screen PNG. Prints path. |
| `observe` | Screenshot + UI dump summary. Primary "eyes" command. |
| `dump` | UI dump only. |
| `tap X Y` | Tap coordinates. |
| `tap-text TEXT [--exact] [--index N]` | Tap element by visible text/content-desc. |
| `tap-id RESOURCE_ID [--index N]` | Tap element by resource id/test tag. |
| `tap-desc DESC [--exact] [--index N]` | Tap element by content-desc. |
| `swipe X1 Y1 X2 Y2 [DURATION_MS]` | Swipe gesture. |
| `text TEXT` | Type text (ADB input). |
| `key KEYCODE` | Send keyevent (e.g. 4=Back, 3=Home, 66=Enter). |
| `launch` | Launch `io.saaaveit.app/.MainActivity`. |
| `stop` | Force-stop app. |
| `activity` | Print resumed activity. |
| `wait-text TEXT [--timeout SECS]` | Wait until text appears. |
| `wait-gone TEXT [--timeout SECS]` | Wait until text disappears. |

## Workflow

1. `launch` / `observe` - see current state.
2. Interact (`tap-*`, `swipe`, `text`, `key`).
3. `observe` again - verify result visually.
4. Repeat. Treat it like a real user: check layout, spacing, affordances, copy, empty states, errors, loading.

## Notes

- Screenshots/dumps are written to `android/qa/.harness/` (gitignored).
- Compose root sets `testTagsAsResourceId = true` so test tags can surface as resource IDs.
- `observe` always captures a screenshot even if dump fails.
- This harness is for development evaluation, not the W4 gate. W4 gate remains governed by `W4_CHECKLIST.md`.

## Dump recovery (no reboot needed)

Primary dump path does **not** use `uiautomator dump`: the debug-only
`HarnessAccessibilityService` (plus an identical `...Alt` component) serializes
the active window to app-private `files/window_dump.xml` when the harness
touches `files/harness_dump_request` via `run-as`. Fallback is `uiautomator
dump` if the accessibility path fails.

Why two service components: on the LG/API 28 device, reinstalling the debug
APK while a service is bound leaves a DEAD connection record in system_server
that blocks rebinds of that component (survives settings toggles and even
keep-data uninstall; only a reboot clears it). The second component is a
fresh identity the system binds normally, so the harness enables both and
whichever is not wedged serves dumps.

If a dump times out, the harness automatically relaunches the app (clears
stopped-state) and toggles `enabled_accessibility_services` off/on to force
AccessibilityManagerService to rebind, then retries once. **Do not force-stop
the app as a recovery step** — that is what wedges bindings; `harness stop`
exists only to stop the app deliberately, and the next dump recovers via the
relaunch+rebind path above.

Requires a **debug** build (the services live in the debug source set and
`run-as` needs a debuggable APK).
