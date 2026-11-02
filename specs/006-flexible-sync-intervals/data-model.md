# Data Model — Flexible Sync Intervals

## SyncIntervalOptions (amended, 005 FR-030 → 006 FR-032)

| Member | Value / behavior |
|--------|------------------|
| `TIME_SYNC_MIN_MINUTES` / `TIME_SYNC_MAX_MINUTES` | 1 / 1440 |
| `WEATHER_UPDATE_MIN_HOURS` / `WEATHER_UPDATE_MAX_HOURS` | 1 / 168 |
| `TIME_SYNC_PRESETS` | `[1, 2, 5, 10, 15, 30, 60, 120, 240, 480, 1440]` |
| `WEATHER_UPDATE_PRESETS` | `[1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168]` |
| `timeSyncIndex(minutes)` | preset index, or −1 when the value is custom |
| `weatherUpdateIndex(hours)` | preset index, or −1 when the value is custom |
| `clampTimeSyncMinutes(value)` | coerce into 1..1440 |
| `clampWeatherUpdateHours(value)` | coerce into 1..168 |

Storage keys (`time_sync_interval_minutes`,
`weather_update_interval_hours`) and `AppSettings` defaults (10 min / 6 h,
both presets) are unchanged; every consumer keeps reading the same ints.

## Settings UI (006 FR-033)

Spinner items per row:

- stored value is a preset → preset labels + `Custom…`, selection = preset
  index;
- stored value is custom → leading `Custom (N min)` / `Custom (N h)` row +
  preset labels + `Custom…`, selection = 0.

`Custom…` opens `dialog_custom_interval.xml` (range hint +
`TextInputEditText` number input). OK validates strictly against the
range (error keeps the dialog open); a valid value persists, reschedules
the alarm, toasts the label, and re-renders the spinner. Cancel/back
re-renders from the stored value.

## Strings

| Key | Value |
|-----|-------|
| `settings_time_option` | `Every %1$d min` |
| `settings_weather_option` | `Every %1$d h` |
| `settings_custom_option` | `Custom…` |
| `settings_custom_time_display` | `Custom (%1$d min)` |
| `settings_custom_weather_display` | `Custom (%1$d h)` |
| `settings_custom_range_time` | `Allowed: %1$d–%2$d minutes` |
| `settings_custom_range_weather` | `Allowed: %1$d–%2$d hours` |
| `settings_custom_invalid` | `Enter a whole number between %1$d and %2$d` |
