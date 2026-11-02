# Tasks: smaclo — BLE Display Sync

**Input**: Design documents from `/specs/001-ble-display-sync/`

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/ble-contracts.md, quickstart.md

**Tests**: Test tasks ARE included — the constitution declares **Principle III. Test-First (NON-NEGOTIABLE)** (TDD mandatory, tests written before implementation) and **Principle IV. Integration Testing** (contract tests required for BLE communication changes). All test tasks therefore target RED before implementation.

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

## Path Conventions

- **Mobile app**: `apps/smaclo/android/app/src/main/...` for sources; `apps/smaclo/android/app/src/test/...` for JVM unit + contract tests; `apps/smaclo/android/app/src/androidTest/...` for instrumented/integration tests
- These map to the `app/src/test` and `app/src/androidTest` source sets declared in plan.md Project Structure, placed under the standard Android Gradle Plugin source sets
- Package root: `com.example.smaclo` per plan.md Project Structure

## Fixed Protocol Constraints (apply to every BLE task)

All BLE commands MUST use the display's fixed protocol from `contracts/ble-contracts.md`. No arbitrary BLE structures are permitted.

- **Service UUID (scan filter)**: `BF400001-DFE4-4CE7-AC84-75737BE65351`
- **Write Characteristic UUID**: `BF400002-DFE4-4CE7-AC84-75737BE65351`
- **Time sync payload**: exactly 10 bytes, byte 0 = `02`
- **Notification payload**: 12 bytes minimum (`0c 00 00 <len> <UTF16 BE message>`)
- **Weather payload**: exactly 7 bytes, bytes 0–3 = `31 01 01 01`

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies - can start immediately
- **Foundational (Phase 2)**: Depends on Setup completion - BLOCKS all user stories
- **User Stories (Phase 3+)**: All depend on Foundational phase completion
  - User stories can then proceed in parallel (if staffed)
  - Or sequentially in priority order (P1 → P2 → P3)
- **Polish (Final Phase)**: Depends on all desired user stories being complete
- **Validation Support (Phase 7)**: Depends on Foundational (Phase 2) tooling; BLOCKS hardware validation (T057-T059, T062, T063, T067) — T064/T065/T066 must land before T057+

### User Story Dependencies

- **User Story 1 (P1)**: Can start after Foundational (Phase 2) - No dependencies on other stories
- **User Story 2 (P2)**: Can start after Foundational (Phase 2) - Uses `BleManager`, `AppSettings` and `SyncForegroundService` from Phase 2; no dependency on US1
- **User Story 3 (P3)**: Can start after Foundational (Phase 2) - Uses `BleManager`, `AppSettings` and `SyncForegroundService` from Phase 2; no dependency on US1/US2

### Within Each User Story

- Tests MUST be written and FAIL before implementation (constitution Principle III)
- Encoders/codecs before managers, managers before manifest/service wiring
- Core implementation before integration
- Story complete before moving to next priority

### Critical Path

```
T001 → T002 → T003 → T004 → T008 → T013 → T018 → T022 → T025 → T026 → T027
```

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Project initialization and basic structure

- [x] T001 Create directory skeleton per plan.md Project Structure: `apps/smaclo/android/app/src/main/java/com/example/smaclo/`, `apps/smaclo/android/app/src/main/res/`, `apps/smaclo/android/app/src/test/java/com/example/smaclo/`, `apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/`, plus `apps/smaclo/android/app/src/main/AndroidManifest.xml` placeholder
- [x] T002 [P] Create `apps/smaclo/settings.gradle` and `apps/smaclo/build.gradle` declaring the `com.example.smaclo` module with the Android Gradle Plugin and Kotlin Android plugin
- [x] T003 Create `apps/smaclo/android/app/build.gradle` with `minSdk 26`, `compileSdk 35`/`targetSdk 35`, and dependencies: Kotlin coroutines, Retrofit + OkHttp (plan.md Primary Dependencies), JUnit4 + MockK (unit), Espresso + androidx.test (androidTest)
- [x] T004 [P] Create `apps/smaclo/android/app/src/main/AndroidManifest.xml` declaring `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE` and `<uses-feature android:name="android.hardware.bluetooth_le" android:required="true"/>`
- [x] T005 [P] Create `apps/smaclo/android/app/src/main/res/values/strings.xml` with the `openweathermap_api_key` placeholder string and `apps/smaclo/android/app/src/main/res/values/themes.xml` for the smaclo app theme
- [x] T006 [P] Configure lint, formatting and ktlint: `apps/smaclo/android/app/lint.xml`, `apps/smaclo/config/detekt.yml` and the ktlint Gradle plugin, wired into `apps/smaclo/android/app/build.gradle` (quality gates: `lintDebug`, `detekt`, `ktlintCheck`)
- [x] T007 [P] Add `apps/smaclo/.gitignore` excluding `build/`, `.gradle/`, `.idea/`, `local.properties` and generated APKs

