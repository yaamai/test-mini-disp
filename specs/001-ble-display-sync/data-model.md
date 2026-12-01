# Data Model: ble-display-sync

**Created**: 2026-10-07
**Feature**: ble-display-sync

## Entities

### Smartphone
*Primary entity representing the Android device running the smaclo app.*

| Field | Type | Description | Validation |
|-------|------|-------------|------------|
| id | String | Unique smartphone identifier | Required; UUID format |
| model | String | Device model name | Optional |
| os_version | String | Android OS version | Required; format "X.Y.Z" |
| ble_status | String | Current BLE connection status | Enum: [disconnected, connecting, connected, error] |
| last_sync | DateTime | Last time correction performed | Optional |
| permissions | Object | Required permissions state | Required; must have [location, bluetooth, notifications] |
| ble_service_uuid | String | BLE service UUID for device filtering | Required; "BF400001-DFE4-4CE7-AC84-75737BE65351" |
| ble_write_characteristic_uuid | String | BLE write characteristic UUID | Required; "BF400002-DFE4-4CE7-AC84-75737BE65351" |

> **Note (analysis finding F4)**: the protocol payload fields previously listed on this entity
> (`time_correction_command`, `weather_code`, `humidity_percent`, `wind_speed`, `visibility`,
> `location_code`) are **payload fields, not Smartphone attributes**, and were misassigned here.
> They have been relocated or removed:
> - `time_correction_command` (format `"0201YYMMDDHHMMSSWD" + STATE`, where STATE = `00` set /
>   `01` query; device-verified layout — fields start at byte 2) is produced by the time payload
>   encoder - see the Time Sync Command in `contracts/ble-contracts.md` - and is not a persisted field.
> - `weather_code` was moved to `WeatherData` below.
> - `humidity_percent`, `wind_speed`, `visibility` and `location_code` are **not part of the
>   weather protocol** (the display has no region to show them) and have been removed entirely.

**Relationships**:
- has_one_active_display: One paired display connection
- fetches_periodic_weather: Weather data fetched at defined intervals
- forwards_notifications: Notification summaries sent to display (device-specific format)
- sends_time_correction: Applies BLE time sync command to display

---

### Display
*Entity representing the BLE display device that receives data from the smartphone.*

| Field | Type | Description | Validation |
|-------|------|-------------|------------|
| id | String | Unique display identifier | Required; UUID format |
| last_received_time | DateTime | Last successful data reception | Optional |
| last_notification | String | Last notification content summary | Optional |
| last_weather | String | Last weather information shown | Optional |
| connection_status | String | Current BLE connection state | Enum: [disconnected, connected, reconnecting] |

> **008 FR-037 note**: `connection_status` is owned by the single
> connection owner (`ConnectionManager`); the Home UI, `TransferBus`
> publish/clear and the transfer gate all read that one flow. Previously
> each `BleManager` instance kept a private status that could diverge
> (analysis: `specs/001-ble-display-sync/connection-recovery.md` §4.5).

**Relationships**:
- belongs_to_one_smartphone: Paired smartphone instance

---

### WeatherData
*Entity representing current weather information transmitted to the display.*

| Field | Type | Description | Validation |
|-------|------|-------------|------------|
| temperature | Number | Current temperature in Celsius | Required; -50 to +60 range; encoded as signed byte (two's complement) |
| conditions | String | Weather condition | Required; enum: [clear, cloudy, overcast, shower, thundershower, thundershowerWithHail, sleet, lightRain, moderateRain, heavyRain, storm, heavyStorm, severeStorm, snowFlurry, lightSnow, moderateSnow, heavySnow, snowstorm, foggy, iceRain, duststorm, lightToModerateRain, moderateToHeavyRain, heavyRainToStorm, stormToHeavyStorm, heavyToSevereStorm, lightToModerateSnow, moderateToHeavySnow, heavySnowToSnowstorm, dust, sand, strongDuststorm, haze, unknown] |
| timestamp | DateTime | When weather data was fetched | Required |
| location | String | City/location name | Required; max 100 chars |
| weather_code | String | Protocol weather code (weather payload bytes 4-5) | Required; 2-byte LE code, maps to condition per the "Weather Code Mapping Table" in contracts/ble-contracts.md |

**Validation Rules**:
- temperature must be within valid range (-50°C to +60°C); encoded as signed byte using two's complement (e.g., `0xFF` = -1°C, `0xFE` = -2°C, `0xCE` = -50°C, `0x00` = 0°C, `0x3C` = 60°C)
- conditions must be from allowed enum values
- weather_code must be a valid 2-byte LE code per the "Weather Code Mapping Table" in contracts/ble-contracts.md

---

### NotificationSummary
*Entity representing a notification forwarded from smartphone to display.*

| Field | Type | Description | Validation |
|-------|------|-------------|------------|
| id | String | Unique notification identifier | Required; UUID format |
| title | String | Notification title | Required; max 50 chars |
| body | String | Notification body/summary | Required; max 200 chars |
| timestamp | DateTime | When notification was sent | Required |
| priority | String | Priority level for display | Enum: [low, medium, high]; default: medium |
| icon | Int? | Send-icon override for the wire's icon byte (FR-010, 002) | Optional; 0 or 2-8 when present (1 = invalid, never sent); `null` = auto-map from source package at encode time (unmapped packages default to 0) |

**Validation Rules**:
- title max 50 characters
- body max 200 characters
- priority must be from allowed enum
- icon, when present, must be a transmissible protocol icon (0 or 2-8; value 1 = invalid is rejected by the display)

## Relationships

```
Smartphone ||--o{ Display        "has one paired display"
Smartphone |o--o{ WeatherData    "fetches weather periodically"
Smartphone |o--o{ NotificationSummary "forwards notifications to display"
```

## State Transitions

### BLE Connection State Machine

```
disconnected --(pair)--> connected
connected --(disconnect/revoke)--> disconnected
connected --(timeout)--> reconnecting
reconnecting --(success)--> connected
reconnecting --(failure)--> disconnected
```

### Weather Update Cycle

```
idle --(interval)--> fetch_weather --(success)--> update_display --(show)--> idle
idle --(interval)--> fetch_weather --(failure)--> show_stale_data --(show)--> idle
```

### Notification Forwarding

```
app_receives_notification --(process)--> create_summary --(BLE_transmit)--> display_shows --(ack)--> app_logs_sent
app_receives_notification --(process)--> create_summary --(BLE_failed)--> retry_queue --(retry)--> display_shows
```

## Validation Rules Summary

- All UUID fields must follow standard UUID format (xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx)
- String length constraints as specified per entity
- Enum values restricted to defined sets
- Numeric ranges validated per field
- Timestamps must be ISO8601 format or Unix epoch milliseconds