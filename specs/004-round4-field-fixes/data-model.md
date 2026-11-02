# Data Model — Round 4 Field Fixes

## LastSyncRecord (new)

Session-scoped snapshot of the most recent sync attempt, held by
`LastSyncTracker` as a `MutableStateFlow<LastSyncRecord?>`.

| Field | Type | Notes |
|-------|------|-------|
| kind | `LastSyncRecord.Kind` | `TIME` or `WEATHER` |
| success | `Boolean` | attempt outcome |
| detail | `String` | TIME: synced instant (ISO-8601); WEATHER: `21°C Clear` style summary; failure: error message |
| at | `java.time.Instant` | when the attempt finished |

Tracker API:

- `val latest: StateFlow<LastSyncRecord?>`
- `fun record(record: LastSyncRecord)`
- `fun clear()` (tests)

Not persisted; cleared on process death (same policy as the 003
diagnostics log).

## Weather code representation (amended)

| Representation | Before (001) | After (004 FR-021) |
|----------------|--------------|---------------------|
| Wire bytes 4-5 | little-endian (`12 00` for FOGGY) | big-endian (`00 12` for FOGGY) |
| `WeatherData.weatherCode` hex string | low-first hex (`3500` for HAZE) | code-value hex (`0035` for HAZE) |
| Formatter `code 0x…` | numeric value (unchanged) | numeric value (unchanged) |

`WeatherCodeMapper.mapToBytes` returns `[high, low]`; `mapFromBytes`
decodes `(b[0] shl 8) or b[1]`.

## UI ids (new/changed)

| Id | Screen | Notes |
|----|--------|-------|
| `tv_last_sync` | activity_main | under `btn_sync_now`, one line, `textAppearanceBodySmall` |
| `btn_rules` | activity_workbench | style → `Widget.Material3.Button.TonalButton` |
| `btn_clear_log` | activity_log | style → `Widget.Material3.Button.TonalButton` |
| `bottom_nav_item_color` | res/color | selector: `state_selected` → `smaclo_primary`, else `smaclo_secondary` |