**Checkpoint**: Gradle project configures and assembles a debug APK with no source files yet

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Core infrastructure that MUST be complete before ANY user story can be implemented. Contains the shared BLE transport, protocol constants/validation, domain entities shared across stories, settings store, scheduler and logging.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete

- [x] T008 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/BleConstants.kt` with `SERVICE_UUID = "BF400001-DFE4-4CE7-AC84-75737BE65351"`, `WRITE_CHARACTERISTIC_UUID = "BF400002-DFE4-4CE7-AC84-75737BE65351"`, `TIME_PAYLOAD_SIZE = 10`, `WEATHER_PAYLOAD_SIZE = 7`, `NOTIFICATION_MIN_PAYLOAD_SIZE = 12`
- [x] T009 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/log/AppLogger.kt` structured logging wrapper (tag, level, timestamp, hex payload dump) used by all BLE operations
- [x] T010 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/Smartphone.kt` per data-model.md: `id` Required UUID format, `model` Optional, `os_version` Required format "X.Y.Z", `ble_status` Enum [disconnected, connecting, connected, error], `last_sync` Optional DateTime, `permissions` Required and must include [location, bluetooth, notifications], `ble_service_uuid` Required "BF400001-DFE4-4CE7-AC84-75737BE65351", `ble_write_characteristic_uuid` Required "BF400002-DFE4-4CE7-AC84-75737BE65351"
- [x] T011 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/Display.kt` per data-model.md: `id` Required UUID format, `last_received_time` Optional, `last_notification` Optional, `last_weather` Optional, `connection_status` Enum [disconnected, connected, reconnecting]
- [x] T012 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/AppSettings.kt` SharedPreferences store for paired display address, `time_sync_interval_minutes` (default 10 per research.md decision 2) and `weather_update_interval_hours` (default 6 per FR-006)
- [x] T013 Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/BleManager.kt` using `BluetoothLeScanner` with `ScanFilter.Builder().setServiceUuid(SERVICE_UUID)`, GATT connect, service discovery and writes to `WRITE_CHARACTERISTIC_UUID`; expose connection state implementing the data-model.md state machine disconnected → connected → reconnecting → connected / disconnected
- [x] T014 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/BlePayloadValidator.kt` enforcing contracts/ble-contracts.md: time payload exactly 10 bytes with byte 0 `02`; weather payload exactly 7 bytes with bytes 0–3 `31 01 01 01`; notification payload ≥ 12 bytes starting `0c 00 00` with length byte equal to actual UTF16 LE byte count; throw a typed error on any deviation
- [x] T015 [P] Create `apps/smaclo/android/app/src/main/res/layout/activity_main.xml` with connection status text, paired display address field, and a manual "Sync now" button
- [x] T016 Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/MainActivity.kt` with runtime permission requests for location, bluetooth and notifications (`POST_NOTIFICATIONS` on API 33+) and BLE connection status rendering from `BleManager.kt`
- [x] T017 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SyncForegroundService.kt` foreground service with `foregroundServiceType="connectedDevice"`, a persistent notification channel, and lifecycle hooks that keep the BLE link alive
- [x] T018 Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/schedule/SyncScheduler.kt` and `apps/smaclo/android/app/src/main/java/com/example/smaclo/schedule/SyncAlarmReceiver.kt` using `AlarmManager.setExactAndAllowWhileIdle` to fire named periodic jobs (time correction, weather update) at the intervals held in `AppSettings.kt`
- [x] T019 Register `SyncForegroundService` (with `android:foregroundServiceType="connectedDevice"`) and `SyncAlarmReceiver` in `apps/smaclo/android/app/src/main/AndroidManifest.xml`
- [x] T020 [P] Write contract test `apps/smaclo/android/app/src/test/java/com/example/smaclo/ble/BlePayloadValidatorTest.kt` covering valid 10-byte, 7-byte and 12+byte notification payloads plus rejection of wrong sizes and wrong header bytes
- [x] T021 [P] Create test double `apps/smaclo/android/app/src/test/java/com/example/smaclo/fake/FakeBleTransport.kt` recording written payloads and simulating connect/disconnect so US1–US3 are testable without hardware

