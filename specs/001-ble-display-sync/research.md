# Research: ble-display-sync

**Created**: 2026-10-07
**Feature**: ble-display-sync
**Status**: Complete - all NEEDS CLARIFICATION resolved

## Research Findings

### 1. Weather API Service
- **Decision**: OpenWeatherMap API
- **Rationale**: Free tier sufficient for current needs; widespread adoption; good documentation; supports current conditions and forecast; REST API format matches project requirements (technology-agnostic spec)
- **Alternatives Considered**:
  - WeatherAPI.com: Similar features; slightly different pricing structure; chose OpenWeatherMap for better free tier limits
  - AccuWeather: More precise location data; requires paid plan for full access; complexity not justified for v1

### 2. BLE Update Intervals
- **Decision**: 10-minute intervals for time correction; 6-hour intervals for weather; event-driven for notifications
- **Rationale**: 10-minute intervals balance accuracy and battery life; 6-hour weather aligns with industry standard for mobile weather apps; event-driven notifications minimize unnecessary BLE wakeups
- **Alternatives Considered**:
  - 1-hour intervals: More frequent updates; higher battery drain; not necessary for time correction
  - 30-minute intervals: Better accuracy than 1-hour; still reasonable battery impact; chosen over for simplicity
  - 12-hour intervals: Minimal battery impact; weather too stale; rejected for user experience

### 3. Kotlin BLE Libraries
- **Decision**: Standard Android Bluetooth APIs + Kotlin Coroutines
- **Rationale**: No external library dependency; built-in Android support; coroutines provide clean async patterns; avoids adding runtime dependencies
- **Alternatives Considered**:
  - RxBluetooth: Reactive extensions; learning curve; unnecessary abstraction for simple BLE operations
  - Kotlin Bleak: Wrapper library; good but adds dependency; standard API sufficient for v1 needs

**CRITICAL**: BLE payload format is FIXED - must use display's exact protocol:
- Weather update: 7-byte payload with specific field positions (see ble-contracts.md)
- Time sync: 10-byte payload with specific field positions
- All other BLE commands must conform to this device's protocol
- No arbitrary BLE structures can be used - this is a commercial product with fixed implementation
- Protocol discovered from device firmware analysis (see ble-contracts.md for exact format)

Position breakdown for weather update:
- Positions 0-3: Fixed header `31 01 01 01` (WEATHER command)
- Positions 4-5: weatherCode - 2-byte LE code mapping to Chinese weather codes (see ble-contracts.md Weather Code Mapping Table)
- Position 6: Current temperature in Celsius (signed byte, two's complement: `0xFF`=-1, `0xFE`=-2, etc.)

**Payload size**: Exactly 7 bytes

### 4. Notification Transfer Approach
- **Decision**: Foreground service with BLE broadcast; notification priority mapping
- **Rationale**: Foreground service required by Android for long-running operations; BLE broadcast efficient for small data; priority mapping ensures important notifications get transmitted first
- **Alternatives Considered**:
  - Background service (removed Android 11+): Too restrictive; killed by OS frequently
  - Push notifications to display: Requires internet on display; not all BLE displays support; rejected
  - Direct app-to-display foreground: Blocking UI; poor UX; rejected

**Notification Protocol Details**:
- Fixed 12+byte BLE payload format (not arbitrary structure)
- Position 2 icon must match exact values (0=Instagram, 2=Whatsapp, 4=Facebook, 8=LINE, etc.)
- Position 3 message length byte must accurately reflect UTF16 byte count
- Positions 4-(3+length) contain message in UTF16 big-endian format (field-verified; T073 corrected an earlier LE reading)
- Example: `0c 00 00 08 00 41 00 42 00 43 00 44` = Instagram icon + "ABCD"
- Icon table: 0=Instagram, 1=invalid, 2=Whatsapp, 3=X, 4=Facebook, 5=Wechat, 6=iMessage, 7=Viber, 8=LINE
- All notification payloads must conform to this device's fixed protocol (no arbitrary BLE structures)

- **Rationale**: Foreground service required by Android for long-running operations; BLE broadcast efficient for small data; icon mapping provides visual identification of notification source; UTF16 allows multilingual message support

### 5. Minimum SDK Version
- **Decision**: Android 8.0 (API 26)
- **Rationale**: BLE APIs stable since API 26; covers ~90% of active Android devices; modern enough for current best practices
- **Alternatives Considered**:
  - API 21 (Android 5.0): Wider device coverage; but BLE APIs were unstable/immature; rejected for reliability
  - API 33 (Android 13): Latest features; too restrictive device coverage for v1; rejected for broader compatibility

## Summary

All NEEDS CLARIFICATION items resolved:

| Original Question | Resolution | Impact on Spec |
|------------------|------------|----------------|
| Weather API service | OpenWeatherMap | Defines external dependency |
| BLE update intervals | 10-min / 6-hour / event-driven | Defines timing behavior |
| Kotlin BLE libraries | Standard APIs + Coroutines | Implementation approach |
| Notification approach | Foreground service + broadcast | Architecture decision |
| Min SDK version | API 26 | Target platform constraint |
| **Fixed BLE protocol** | **Device-specific 10-byte command format; UUIDs for device filtering** | **Critical: must use exact protocol and UUIDs** |
| **BLE Service UUID** | **BF400001-DFE4-4CE7-AC84-75737BE65351** | **Used for device scanning/filtering** |
| **Write Characteristic UUID** | **BF400002-DFE4-4CE7-AC84-75737BE65351** | **Used for BLE write operations** |

**Output**: All research complete; ready for Phase 1 design artifacts