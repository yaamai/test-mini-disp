# Feature Specification: ble-display-sync

**Feature Branch**: `001-ble-display-sync`

**Created**: 2026-10-07

**Status**: Implemented - pending hardware validation (T057-T059, T062, T063, T067)

**Input**: User description: "smacloという名前で、Androidスマートフォン上で動作し、BLEを用いて通信するディスプレイに対して、時刻の定期的な補正、通知の転送、天気情報の定期的な送信を行うアプリを開発します。"

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Periodic Time Correction (Priority: P1)

User opens the smaclo app on their Android smartphone and the app automatically corrects the display's clock via BLE communication, ensuring the shown time is accurate without manual input.

**Why this priority**: Time accuracy is fundamental; incorrect time affects all subsequent features (notification timing, weather update scheduling). P1 ensures the core functionality works before adding ancillary features.

**Independent Test**: Can be fully tested by launching the app and verifying the display clock updates to match the smartphone's current time within 10 seconds of app launch (SC-001; stretch target 5 seconds).

**Acceptance Scenarios**:

1. **Given** the smartphone and display are paired via BLE, **When** the user opens the smaclo app, **Then** the display clock is corrected to match the smartphone's current time.

2. **Given** the display clock has drifted, **When** the periodic sync runs in the background, **Then** the display time is corrected within the scheduled interval.

---

### User Story 2 - Notification Transfer (Priority: P2)

When the smartphone receives a notification, the smaclo app forwards relevant notification details to the BLE display, which shows a concise summary to the user.

**Why this priority**: Notification transfer enhances user experience by keeping the display informed of important events. P2 after time correction core functionality is verified.

**Independent Test**: Can be tested by triggering a notification on the smartphone and verifying the display shows the correct notification summary.

**Acceptance Scenarios**:

1. **Given** the smartphone receives a notification, **When** the smaclo app processes it, **Then** the display shows the notification summary via BLE.

2. **Given** multiple notifications arrive, **When** the app processes them sequentially, **Then** each display shows appropriate notification summaries without loss of information.

---

### User Story 3 - Periodic Weather Information (Priority: P3)

The smaclo app periodically fetches current weather conditions and transmits them to the BLE display, showing current conditions.

**Why this priority**: Weather information is a valuable add-on feature but not essential for the core time correction and notification functions. P3 ensures it works after P1 and P2 are verified.

**Independent Test**: Can be tested by checking the display shows current weather after the app has been running for the scheduled weather update interval.

**Acceptance Scenarios**:

1. **Given** the app has been running for the weather update interval, **When** the user checks the display, **Then** current weather information is shown.

2. **Given** location services are enabled, **When** the weather data updates, **Then** the display reflects the updated conditions.

3. **Given** no OpenWeatherMap API key has been configured (build-time placeholder is unset), **When** the user opens the API key dialog from the weather card, enters a key and saves it, **Then** the key is persisted, the weather card status changes to "configured", and the next weather update uses it; **When** the user clears the key, **Then** weather fetches are skipped with a logged error (no crash) and the status returns to "not set".

---

### Edge Cases