**Checkpoint**: Foundation ready - `BleManager`, validator, entities, scheduler and logging exist and their contract tests pass; user story implementation can now begin in parallel

---

## Phase 3: User Story 1 - Periodic Time Correction (Priority: P1) 🎯 MVP

**Goal**: The Android app automatically and periodically corrects the BLE display's clock using the display's fixed 10-byte time protocol, so the shown time is always accurate without manual input.

**Independent Test**: Launch the app with a paired display and verify the display clock is corrected to the smartphone's current time within 10 seconds of app launch (SC-001; stretch target 5 seconds). No notification or weather functionality is required.

### Tests for User Story 1 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [x] T022 [P] [US1] Write contract test `apps/smaclo/android/app/src/test/java/com/example/smaclo/ble/TimeCommandEncoderContractTest.kt` asserting Dec 31 2024 23:59:59 Tuesday encodes to exactly `02 01 18 0C 1F 17 3B 3B 03 00` (10 bytes) and Dec 29 2024 23:59:59 Sunday to `02 01 18 0C 1D 17 3B 3B 01 00` and Jan 1 2025 00:00:00 Wednesday to `02 01 19 01 01 00 00 00 04 00` (fields start at byte 2, state at byte 9 — device-verified layout, 2026-10-17 field validation)
- [x] T023 [P] [US1] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/TimeSyncManagerTest.kt` asserting the 10-minute default reschedule, retry-on-disconnect behaviour, that the encoded payload is written exactly once per tick via `FakeBleTransport.kt`, and **DST boundaries**: the day before and after a spring-forward transition still encode a valid day (1-31) and weekday (1-7), and the skipped hour never produces an out-of-range byte
- [x] T024 [P] [US1] Write instrumented test `apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/TimeCorrectionIntegrationTest.kt` launching `MainActivity.kt` and asserting (a) a 10-byte time payload is written within 5 seconds of launch (5s assertion is a stricter stretch target than SC-001's 10s — retained intentionally) and (b) BLE connection establishment - scan start to services discovered - completes within 5 seconds (plan.md Performance Goal)

### Implementation for User Story 1

- [x] T025 [P] [US1] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/TimeCommandEncoder.kt` encoding a `ZonedDateTime` to exactly 10 bytes: byte 0 = `02` (time head, NOT `31`), byte 1 = `01` (subHead), byte 2 = year - 2000 (0-99), byte 3 = month (1-12), byte 4 = day (1-31, valid for month), byte 5 = hour (0-23, 24-hour), byte 6 = minute (0-59), byte 7 = second (0-59), byte 8 = weekday (1=Sunday, 2=Monday ... 7=Saturday), byte 9 = state (`00` set, `01` query); reject out-of-range values instead of wrapping (layout device-verified 2026-10-17: fields start at byte 2, no state byte before the year). **Time zone**: the payload carries no time zone/offset field, so the encoder MUST first resolve the supplied instant to device-local wall-clock time (`ZonedDateTime.withZoneSameInstant(ZoneId.systemDefault())`) before extracting fields - see spec.md Assumptions
- [x] T026 [US1] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/TimeSyncManager.kt` that encodes the current device time, writes it through `BleManager.kt`, retries with backoff when the connection drops (edge case: connection lost during correction must not crash), and returns a success/failure result
- [x] T027 [US1] Wire the time-correction job into `apps/smaclo/android/app/src/main/java/com/example/smaclo/schedule/SyncScheduler.kt` at the 10-minute default from `AppSettings.kt`, and trigger an immediate correction when `MainActivity.kt` starts
- [x] T028 [US1] Add time-correction logging and error handling to `apps/smaclo/android/app/src/main/java/com/example/smaclo/TimeSyncManager.kt` using `AppLogger.kt`, including a hex dump of the transmitted payload for protocol verification
- [x] T029 [US1] Update `Smartphone.last_sync` and `Smartphone.ble_status` in `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/Smartphone.kt` and `Display.last_received_time` / `Display.connection_status` in `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/Display.kt` after each successful correction

**Checkpoint**: At this point, User Story 1 is fully functional and testable independently - launching the app corrects the display clock via BLE. STOP and validate before proceeding.

---

## Phase 4: User Story 2 - Notification Transfer (Priority: P2)

**Goal**: When the smartphone receives a notification, the app forwards a concise summary with the correct icon to the BLE display using the fixed `0c 00 00 <len> <UTF16 BE message>` protocol, queuing anything that cannot be delivered while the display is off.

**Independent Test**: Trigger a notification on the smartphone and verify the display shows the correct notification summary with the matching icon (SC-002: ≥95% transfer success). No weather or periodic time behaviour is required beyond the shared BLE transport.

### Tests for User Story 2 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [x] T030 [P] [US2] Write contract test `apps/smaclo/android/app/src/test/java/com/example/smaclo/ble/NotificationCommandEncoderContractTest.kt` asserting icon 0 + "ABCD" encodes to exactly `0c 00 00 08 41 00 42 00 43 00 44 00` and icon 0 + "Hello" to `0c 00 00 0a 48 00 65 00 6c 00 6c 00 6f 00`, with payload size = 4 + UTF16 byte count
- [x] T031 [P] [US2] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/NotificationTransferTest.kt` asserting sequential notifications are each transmitted without loss, title truncates at 50 characters, body truncates at 200 characters, high priority is sent before medium/low, and a notification arriving while disconnected is queued and replayed on reconnect
- [x] T032 [P] [US2] Write instrumented test `apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/NotificationTransferIntegrationTest.kt` posting a test notification and asserting a matching `0c 00 00` payload is written to the display

