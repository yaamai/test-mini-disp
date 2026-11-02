# Validation Results

Status: **pending** — populated during hardware validation (T057, T058, T059, T062, T063, T067).

## Environment

- Device / emulator model: _TBD_
- Android version: _TBD_
- smaclo APK build (commit / build time): _TBD_
- Display firmware / unit: _TBD_

## Results

| Task | Criterion | Expected | Actual | Pass/Fail | Date | Notes |
|------|-----------|----------|--------|-----------|------|-------|
| T057 | Instrumented tests (`connectedDebugAndroidTest`) | all pass | | | | |
| T058 | quickstart Test 1 — time correction ≤10s (SC-001) | pass | | | | |
| T058 | quickstart Test 2 — notification transfer functional (SC-002 part) | pass | | | | |
| T058 | quickstart Test 3 — weather per interval (SC-003) | pass | | | | |
| T067 | SC-002 statistical gate | ≥475/500 (≥95%) success count | | | | procedure: quickstart.md Test 2 |
| T059 | 24h soak — connection stability (SC-004) | ≥24h continuous | | | | |
| T062 | Battery impact (NFR-001) | ≤5% / 24h | | | | `adb shell dumpsys batterystats` |
| T063 | quickstart final pass + doc reconciliation | pass | | | | |

## Sign-off

- Gates green (`testDebugUnitTest`, `lintDebug`, `detekt`, `ktlintCheck`): _TBD_
- Constitution checklist (I-V): _TBD_
- Date / validator: _TBD_