- What happens when the BLE connection is lost during time correction? The app should retry the connection and log the event without crashing.
- What happens when the display is powered off during notification transfer? The app queues the notification and sends it when the display reconnects.
- What happens when weather API returns an error? The app shows the last successful weather data with an indicator that it may be stale.
- What happens when no OpenWeatherMap API key is configured (blank or build-time placeholder)? Weather fetch is skipped with a logged error and no crash; the weather card shows "not set" status with an entry to configure the key at runtime (FR-009).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST perform time correction automatically on app launch, on BLE reconnect, and periodically every 10 minutes while connected (default interval, stored in `AppSettings.time_sync_interval_minutes` and overridable there; no settings UI in v1)
- **FR-002**: System MUST transfer notifications from Android smartphone to BLE display *(Amended by 003 FR-015: the live transfer of a captured notification additionally requires at least one SATISFIED rule from 002's rule store - strict mode, zero rules = transfer nothing)*
- **FR-003**: System MUST send periodic weather information to BLE display
- **FR-004**: System MUST maintain BLE connection stability during data transfer (steady-state mechanism; observable outcome defined by SC-004)
- **FR-005**: System MUST handle disconnection and reconnection gracefully (recovery behavior: automatic reconnect with retry/backoff per Edge Cases, no user action required; FR-004 covers steady-state, FR-005 covers recovery) *(Implemented by 008 `connection-recovery`: single owner `ConnectionManager` + battery-bounded `ReconnectPolicy` - unexpected drop -> bounded burst (N attempts, D·2ⁿ, 30 s cap) -> defer -> next time-sync/weather/service/Sync-now trigger; N and D tunable in Settings "Connection recovery" (008 FR-039); manual disconnect still suspends every automatic path (003 FR-011))*
- **FR-006**: System MUST use 6-hour weather update interval as default for periodic weather information transmission
- **FR-007**: System MUST let the user select and pair a BLE display from an in-app device picker that scans with Service UUID filter `BF400001-DFE4-4CE7-AC84-75737BE65351` (with an unfiltered fallback scan for devices that do not broadcast the UUID). "Pair" means storing the selected display's address in app settings and connecting to it; OS-level Bluetooth bonding (`createBond`) is out of scope for v1
- **FR-008**: System MUST provide an in-app diagnostic log view exposing recent BLE scan results, connection state changes, time sync/weather/notification outcomes and transmitted payload hex dumps, to support on-device validation (T057-T059) without requiring adb
- **FR-009**: System MUST let the user configure the OpenWeatherMap API key at runtime from an in-app dialog opened via the weather card (save and clear actions, persisted in `AppSettings.openweathermap_api_key`), MUST show configured/unconfigured status in the weather card, and MUST treat the build-time `strings.xml` placeholder as a fallback default only

### Key Entities *(include if feature involves data)*

- **Smartphone**: Android device running the smaclo app, initiates BLE communication, provides time, notification, and weather data
- **Display**: BLE-enabled device that receives and shows time, notifications, and weather information
- **Weather Service**: External service providing current conditions data (assumed available via internet connection)
- **WeatherData**: Current weather information transmitted to the display - temperature, conditions, weather_code, location, timestamp
- **NotificationSummary**: Notification forwarded from the smartphone to the display - id, title, body, timestamp, priority

### Non-Functional Requirements

- **NFR-001 (Battery)**: Background periodic operations (BLE time sync, weather fetch, scanning) MUST degrade battery by no more than 5% per 24 hours of connected background operation, measured per T062 (`adb shell dumpsys batterystats` before/after)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Users can complete time correction between smartphone and display in under 10 seconds
- **SC-002**: Notifications are transferred from smartphone to display with at least 95% success rate, measured as at least 475 of 500 consecutive notifications delivered to a connected, in-range display being written to the display without retry exhaustion (counted per notification, not per byte)
- **SC-003**: Weather information is shown on the BLE display at least once per scheduled update interval (default 6 hours, configurable per FR-006)
- **SC-004**: BLE connection stability maintains transfer for at least 24 hours continuous operation

## Assumptions

- Android smartphone has active BLE capability and internet connectivity
- BLE display is powered on and within range for communication
- Weather service API is accessible and provides current conditions data
- Weather functionality requires an OpenWeatherMap API key configured at runtime via the in-app dialog (FR-009); the build-time `openweathermap_api_key` in `apps/smaclo/android/app/src/main/res/values/strings.xml` remains a fallback default (placeholder ships per T005). Until a usable key exists, weather sync fails gracefully - logged in the diagnostics log and skipped, no crash
- User has granted necessary permissions (location, notifications, BLE)
- Time zone on smartphone and display are compatible: the time command carries no time zone or offset field, so the app MUST resolve the device's local wall-clock time before encoding (the display assumes one fixed time zone, chosen at setup)
- Default weather update interval is 6 hours when not explicitly specified
- Notification transfer prioritizes urgent/important notifications over routine ones
- App operates in standard time zone environment without special calendar system requirements
- User accepts default BLE connection process without custom configuration needs