# Flexible Sync Intervals — Plan

**Spec**: 006-flexible-sync-intervals
**Date**: 2026-10-18

## Constitution alignment

- III Test-First: `SyncIntervalOptionsTest` rewritten first (expanded
  presets, custom = −1, clamps — RED against the old API).
- IV Contract: no BLE/protocol change; storage keys unchanged.
- V Simplicity: no new dependencies; the pure option object + one dialog
  layout; consumers (`SyncScheduler`, `TimeSyncManager`,
  `WeatherManager`) already read the persisted ints.

## Technical approach

| FR | Approach | Key files |
|----|----------|-----------|
| FR-032 | `SyncIntervalOptions`: `*_PRESETS` lists, `*_MIN_*`/`*_MAX_*` bounds, `timeSyncIndex`/`weatherUpdateIndex` return −1 for non-presets, `clamp*` helpers | `schedule/SyncIntervalOptions.kt` |
| FR-033 | `SettingsActivity`: spinner items = preset labels (+ leading `Custom (…)` row when the stored value is custom) + trailing `Custom…`; custom dialog with numeric input, range error, cancel-revert | `settings/SettingsActivity.kt`, `res/layout/dialog_custom_interval.xml`, `values/strings.xml` |

Labels switch to short forms (`Every 6 h` / `Every 10 min`) so the new
1/1440/168 edge values stay readable without plural handling.

## Risks

- Programmatic `setSelection` re-fires the spinner listener: guarded by a
  suppress flag cleared in `post {}`.
- Dialog dismissal paths (cancel / back) must restore the stored
  selection — handled via `setOnCancelListener` re-render.
