# Implementation Plan: ble-display-sync

**Branch**: `001-ble-display-sync` | **Date**: 2026-10-07 | **Spec**: specs/001-ble-display-sync/spec.md

**Input**: Feature specification from `/specs/001-ble-display-sync/spec.md`

## Summary

The smaclo app is an Android application that operates on smartphones and communicates with a BLE display to provide periodic time correction, notification transfer, and weather information display. The app uses BLE for communication with the display and requires internet connectivity for weather data.

Primary requirement: Enable reliable BLE communication between Android smartphone and display for time synchronization, notification forwarding, and weather updates.

Technical approach: Android BLE APIs with periodic sync intervals, notification stack integration, and weather service API integration.

## Technical Context

**Language/Version**: Kotlin (Android native) - confirmed (research.md #3, #5)

**Primary Dependencies**: 
- Android BLE APIs (BluetoothAdapter, BluetoothLeScanner)
- Retrofit/OkHttp for weather API calls
- Weather service API: OpenWeatherMap - confirmed (research.md #1)
- SharedPreferences for persistent settings - confirmed

**Storage**: 
- SharedPreferences for app settings and pairing state - confirmed
- No database required for v1 - confirmed

**Testing**: 
- Espresso + androidx.test for instrumented UI/integration tests - confirmed
- JUnit4 + MockK for unit and contract tests on BLE logic - confirmed
- Espresso instrumented tests over a connected BLE display (with `FakeBleTransport` fallback) - confirmed

**Target Platform**: Android 8.0 (API 26) and above - confirmed

**Project Type**: mobile-app - confirmed

**Performance Goals**: 
- BLE connection establishment under 5 seconds - confirmed (measured: scan start → services discovered; verified in tasks.md T024)
- Weather update latency under 30 seconds - confirmed (measured: API request start → weather payload written to the display; verified in tasks.md T044)

**Constraints**: 
- BLE range limitation (typically 10-30 meters) - confirmed
- Battery impact must be minimized for periodic operations - confirmed
- Display must be powered on for receiving data - confirmed
- Internet connectivity required for weather updates - confirmed
- BLE device must be identified by Service UUID: BF400001-DFE4-4CE7-AC84-75737BE65351 - confirmed
- BLE write operations must target Write Characteristic UUID: BF400002-DFE4-4CE7-AC84-75737BE65351 - confirmed
- Weather updates use display's fixed 7-byte protocol (not arbitrary BLE) - confirmed
- Notification transfers use display's fixed 12+byte protocol (not arbitrary BLE) - confirmed

**Scale/Scope**: 
- Single display device per smartphone - confirmed
- One user per smartphone installation - confirmed
- No multi-user support for v1 - confirmed

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

### Gates from Constitution:

| Principle | Gate | Status | Justification |
|-----------|------|--------|---------------|
| III. Test-First (NON-NEGOTIABLE) | TDD mandatory: Tests written before implementation | PASS | Team policy; will be enforced in tasks.md |
| IV. Integration Testing | Contract tests for BLE communication changes | PASS | Required for BLE protocol adherence; covered in test plan |
| V. Simplicity | Keep feature self-contained, no unnecessary dependencies | PASS | Feature uses display's fixed protocol; no arbitrary BLE structures |
| **Protocol Fixed** | **BLE commands must use display's fixed protocol (not arbitrary)** | **PASS** | **Commercial product constraint; protocol verified from firmware** |

### Complexity Tracking (if violations exist):

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| [None] | [N/A] | [N/A - all principles pass] |

**Complexity Tracking**: No violations detected - all constitution principles pass without requiring justification.

## Project Structure

### Documentation (this feature)

```
specs/001-ble-display-sync/
├── plan.md              # This file (/speckit.plan command output)
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/           # Phase 1 output
└── tasks.md             # Phase 2 output
```

### Source Code (repository root)

**Structure Decision**: Option 3: Mobile + API (when iOS/Android detected)

Given this is an Android-only feature:
```
apps/smaclo/
├── android/
│   ├── app/
│   │   ├── src/
│   │   │   ├── main/
│   │   │   │   ├──/java/com/example/smaclo/
│   │   │   │   │   ├── MainActivity.kt
│   │   │   │   │   ├── BleManager.kt
│   │   │   │   │   ├── WeatherManager.kt
│   │   │   │   │   └── TimeSyncManager.kt
│   │   │   │   └── AndroidManifest.xml
│   │   │   ├── res/ (Android resources)
│   │   │   ├── test/ (unit tests)
│   │   │   └── androidTest/ (instrumented tests)
│   │   └── build.gradle
└── build.gradle (root)
```

## Phase 0: Outline & Research

### Unknowns from Technical Context:

| Unknown | Research Task |
|-------|-------------|
| Which weather API service to use | Research best weather API for Android mobile apps; compare OpenWeatherMap, WeatherAPI, AccuWeather |
| Optimal BLE update intervals | Research BLE power/performance tradeoffs for periodic time correction and data transfer |
| Recommended Kotlin libraries for BLE | Research Android BLE libraries; compare RxBluetooth, Kotlin Coroutines + standard API |
| Notification transfer approach | Research Android notification listeners and BLE data broadcasting patterns |
| Minimum SDK version requirements | Research Android BLE availability across device versions |
| **BLE device identification** | **Research BLE scanning with Service UUID filter: BF400001-DFE4-4CE7-AC84-75737BE65351** |
| **BLE write characteristic** | **Research Android BLE write targeting Write Characteristic UUID: BF400002-DFE4-4CE7-AC84-75737BE65351** |

### Research Tasks:

For each unknown:
- Task: "Research weather API for Android smaclo app"
- Task: "Research BLE power optimization for periodic operations"
- Task: "Research Kotlin BLE libraries and patterns"
- Task: "Research Android notification-BLE integration patterns"
- Task: "Research Android min SDK for BLE support"

**Output**: research.md with all NEEDS CLARIFICATION resolved

## Phase 1: Design & Contracts

### Phase 0 Output (research.md) - will consolidate findings

### Data Model (data-model.md)

Extract entities from feature spec:

**Entity: Smartphone**
- Fields: id, model, os_version, ble_status, last_sync, permissions (location, bluetooth, notifications)
- Relationships: has_one_active_display

**Entity: Display**
- Fields: id, last_received_time, last_notification, last_weather, connection_status
- Relationships: belongs_to_one_smartphone

**Entity: WeatherData**
- Fields: temperature, conditions, weather_code, timestamp, location
- Relationships: fetched_for_one_smartphone

**Entity: NotificationSummary**
- Fields: id, title, body, timestamp, priority
- Relationships: forwarded_from_one_smartphone

Relationships:
- Smartphone has_one Display (paired via BLE)
- Smartphone fetches WeatherData periodically
- Smartphone forwards Notifications to Display

### Interface Contracts (contracts/)

Since this is a mobile app with BLE display (not a public API), contracts are internal:

**BLE Data Contract (smartphone → display direction)**:
- Time correction: `{time: ISO8601_timestamp, accuracy: boolean}`
- Notification: `{id: string, title: string, body: string, timestamp: integer}`
- Weather: `{temperature: number, conditions: string, weather_code: string, timestamp: integer}`

**JSON Schema for BLE Payloads** (internal documentation):
- Time sync payload format
- Notification transfer format  
- Weather update format

### Quickstart Validation Guide (quickstart.md)

Document runnable validation scenarios:

**Prerequisites**:
- Android smartphone with BLE capability
- BLE display device paired with smartphone
- smaclo app installed (v0.1.0+)
- Internet connectivity for weather API

**Setup Commands**:
1. `adb install android/app/build/outputs/apk/debug/app-debug.apk` - install the debug build (release APK is not produced by this pipeline)
2. Launch the app and pair the display with the in-app BLE device picker (scan filters on Service UUID `BF400001-DFE4-4CE7-AC84-75737BE65351`) - there is no standalone pairing CLI
3. `adb shell am start -a android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS` - grant notification access to smaclo (required by `SmacloNotificationListenerService`; correct action constant)

**Test/Run Commands**:
1. `adb shell am start -n com.example.smaclo/.MainActivity` - launch app
2. Verify display shows correct time within 10 seconds (SC-001; stretch 5 seconds)
3. Trigger test notification; verify display shows summary
4. Wait for weather update interval; verify display shows current weather

**Expected Outcomes**:
- Time correction completes in under 10 seconds (SC-001)
- Notifications transferred with 95%+ success rate (SC-002)
- Weather information displayed at least once per 6-hour interval (SC-003)

**Links**: References to data-model.md for entity definitions, contracts/ for BLE payload formats

## Re-evaluated Constitution Check (Post-Design)

All gates remain satisfied post-design. No new violations introduced.