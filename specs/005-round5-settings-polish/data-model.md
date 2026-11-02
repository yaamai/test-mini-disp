# Data Model — Round 5

## LastSyncTracker (amended, 004 FR-025 → 005 FR-029)

One slot per kind instead of a single overwritten record:

| Flow | Type | Notes |
|------|------|-------|
| `time` | `StateFlow<LastSyncRecord?>` | latest TIME attempt |
| `weather` | `StateFlow<LastSyncRecord?>` | latest WEATHER attempt |

`record(record)` dispatches to the slot matching `record.kind`; `clear()`
resets both. Callers from 004 are unchanged.

Home renders each non-null slot as one line
`HH:mm · <kind>[ failed] · <detail>`, newest visual order: time, weather;
the block is hidden when both slots are empty.

## SyncIntervalOptions (new, 005 FR-030)

> Amended by 006-flexible-sync-intervals: wider presets, custom ranges and
> the `Custom…` dialog. The table below is the original 005 contract.

| Property | Value |
|----------|-------|
| `TIME_SYNC_MINUTES` | `[5, 10, 15, 30, 60]` (default 10 → index 1) |
| `WEATHER_UPDATE_HOURS` | `[3, 6, 12, 24]` (default 6 → index 1) |
| `timeSyncIndex(minutes)` | index of the exact value; otherwise the default's index |
| `weatherUpdateIndex(hours)` | index of the exact value; otherwise the default's index |

Persistence stays in `AppSettings.timeSyncIntervalMinutes` /
`weatherUpdateIntervalHours` (unchanged keys, `require(> 0)` guard);
`SyncScheduler` already re-reads them on every schedule call.

## Settings screen (005 FR-030)

- `settings/SettingsActivity` — two labeled `Spinner`s + manifest entry.
- Entry point: `btn_settings` (TextButton "Settings") at the top-end of
  Home, next to the app title.
- On selection: persist → `SyncScheduler.scheduleTimeSync()` /
  `scheduleWeatherUpdate()` (replaces the pending alarm via
  `FLAG_UPDATE_CURRENT`) → toast confirmation.

## Strings / links (005 FR-026/FR-031)

| Key | Value |
|-----|-------|
| `workbench_title` | `Notifications` |
| `weather_api_key_website` | `Get an API key: https://openweathermap.org` |
| `settings_title` | `Settings` |
| `settings_time_interval_label` | `Time sync interval` |
| `settings_weather_interval_label` | `Weather update interval` |
| `last_sync_line` | `%1$s · %2$s · %3$s` (time, outcome, detail) — per-line now |
