# Tasks — Flexible Sync Intervals

**Status legend**: [ ] not started, [X] done

## Phase 0: RED

- [X] T001 Rewrite `SyncIntervalOptionsTest` (expanded presets incl. long
      options, custom index −1, bounds, clamps).

## Phase 1: Behavior

- [X] T002 `SyncIntervalOptions`: presets, bounds, index/−1, clamps.

## Phase 2: UI

- [X] T003 `SettingsActivity`: spinner rebuild (custom row + `Custom…`
      entry, suppress-flag guard, cancel re-render).
- [X] T004 `dialog_custom_interval.xml` + validation dialog + strings
      (short labels, custom display, range/error text).

## Phase 3: Verify

- [X] T005 Full gate green; 005 spec pointer + README updated; temp logs
      deleted.
- [X] T006 Device re-verification checklist recorded (long presets,
      custom save, invalid input, cancel revert, alarm timing).
