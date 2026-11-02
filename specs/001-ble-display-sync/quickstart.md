# Quickstart: ble-display-sync

**Created**: 2026-10-07
**Feature**: ble-display-sync
**Purpose**: Validate feature works end-to-end

## Prerequisites

- Android smartphone with BLE capability (Android 8.0+/API 26+)
- BLE display device compatible with smaclo app
- smaclo app installed (version 0.1.0 or later)
- Internet connectivity for weather API access
- OpenWeatherMap API key (if using custom configuration)

## Installation

```bash
# Build the debug APK from source
export ANDROID_USER_HOME=/tmp/android-user
export ANDROID_SDK_ROOT=/tmp/android-sdk
cd apps/smaclo && ./gradlew :android:app:assembleDebug

# Install via ADB
adb install android/app/build/outputs/apk/debug/app-debug.apk
```

## Pairing BLE Display

```bash
# Enable BLE on smartphone
adb shell settings put bluetooth_enabled 1

# Put display in pairing mode (refer to display manual)
# Then scan for devices with the in-app BLE device picker:
# 1. Launch smaclo (adb shell am start -n com.example.smaclo/.MainActivity)
# 2. Grant location + bluetooth + notification permissions when prompted
# 3. The app scans with a Service UUID filter
#    (BF400001-DFE4-4CE7-AC84-75737BE65351) and lists the display
# 4. Tap the display entry to pair; the MAC address is stored in AppSettings
#
# NOTE: there is no standalone pairing CLI - `smaclo-tools` does not exist.
```

## Running the App

```bash
# Launch the smaclo main activity
adb shell am start -n com.example.smaclo/.MainActivity

# Or tap the smaclo icon in the app drawer
```

## Validation Tests

### Test 1: Time Correction

```bash
# After app launch, send BLE time correction command to display
# Using the display's fixed protocol: 02 01 18 0C 1F 17 3B 3B 03 00
# Sets display to Dec 31, 2024 23:59:59, Tuesday (weekday byte = 03)
#
# Sunday example (weekday byte = 01): Dec 29, 2024 23:59:59
#   02 01 18 0C 1D 17 3B 3B 01 00

# Manual verification:
# 1. Launch smaclo app
# 2. Send BLE command via the in-app "Sync now" button
# 3. Check display shows correct time

# Automated verification (see TimeCorrectionIntegrationTest.kt):
# - Use the Android BLE API to write the time payload to Write Characteristic
#   BF400002-DFE4-4CE7-AC84-75737BE65351 as: 02 01 18 0C 1F 17 3B 3B 03 00
# - Verify display time matches smartphone time
#
# NOTE: `hcitool` is a Linux host utility and is NOT available on Android.
# There is no equivalent adb BLE-write command; verify via the instrumented
# test or the in-app "Sync now" button.
```

**Expected Outcome** (Success Criteria SC-001):
- Time correction uses display's fixed BLE protocol: `02 01 18 0C 1F 17 3B 3B 03 00`
- Display shows Dec 31, 2024 23:59:59, Tuesday after command
- Time correction completes using device-specific 10-byte command

---

### Test 2: Notification Transfer

```bash
# Trigger a test notification on smartphone
# Methods:
# - Send a regular app notification, or use adb:
#   adb shell cmd notification post -S bigtext -t "Test Notification" smaclo "This is a test notification"
#   (requires notification access granted to smaclo, see Installation below)

# Then check display
# Expected: display shows notification summary

# Verification steps:
# 1. Trigger notification on smartphone
# 2. Wait a few seconds for BLE transmission
# 3. Check display shows notification

# Test payload format:
# {
#   "type": "notification_transfer",
#   "id": "test-uuid-123",
#   "title": "Test Notification",
#   "body": "This is a test notification",
#   "priority": "medium"
# }

# SC-002 measurement procedure (95% gate):
# 1. Pair display, open Diagnostics Log (View Logs)
# 2. Post 500 notifications with fixed spacing, e.g. 1s apart:
#    for i in $(seq 1 500); do
#      adb shell cmd notification post -S bigtext -t "N$i" smaclo "Body $i"
#      sleep 1
#    done
# 3. Count "BLE NOTIFICATION [SUCCESS]" entries in Diagnostics Log
#    (or: adb logcat | grep -c "NOTIFICATION.*SUCCESS")
# 4. success_rate = success_count / 500
# PASS if success_count >= 475 (>= 95%, per SC-002)
# 5. Record the two counts and rate in validation-results.md
```

