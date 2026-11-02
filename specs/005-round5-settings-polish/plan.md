# Round 5 — Settings & Dark-Mode Polish — Plan

**Spec**: 005-round5-settings-polish
**Date**: 2026-10-18

## Constitution alignment

- III Test-First: `LastSyncTrackerTest` is rewritten first (dual-kind
  slots — RED against the single-slot API) and `SyncIntervalOptionsTest`
  is new (RED); picker option lists are pure and unit-tested.
- IV Contract: no wire-protocol change; all six items are UI/config.
- V Simplicity: intervals already persist via `AppSettings` and every
  consumer already reads them — the feature is one Activity + one pure
  options object; no new dependencies.

## Root-cause analysis (FR-027/FR-028)

`Theme.Smaclo` overrides `colorPrimary`, `colorPrimaryContainer`,
`colorOnPrimary`, `colorSecondary`, `colorSecondaryContainer`,
`colorOnSecondary`, `colorError`, `colorOnError` with **fixed Material3
baseline-light values** (verified identical to M3 light defaults) and the
project ships no `values-night` resources. In dark mode:

- Tonal buttons: container = our fixed light `#E8DEF8`,
  text = parent-night `colorOnSecondaryContainer` (light) → invisible.
- Bottom nav: bar = `?attr/colorSurface` (night dark) vs selector colors
  hardcoded to `@color/smaclo_primary/secondary` (dark) → near-zero
  contrast.

Fix: delete the token overrides (light mode resolves to the same M3
baseline values → zero light-mode change; night inherits paired M3 night
tokens) and point `bottom_nav_item_color.xml` at `?attr/colorPrimary` /
`?attr/colorSecondary`.

## Technical approach

| FR | Approach | Key files |
|----|----------|-----------|
| FR-026 | Change `workbench_title` string | `values/strings.xml` |
| FR-027 | Remove color-token items from `Theme.Smaclo` | `values/themes.xml` |
| FR-028 | Selector items → theme attrs | `res/color/bottom_nav_item_color.xml` |
| FR-029 | `LastSyncTracker` gets one `StateFlow` slot per `Kind` (`record()` dispatches by kind); Main renders both lines via `combine` | `LastSyncTracker.kt`, `MainActivity.kt` |
| FR-030 | `SyncIntervalOptions` (pure lists + index resolution) + `SettingsActivity` with two Spinners; selection persists and reschedules; entry button on Home | `schedule/SyncIntervalOptions.kt`, `settings/SettingsActivity.kt`, `activity_settings.xml`, `activity_main.xml`, manifest |
| FR-031 | Link TextView (`autoLink="web"`) under the key input | `dialog_api_key.xml`, `strings.xml` |

## Risks

- Removing theme token overrides assumes M3 light defaults equal the
  removed values — verified equal (6750A4/625B71/EADDFF/E8DEF8/FFFFFFFF/
  B3261E), so light mode is unchanged.
- Alarm reschedule uses the existing `scheduleJob` + `FLAG_UPDATE_CURRENT`
  path already exercised at startup (no new scheduler code).