### Implementation for User Story 2

- [x] T033 [P] [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/NotificationSummary.kt` per data-model.md: `id` Required UUID format, `title` Required max 50 chars, `body` Required max 200 chars, `timestamp` Required DateTime, `priority` Enum [low, medium, high] default medium
- [x] T034 [P] [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/Utf16BeCodec.kt` (originally `Utf16LeCodec.kt`, corrected by T073) encoding/decoding notification messages as UTF16 Big-Endian (field-verified wire format; earlier LE reading was wrong) at exactly 2 bytes per character and returning the byte count used for the length byte
- [x] T035 [P] [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/NotificationIconMapper.kt` implementing the exact icon table from contracts/ble-contracts.md: 0=Instagram, 1=Invalid, 2=Whatsapp, 3=X (formerly Twitter), 4=Facebook, 5=Wechat, 6=iMessage, 7=Viber, 8=LINE; unmapped sources MUST map to 1 (invalid) and never emit values outside 0-8
- [x] T036 [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/NotificationCommandEncoder.kt` producing head `0c`, subHead `00`, icon at position 2, UTF16 byte count at position 3 and the message (UTF16 big-endian, T073) at positions 4 onward (depends on T034, T035)
- [x] T037 [US2] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SmacloNotificationListenerService.kt` extending `NotificationListenerService` to convert posted notifications into `NotificationSummary` values, applying title/body truncation and the icon mapping
- [x] T038 [US2] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/NotificationTransferService.kt` writing encoded payloads through `BleManager.kt`, moving failures into a retry queue and draining that queue when the display reconnects (edge case: display powered off)
- [x] T039 [US2] Register `SmacloNotificationListenerService` in `apps/smaclo/android/app/src/main/AndroidManifest.xml` with `android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"` and the `android.service.notification.NotificationListenerService` intent filter
- [x] T040 [US2] Integrate `NotificationTransferService.kt` with the `SyncForegroundService.kt` lifecycle in `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SyncForegroundService.kt` so transfers resume after process restart, ordering high priority before medium and low
- [x] T041 [US2] Add notification transfer logging and error handling to `NotificationTransferService.kt` using `AppLogger.kt`, including transmitted hex payload and queue depth

**Checkpoint**: At this point, User Stories 1 AND 2 both work independently. STOP and validate US2 before proceeding.

---

## Phase 5: User Story 3 - Periodic Weather Information (Priority: P3)

**Goal**: The app periodically fetches current weather from OpenWeatherMap and transmits it to the display using the fixed 7-byte weather protocol, showing the last successful data with a stale indicator when the API fails.

**Independent Test**: Let the app run for the weather update interval (6-hour default) and verify the display shows current conditions (SC-003: displayed at least once per scheduled interval). No notification behaviour is required.

### Tests for User Story 3 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [x] T042 [P] [US3] Write contract test `apps/smaclo/android/app/src/test/java/com/example/smaclo/ble/WeatherCommandEncoderContractTest.kt` asserting clear conditions, 21 °C encode to exactly `31 01 01 01 00 00 15` (7 bytes), and foggy, -1°C encode to `31 01 01 01 12 00 FF` (7 bytes)
- [x] T043 [P] [US3] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/WeatherManagerTest.kt` asserting the 6-hour default interval, that an API error re-sends the last successful payload with a stale flag, and that out-of-range temperature values are rejected before transmission
- [x] T044 [P] [US3] Write instrumented test `apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/WeatherUpdateIntegrationTest.kt` asserting a 7-byte weather payload is written after the configured interval or manual trigger, and that the full fetch-to-write latency is under 30 seconds (plan.md Performance Goal)

### Implementation for User Story 3

- [x] T045 [P] [US3] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/data/WeatherData.kt` per data-model.md: `temperature` Required -50 to +60 °C (encoded as signed byte, two's complement: `0xFF`=-1, `0xFE`=-2, `0xCE`=-50), `conditions` Required enum [clear, cloudy, overcast, shower, thundershower, thundershowerWithHail, sleet, lightRain, moderateRain, heavyRain, storm, heavyStorm, severeStorm, snowFlurry, lightSnow, moderateSnow, heavySnow, snowstorm, foggy, iceRain, duststorm, lightToModerateRain, moderateToHeavyRain, heavyRainToStorm, stormToHeavyStorm, heavyToSevereStorm, lightToModerateSnow, moderateToHeavySnow, heavySnowToSnowstorm, dust, sand, strongDuststorm, haze, unknown], `timestamp` Required DateTime, `location` Required max 100 chars, `weather_code` Required 2-byte LE code per the "Weather Code Mapping Table" in `contracts/ble-contracts.md`
- [x] T046 [P] [US3] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/WeatherCodeMapper.kt` mapping each `WeatherData.conditions` enum value to the display's 2-byte little-endian protocol weatherCode per the "Weather Code Mapping Table" in `specs/001-ble-display-sync/contracts/ble-contracts.md` (34 Chinese weather codes, e.g. clear=0x0000, cloudy=0x0001, foggy=0x0012, haze=0x0035, unknown=0x0063)
- [x] T047 [US3] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/WeatherCommandEncoder.kt` producing exactly 7 bytes: bytes 0–3 fixed `31 01 01 01`, bytes 4–5 weatherCode little-endian, byte 6 temperature (signed byte, two's complement) (depends on T045, T046)
- [x] T048 [P] [US3] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/weather/WeatherApi.kt` Retrofit interface for the OpenWeatherMap current-conditions endpoint (research.md decision 1) with the API key supplied from `AppSettings.kt`
- [x] T049 [US3] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/weather/WeatherRepository.kt` mapping the API response into a validated `WeatherData` instance and caching the last successful payload for stale fallback
- [x] T050 [US3] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/WeatherManager.kt` scheduling updates at the 6-hour default, encoding and writing through `BleManager.kt`, and on API error re-sending the last successful weather payload flagged as stale (spec.md edge case)
- [x] T051 [US3] Wire the weather job into `apps/smaclo/android/app/src/main/java/com/example/smaclo/schedule/SyncScheduler.kt` using `weather_update_interval_hours` from `AppSettings.kt`
- [x] T052 [US3] Add location permission verification to `apps/smaclo/android/app/src/main/java/com/example/smaclo/WeatherManager.kt` for fetching weather data based on current location
- [x] T053 [US3] Add weather update logging and error handling to `WeatherManager.kt` using `AppLogger.kt`, including API errors, stale fallback events and the transmitted hex payload
- [x] T054 [US3] Show weather status and the stale indicator in `apps/smaclo/android/app/src/main/java/com/example/smaclo/MainActivity.kt` and `apps/smaclo/android/app/src/main/res/layout/activity_main.xml`

**Checkpoint**: All user stories are now independently functional

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Improvements that affect multiple user stories

- [x] T055 [P] Document the BLE protocol mapping and app architecture in `apps/smaclo/README.md`, including the two UUIDs and the three payload layouts
- [x] T056 Run all unit and contract tests (`apps/smaclo/android/app/src/test/java/com/example/smaclo/`) via `./gradlew :app:testDebugUnitTest` and resolve failures across US1-US3
- [ ] T057 Run all instrumented tests (`apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/`) via `./gradlew :android:app:connectedDebugAndroidTest` on an API 26+ emulator or device (tests use in-process fake transports — the physical display is NOT required and display-side receipt is not asserted; pair with the visual checks in T058)
- [ ] T058 Execute Test 1 (Time Correction), Test 2 (Notification Transfer) and Test 3 (Weather Information) from `specs/001-ble-display-sync/quickstart.md` — functional pass/fail only (does NOT include the SC-002 statistical gate, measured separately by T067) — and record outcomes in `specs/001-ble-display-sync/validation-results.md`
- [ ] T059 Run the 24-hour continuous BLE stability soak (quickstart.md Test 4, SC-004) and record disconnect/reconnect counts in `specs/001-ble-display-sync/validation-results.md`
- [x] T060 [P] Add unit tests for the validation rules in `apps/smaclo/android/app/src/test/java/com/example/smaclo/data/SmartphoneTest.kt` and `apps/smaclo/android/app/src/test/java/com/example/smaclo/data/DisplayTest.kt`
- [x] T061 Run all constitution quality gates (`lintDebug`, `detekt` via `apps/smaclo/config/detekt.yml`, `ktlintCheck`) and fix all reported issues
- [ ] T062 [P] Verify battery impact of the 10-minute time correction and 6-hour weather intervals meets **NFR-001** (spec.md, ≤5% per 24h) and record `adb shell dumpsys batterystats` measurements in `specs/001-ble-display-sync/validation-results.md`
- [ ] T063 [P] Update `specs/001-ble-display-sync/quickstart.md` with the final app id, launch commands and troubleshooting entries confirmed during validation
- [ ] T067 [SC-002] Separately from T058's functional pass/fail, execute the 500-notification measurement procedure in quickstart.md Test 2 (scripted adb loop + Diagnostics Log tally), verify success count >= 475, and record counts and rate in `specs/001-ble-display-sync/validation-results.md`

---

## Phase 7: Validation Support (FR-007, FR-008)

**Purpose**: On-device tooling required to execute Phase 6 validation (T057-T059) on real hardware

- [x] T064 [FR-007] BLE device picker: scan button + result dialog in `MainActivity.kt` / `activity_main.xml`, persisting the chosen MAC to `AppSettings.pairedDisplayAddress` and connecting immediately; `BleManager.scanForDisplays(serviceFilter: Boolean)` with Service UUID filter plus unfiltered fallback; scan-result logging (name, address, RSSI, advertised UUIDs) (implemented in response to plan.md pairing flow gap)
- [x] T065 [FR-008] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/log/DiagnosticsLogTest.kt` covering append order, capacity cap, clear and revision bump (test-first)
- [x] T066 [FR-008] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/log/DiagnosticsLog.kt` (thread-safe ring buffer + StateFlow revision), hook `AppLogger` levels d/i/w/e to append formatted entries, create `LogActivity.kt` showing the buffer with auto-refresh and clear, register it in `AndroidManifest.xml`, add a "View logs" entry button in `MainActivity.kt`

---

## Phase 8: Weather API Key Configuration (FR-009)

**Purpose**: Runtime configuration of the OpenWeatherMap API key so on-device weather validation (T058 Test 3) can run without rebuilding; unifies key resolution between the foreground weather job and the background alarm job

**Independent Test**: Launch app, open the API key dialog from the weather card, save a key, confirm the status changes to "configured", then clear it and confirm the status returns to "not set" and weather fetch fails gracefully (logged, no crash)

### Tests for FR-009 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [x] T068 [P] [US3] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/weather/WeatherApiKeyTest.kt` asserting: `normalize()` trims surrounding whitespace and rejects blank input and the `YOUR_API_KEY_HERE` placeholder; `resolve()` prefers the runtime-stored key, falls back to the build-time `strings.xml` default, and returns null when both are unusable

### Implementation for FR-009

- [x] T069 [US3] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/weather/WeatherApiKey.kt` as a pure helper (`normalize`/`resolve`) and use it from `MainActivity.resolveWeatherApiKey()` **and** `SyncAlarmReceiver.kt` (fixes the missing build-time fallback / placeholder filter in the background path)
- [x] T070 [US3] Add the FR-009 UI: "API key" button and configured/unconfigured status line in the weather card of `activity_main.xml`, an API key dialog (`dialog_api_key.xml`, password field with visibility toggle, Save/Clear/Cancel) wired in `MainActivity.kt` persisting via `AppSettings.openWeatherMapApiKey`, plus strings in `strings.xml` (dialog + status live in `weather/WeatherApiKeyDialog.kt` to keep MainActivity within detekt's function threshold)
- [x] T071 [P] [US3] Update `specs/001-ble-display-sync/spec.md` (FR-009 + acceptance scenario + assumption - same change as T069/T070), `specs/001-ble-display-sync/quickstart.md` Test 3 (key-entry step) and `apps/smaclo/README.md` (runtime key configuration note)
- [x] T072 Run all quality gates after FR-009 (`testDebugUnitTest`, `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`, `ktlintCheck`, `assembleDebug`) and fix all reported issues

---

## Dependency Graph

### Story Completion Order

```
Phase 1 Setup (T001-T007)
      |
      v
Phase 2 Foundational (T008-T021)   <-- BLOCKS everything below
      |
      +------------------+------------------+
      |                  |                  |
      v                  v                  v
US1 (P1) T022-T029   US2 (P2) T030-T041   US3 (P3) T042-T054
      |                  |                  |
      +------------------+------------------+
      |
      v
Phase 6 Polish (T055-T063)
      |
      v
Phase 7 Validation Support (T064-T066)
      |
      v
Phase 8 Weather API Key (T068-T071)   [T068 test-first; blocks T058 Test 3]
      |
      v
Hardware validation gate: T057, T058, T059, T062, T063, T067
```

### Within-Story Chains

- **US1**: T022/T023/T024 (tests) → T025 → T026 → T027 → T028 → T029
- **US2**: T030/T031/T032 (tests) → T033 + T034 + T035 → T036 → T037 → T038 → T039 → T040 → T041
- **US3**: T042/T043/T044 (tests) → T045 + T046 → T047 → T048 → T049 → T050 → T051 → T052 → T053 → T054; FR-009 extension: T068 (test) → T069 → T070 → T071

### Blocking Task Reference

| Task | Blocks |
|------|--------|
| T013 `BleManager.kt` | T026, T038, T050 (all three stories) |
| T014 `BlePayloadValidator.kt` | T025, T036, T047 |
| T018 `SyncScheduler.kt` | T027, T040, T051 |
| T012 `AppSettings.kt` | T026, T050, T051 |
| T021 `FakeBleTransport.kt` | T023, T031, T043 |

### Parallel Opportunities

- T002, T004, T005, T006, T007 in Phase 1 (different files)
- T008–T012, T014, T015, T017, T020, T021 in Phase 2 (different files)
- T022, T023, T024 in US1; T030, T031, T032 in US2; T042, T043, T044 in US3
- T033, T034, T035 in US2 and T045, T046 in US3 (models before encoders)
- T048 in US3 is independent of all other US3 implementation tasks
- T055, T060, T062, T063 in Phase 6
- T064, T065, T066 in Phase 7 (independent of Phase 6 polish; T065 written before T066 per test-first)
- T068 written before T069/T070 (test-first); T071 doc updates are independent of T069/T070 code edits (different files) but must land in the same change set

---

## Parallel Example: User Story 1

```bash
# Launch all US1 tests together (written first, must FAIL):
Task: "Write contract test apps/smaclo/android/app/src/test/java/com/example/smaclo/ble/TimeCommandEncoderContractTest.kt"
Task: "Write unit test apps/smaclo/android/app/src/test/java/com/example/smaclo/TimeSyncManagerTest.kt"
Task: "Write instrumented test apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/TimeCorrectionIntegrationTest.kt"

# After T008-T012, T014, T015, T017, T021 complete, launch in parallel:
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/TimeCommandEncoder.kt"
Task: "Implement apps/smaclo/android/app/src/main/java/com/example/smaclo/TimeSyncManager.kt (depends on T025)"
```

## Parallel Example: User Story 2

```bash
# Launch all independent US2 models/codecs together:
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/data/NotificationSummary.kt"
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/Utf16LeCodec.kt"
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/NotificationIconMapper.kt"

# Then, in parallel:
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/NotificationCommandEncoder.kt (depends on T034, T035)"
Task: "Implement apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SmacloNotificationListenerService.kt"
```

## Parallel Example: User Story 3

```bash
# Launch all independent US3 pieces together:
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/data/WeatherData.kt"
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/WeatherCodeMapper.kt"
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/weather/WeatherApi.kt"

# Then, in parallel:
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/ble/WeatherCommandEncoder.kt (depends on T045, T046)"
Task: "Implement apps/smaclo/android/app/src/main/java/com/example/smaclo/weather/WeatherRepository.kt"
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1: Setup (T001–T007)
2. Complete Phase 2: Foundational (T008–T021) - CRITICAL - blocks all stories
3. Complete Phase 3: User Story 1 (T022–T029)
4. **STOP and VALIDATE**: launch the app, confirm the display clock matches the smartphone within 10 seconds of launch (SC-001; stretch target 5 seconds)
5. Deploy/demo if ready

### Incremental Delivery

1. Complete Setup + Foundational → Foundation ready
2. Add User Story 1 → Test independently → Deploy/Demo (MVP!)
3. Add User Story 2 → Test independently → Deploy/Demo
4. Add User Story 3 → Test independently → Deploy/Demo
5. Each story adds value without breaking previous stories

### Parallel Team Strategy

With multiple developers:

1. Team completes Setup + Foundational together
2. Once Foundational is done:
   - Developer A: User Story 1 (time correction)
   - Developer B: User Story 2 (notification transfer)
   - Developer C: User Story 3 (weather information)
3. Stories complete and integrate independently

---

## Notes

- [P] tasks = different files, no dependencies
- [Story] label maps task to specific user story for traceability
- Each user story should be independently completable and testable
- Verify tests fail before implementing (constitution Principle III, NON-NEGOTIABLE)
- Commit after each task or logical group
- Stop at any checkpoint to validate story independently
- Avoid: vague tasks, same file conflicts, cross-story dependencies that break independence
- All BLE commands MUST use the display's fixed protocol - no arbitrary BLE structures (commercial product constraint)
- Scan/filter devices by Service UUID `BF400001-DFE4-4CE7-AC84-75737BE65351`
- All BLE writes MUST target Write Characteristic UUID `BF400002-DFE4-4CE7-AC84-75737BE65351`
- Payload sizes are fixed: time = exactly 10 bytes, weather = exactly 7 bytes, notification = 12 bytes minimum plus message bytes
- Notification message data is UTF16 big-endian (field-verified; `00 41` for `A` - T073); the position 3 length byte must equal the actual UTF16 byte count
- Icon values are restricted to 0-8, where 1 = invalid; unmapped notification sources use 1
- Default intervals from research.md: 10-minute time correction, 6-hour weather, event-driven notifications

---

## Post-Validation Field Feedback (device round 2)

- [X] T073 [US2] Correct the notification message encoding from UTF16 **Little-Endian** to UTF16 **Big-Endian** end to end (field report: notifications never rendered on the display; observed wire bytes `... 66 00 ...` for `f`): rename `ble/Utf16LeCodec.kt` -> `ble/Utf16BeCodec.kt` (encode/decode/encodeCodePoint high-byte-first, charset `UTF-16BE`), update `NotificationCommandEncoder` and `BlePayloadValidator`/`BleConstants` docs, update contract test expectations first (RED: 7 failures) then implementation (GREEN), align `NotificationCommandEncoderContractTest` + `BlePayloadValidatorTest` samples, and correct `contracts/ble-contracts.md` (protocol table, examples, Notification Transfer contract; its own Validation example `0c0000080041004200430044` was already BE), `research.md` R4 and the README protocol notes. Weather's 2-byte little-endian code and all single-byte fields are unchanged.
- [X] T074 [US2] Add the optional send-icon override to `data/NotificationSummary.kt` (`icon: Int? = null`, validated 0-8 against the protocol icon table, `create(..., icon)` parameter) and honor it in `NotificationCommandEncoder.encode(summary)` (`summary.icon ?: mapPackageToIcon(...)`); update `data-model.md` (NotificationSummary table + validation). Selection logic lives in 002's `NotificationIconResolver` (FR-010); the wire structure and icon byte position are unchanged.
- [X] T075 [US2] Field feedback round 2: icon 1 ("invalid") is rejected by the display, so make it untransmittable end to end (default for unmapped packages = 0 Instagram): `NotificationIconMapper` gains `ICON_DEFAULT`/`SENDABLE_ICONS` (0, 2-8) + editor helpers (`positionForIcon`/`iconAtPosition`), `mapPackageToIcon` falls back to 0, `isValidIcon` rejects 1 (drives `MatchRule`, `NotificationSummary`, `NotificationCommandEncoder`, and `BlePayloadValidator`), tests first (RED: 6 failures - transfer unknown/null -> 0, encoder/validator/store reject 1), then `contracts/ble-contracts.md` (table, constraints, Discovery notes), `data-model.md`, encoder/validator docs, and README protocol table updated. UI side = 002 T036.