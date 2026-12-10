# W4 verification assets — authorship vs execution

These files are **verification assets, authored during the build waves and not
executed**. No test suite has been run, no emulator has been started, and no
physical device has been touched to produce them.

Source of truth: `ANDROID_PLAN.md` §9, §11.5, §11.6, §11.8 and
`ANDROID_PROGRESS.md` rules.

## Policy

- **W0–W3:** agents write code and test suites. CI runs `assembleDebug`,
  `detekt`, `ktlintCheck` and `licenceCheck` only — compile and static analysis.
  No test task, no emulator, no device.
- **W4:** the whole app is already code-complete and frozen. The single
  verification gate runs every suite once, in order:
  1. `W4_CHECKLIST.md` — the 100% checklist, all-or-nothing.
  2. `scenarios.md` — the E2E procedures, A–G offline with `FakeMediaEngine`,
     H on the one physical device with a live URL.
- **Any failure** goes to a fix branch; the **whole gate is re-run** from the
  top. There are no incremental device checks or test-and-fix loops.
- Release happens only when every box is checked with evidence attached.

## Files

| File | Purpose |
|---|---|
| `W4_CHECKLIST.md` | The authoritative, checkbox-by-checkbox 100% gate. |
| `scenarios.md` | Concrete preconditions, steps and expected results for each scenario. |
| `README.md` | This policy note. |

## Who may check a box

The coordinator, on the frozen build, after observing a pass and attaching
evidence (test report, snapshot diff, screenshot, log excerpt or device
recording). An agent may not check off its own work.
