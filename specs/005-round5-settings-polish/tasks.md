# Tasks — Round 5

**Status legend**: [ ] not started, [X] done

## Phase 0: RED

- [X] T001 Rewrite `LastSyncTrackerTest` for per-kind slots (time and
      weather independent; same kind replaces).
- [X] T002 Add `SyncIntervalOptionsTest` (option lists, default indices,
      unknown-value fallback).

## Phase 1: Behavior

- [X] T003 `LastSyncTracker`: `time`/`weather` flows, `record()` dispatch,
      `clear()` both.
- [X] T004 Main: render both last-sync lines via `combine`.
- [X] T005 `SyncIntervalOptions` pure object.

## Phase 2: UI

- [X] T006 `workbench_title` → "Notifications".
- [X] T007 Theme: remove light-only color-token overrides (FR-027);
      nav selector → `?attr/colorPrimary` / `?attr/colorSecondary`
      (FR-028).
- [X] T008 `SettingsActivity` + layout + manifest + Home entry button.
- [X] T009 API-key dialog homepage link (`autoLink="web"`).

## Phase 3: Verify

- [X] T010 Full gate green; README + this spec updated; temp logs
      deleted.
- [X] T011 Device re-verification checklist recorded (dark-mode buttons,
      dark-mode nav, dual last-sync, settings intervals, title, link).
