# Feature Specification: Round 5 — Settings Screen & Dark-Mode Polish

**Feature ID**: 005-round5-settings-polish
**Date**: 2026-10-18
**Status**: implemented
**Parent**: 004-round4-field-fixes
**Note**: FR-030's fixed choice lists were expanded with custom values by
006-flexible-sync-intervals.

Round-5 field feedback: six items — screen-title wording, two dark-mode
legibility defects (tonal button text, bottom-nav selection contrast), the
last-sync line overwriting time with weather, missing interval settings UI,
and a homepage link in the API-key dialog.

## User Problem

Field use revealed:

1. The Notifications tab's screen title still reads "Notification test".
2. In dark mode the Rules/Clear tonal buttons show a background but no
   readable text: `Theme.Smaclo` hardcodes the Material3 **light** color
   tokens (identical to M3 baseline light), so containers stay light while
   the night parent supplies *light* `colorOnSecondaryContainer` text —
   light text on a light container.
3. The bottom-nav selection colors are hardcoded dark resources on a
   night `colorSurface` bar: unselected reads black-ish and selected reads
   dark purple — insufficient contrast; both should be brighter in dark
   mode.
4. The Home last-sync line keeps only the most recent attempt, so a time
   sync and a weather update overwrite each other; the user wants both.
5. Sync intervals (time: minutes, weather: hours) are persisted by
   `AppSettings` and consumed by every job, but there is no screen to
   change them (defaults: 10 min / 6 h).
6. The API-key dialog gives no way to reach OpenWeatherMap to obtain a key.

## Desired Behavior

- FR-026: The workbench screen title (in-app header, task-recents and the
  manifest label) reads **Notifications**, matching its bottom-nav
  destination.
- FR-027: Top-right tonal buttons (Rules, Clear, and every other
  `TonalButton`) render readable text in both light and dark mode; the
  theme stops overriding Material3 color tokens with light-only values so
  containers and their content colors stay paired per mode.
- FR-028: Bottom-nav item colors follow theme attributes
  (`colorPrimary` selected / `colorSecondary` unselected): dark mode gets
  the bright M3 night values (#D0BCFF-class selected) while light mode
  keeps today's appearance.
- FR-029: The Home last-sync block shows the latest time sync **and** the
  latest weather update as separate lines (kind, wall-clock time,
  outcome/detail); each kind keeps its own slot instead of one
  overwritten record.
- FR-030: A Settings screen (opened from Home) offers a time-sync
  interval picker (5/10/15/30/60 minutes) and a weather-update interval
  picker (3/6/12/24 hours); selections persist to `AppSettings` and
  immediately reschedule the corresponding alarm.
- FR-031: The API-key dialog contains a link to the OpenWeatherMap
  homepage (`https://openweathermap.org`) that opens in the browser.

## Scenarios (traces)

- FR-027/FR-028: In dark mode, Rules shows light text on its dark
  container, and the nav shows a bright-purple selected item with a light
  unselected label — clearly distinguishable.
- FR-029: After Sync now (time OK) and a weather update, Home shows
  `14:32 · Time sync · …` and `14:33 · Weather · 21°C Clear` together.
- FR-030: Settings → time interval "Every 15 minutes" → the next time
  alarm fires 15 minutes later (scheduler re-reads the persisted value).
- FR-031: API key dialog → tap the homepage link → browser opens
  OpenWeatherMap.

## Out of Scope

- Custom (free-text) interval values — fixed choice lists only.
- Persisting last-sync history across process death.
- Per-screen dark theme tuning beyond what the M3 defaults provide.