**Expected Outcome** (Success Criteria SC-002):
- Notifications transferred with at least 95% success rate (measured per the SC-002 definition: ≥475 of 500 consecutive notifications to a connected, in-range display)
- Display shows correct notification summary

---

### Test 3: Weather Information

```bash
# After app has been running for at least 6 hours (default interval),
# or trigger immediate update if configured

# Check display for weather information
# Expected: display shows current weather conditions

# Verification steps:
# 0. Configure the OpenWeatherMap API key (FR-009): in the Weather card tap
#    "API key", paste the key (visibility toggle available), tap Save.
#    The status line must change to "API key: configured"; the build-time
#    strings.xml value is only a fallback default.
# 1. Launch app and ensure location permissions granted
# 2. Wait for weather update interval (or configure for testing)
# 3. Check display shows: temperature, conditions
# 4. Optional: clear the key via the dialog's Clear button and verify the
#    status returns to "not set" and the next fetch fails gracefully
#    (logged in Diagnostics Log, no crash)

# Test payload format (immediate update for validation):
# {
#   "type": "weather_update",
#   "temperature": 22,
#   "conditions": "clear",
#   "location": "Test City",
#   "timestamp": "2026-01-15T10:30:00Z"
# }
```

**Expected Outcome** (Success Criteria SC-003):
- Weather information displayed at least once per scheduled update interval
- Display shows current temperature and weather conditions

---

### Test 4: BLE Connection Stability

```bash
# Run continuous operation for 24 hours
# Expected: BLE connection stable, no data loss

# Monitoring:
# - Log BLE connection events
# - Track any disconnections or reconnections
# - Verify no data corruption

# Success Criteria SC-004:
# - BLE connection stability maintains transfer for at least 24 hours continuous operation
```

**Expected Outcome** (Success Criteria SC-004):
- 24-hour continuous operation without critical failures
- Any disconnections handled gracefully with retry

## Troubleshooting

| Issue | Likely Cause | Resolution |
|-------|-------------|------------|
| Display time not correcting | BLE not connected; permissions denied | Enable BLE; grant location/bluetooth permissions |
| No notifications on display | Foreground service not running; priority too low; notification access not granted | Check app settings; grant notification access in system settings; ensure priority is medium or high |
| Weather not updating | No internet; API key invalid; interval not reached | Verify internet; set `openweathermap_api_key` in `res/values/strings.xml`; wait for interval |
| Display shows stale weather | Weather API returning old data; interval too long | Check API response; consider shorter interval (if battery allows) |
| BLE disconnects frequently | Out of range; interference; display powered off | Stay within BLE range; ensure display powered on; reduce interference |
| Weather fetch fails with 401 | OpenWeatherMap API key missing or invalid | Supply a valid API key via `openweathermap_api_key` string resource |
| Time sync stops after Android 12 | Exact alarm permission revoked by user | Re-grant "Alarms & reminders" permission in system settings; app falls back to inexact alarms |
| Build fails with SDK path error | `ANDROID_SDK_ROOT` / `local.properties` not set | Export `ANDROID_USER_HOME` and `ANDROID_SDK_ROOT`; ensure `sdk.dir` in `local.properties` |

## Build & Verification Commands

```bash
export ANDROID_USER_HOME=/tmp/android-user
export ANDROID_SDK_ROOT=/tmp/android-sdk
cd apps/smaclo

# Unit + contract tests
./gradlew :android:app:testDebugUnitTest

# Static analysis
./gradlew :android:app:lintDebug :android:app:detekt :android:app:ktlintCheck

# Debug APK
./gradlew :android:app:assembleDebug

# Instrumented tests (requires emulator or device)
./gradlew :android:app:connectedDebugAndroidTest
```

## Links

- **Data Model**: data-model.md for entity definitions
- **Contracts**: contracts/ble-contracts.md for payload formats
- **Research**: research.md for design decisions
- **Plan**: plan.md for overall implementation plan