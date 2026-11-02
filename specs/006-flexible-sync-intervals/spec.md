# Feature Specification: Flexible Sync Intervals

**Feature ID**: 006-flexible-sync-intervals
**Date**: 2026-10-18
**Status**: implemented
**Parent**: 005-round5-settings-polish (amends FR-030)

## User Problem

The round-5 settings screen only offers short fixed presets (time:
5–60 minutes; weather: 3–24 hours). The user wants more flexible values —
notably longer weather intervals, which stay far under the OpenWeatherMap
free-tier budget (1,000 requests/day; even 1 request/day would fit).

## Desired Behavior

- FR-032: The interval pickers offer expanded presets plus a **Custom…**
  entry:
  - Time sync: presets 1, 2, 5, 10, 15, 30, 60, 120, 240, 480, 1440
    minutes; custom values allowed in 1–1440 minutes.
  - Weather update: presets 1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168 hours;
    custom values allowed in 1–168 hours.
- FR-033: Choosing **Custom…** opens a numeric-input dialog that validates
  the value against the allowed range (invalid input shows an error and
  keeps the dialog open; cancel reverts the spinner to the stored value).
  A stored custom value is shown as `Custom (N min)` / `Custom (N h)`.
  Saved values persist via the existing `AppSettings` keys and reschedule
  the matching alarm exactly as presets do; the pure option object
  resolves non-preset values to a custom marker (index −1) and clamps
  values into range.

## Scenarios

- Weather interval → `Custom…` → `40` → OK: toast "Weather update: Every
  40 h", spinner shows `Custom (40 h)`, the next weather alarm fires in
  40 hours.
- Time interval → `Custom…` → `0` → OK: error "Enter a whole number
  between 1 and 1440", dialog stays open.
- Stored `999` minutes (legacy/edge): settings screen shows
  `Custom (999 min)` selected until changed.

## Out of Scope

- Unit switching (always minutes for time, hours for weather).
- Per-interval battery or quota estimation UI.
