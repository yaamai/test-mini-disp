# BLE Data Contracts: ble-display-sync

**Created**: 2026-10-07
**Feature**: ble-display-sync
**Status**: Internal contracts - for feature implementation only

## Overview

This feature communicates with a specific commercial BLE display product. The BLE protocol is **fixed** - reverse-engineered from the device's existing firmware. All payloads must match this exact structure; no arbitrary BLE formats can be used.

**Device Identification**:
- **Service UUID**: `BF400001-DFE4-4CE7-AC84-75737BE65351`
- **Write Characteristic UUID**: `BF400002-DFE4-4CE7-AC84-75737BE65351`

**Source**: Protocol analyzed from display product. See tables below for full command structures.

## Protocol Specification

### Notification Transfer Command Format

| Position | Hex | Decimal | Meaning |
|----------|-----|---------|---------|
| [0] | `0c` | `12` | head = MESSAGE DATA |
| [1] | `00` | `0` | subHead = 0 |
| [2] | `00` | `0` | icon (see table below) |
| [3] | `08` | `8` | message length in bytes (UTF16 byte count = character count × 2) |
| [4-11] | - | - | message in UTF16 big-endian (8 bytes = 4 Unicode characters) |

**Full Example**: `0c 00 00 08 00 41 00 42 00 43 00 44` (icon 0 + "ABCD" in UTF16 BE)

> **Note** (field-corrected 2026-10-17): message characters are transmitted as
> UTF16 code units in **big-endian (high-byte-first)** order - 'A' (U+0041) is
> transmitted as `00 41`. This matches the raw protocol dump
> (`notify-protocol-raw-reference.txt`), which prints `00 41 00 42 ...`.
> An earlier revision of this contract claimed the wire format was
> Little-Endian (`41 00 ...`); the display never rendered those payloads, so
> the BE layout below is authoritative. Example: icon 0 + "Hello"
> -> `0c 00 00 0a 00 48 00 65 00 6c 00 6c 00 6f`.

**Field Breakdown**:
- **Position 0**: `0c` - Fixed head identifier for MESSAGE DATA
- **Position 1**: `00` - Fixed subHead
- **Position 2**: Icon index (see icon table below) - determines display icon shown
- **Position 3**: Message length in bytes (UTF16 byte count, i.e. character count × 2)
- **Positions 4-11**: Message data in UTF16 Big-Endian format

**Example Decoding**:
- Example bytes: `0c 00 00 08 00 41 00 42 00 43 00 44`
- Position 2 icon = `00` = Instagram
- Position 3 length = `08` = 8 bytes = 4 UTF16 characters
- Positions 4-11: `00 41 00 42 00 43 00 44`
- UTF16 BE decoding: `00 41`='A', `00 42`='B', `00 43`='C', `00 44`='D'
- Message = "ABCD" (4 characters)
- Full message: "ABCD" with Instagram icon

**Padding**: Messages shorter than 4 characters are space-padded so the total payload
is always at least 12 bytes (4 header + 8 message). Example: icon 0 + "Hi" ->
`0c 00 00 08 00 48 00 69 00 20 00 20`.

### Icon Mapping Table

| Icon Value | Meaning |
|------------|---------|
| 0 | Instagram (also the default for unmapped sources) |
| 1 | Invalid - rejected by the display, never transmitted (field round 2) |
| 2 | Whatsapp |
| 3 | X (formerly Twitter) |
| 4 | Facebook |
| 5 | Wechat |
| 6 | iMessage |
| 7 | Viber |
| 8 | LINE |

**Constraints** (must match display protocol exactly):
- Position 0 must be `0c`
- Position 1 must be `00`
- Position 2 icon must be a transmissible table value (0 or 2-8): value 1 ("invalid") is rejected by the display and MUST NOT be transmitted; unmapped sources default to 0 (Instagram)
- Position 3 length must match actual message UTF16 byte count (2 bytes per character)
- Positions 4-(3+length) must contain valid UTF16 big-endian message data
- Maximum message length supported by display hardware

**Payload Size**: 4 header bytes + message UTF16 byte count (i.e. `4 + length_byte`). Minimum 12 bytes for a 4-character message (`length_byte` = 8).

### Time Sync Command (for reference)

> **Device-verified layout (2026-10-17 field validation)**: the physical display
> parses fields starting at byte 2 - there is NO state byte before the year.
> An earlier revision of this contract inserted `00` at byte 2 (state), which
> shifted every field: the display showed hour = day, minute = hour, and fell
> back to date 01/01. The layout below is corrected against that observation.

| Position | Hex | Decimal | Meaning |
|----------|-----|---------|---------|
| [0] | `02` | `2` | head = TIME (0x02) |
| [1] | `01` | `1` | subHead |
| [2] | `18` | `24` | year offset (24 = 2024) |
| [3] | `0C` | `12` | month (1-12) |
| [4] | `1F` | `31` | day (1-31) |
| [5] | `17` | `23` | hour (0-23) |
| [6] | `3B` | `59` | minute (0-59) |
| [7] | `3B` | `59` | second (0-59) |
| [8] | `03` | `3` | weekday (Tuesday; 1=Sunday, ..., 7=Saturday) |
| [9] | `00` | `0` | state (0=set, 1=query) |

**Full Example**: `02 01 18 0C 1F 17 3B 3B 03 00` (set time to Dec 31, 2024 23:59:59, Tuesday)

> **Note**: 2024-12-31 was a Tuesday (weekday=3). An earlier revision of this example
> paired the date 2024-12-31 with weekday=01 (Sunday), which was inconsistent.
> Sunday variant: Dec 29, 2024 23:59:59 -> `02 01 18 0C 1D 17 3B 3B 01 00`.

**Constraints**:
- Byte 0 must be `02` for time commands OR `31` for weather commands
- Byte 1: `01` (subHead)
- Byte 2: year - 2000 (0-99)
- Byte 3: month (1-12)
- Byte 4: day (1-31, valid for month)
- Byte 5: hour (0-23, 24-hour format)
- Byte 6: minute (0-59)
- Byte 7: second (0-59)
- Byte 8: weekday (1=Sunday through 7=Saturday)
- Byte 9: state (`00` = set time, `01` = query)

**Payload Size**: Exactly 10 bytes

### Weather Update Command (for reference)

| Position | Hex | Decimal | Meaning |
|----------|-----|---------|---------|
| [0] | `31` | `49` | head = WEATHER (0x31) |
| [1] | `01` | `1` | subHead = 1 |
| [2] | `01` | `1` | fixed prefix byte 1 |
| [3] | `01` | `1` | fixed prefix byte 2 |
| [4] | `00` | `0` | weatherCode high byte (BE short 0) |
| [5] | `00` | `0` | weatherCode low byte |
| [6] | `15` | `21` | current temp = 21°C |

**Full Example**: `31 01 01 01 00 00 15` (7 bytes)

**Constraints**:
- Bytes 0-3 must be `31 01 01 01`
- Bytes 4-5 weatherCode must map to valid condition per table below
- Position 6: temperature (signed byte, two's complement encoding: `0x00`=0°C, `0x15`=21°C, `0xFF`=-1°C, `0xFE`=-2°C, valid range -50°C to +60°C)

**Payload Size**: Exactly 7 bytes

#### Weather Code Mapping Table (2-byte BE)

Maps bytes 4-5 of the Weather Update Command to `WeatherData.conditions` (`data-model.md`).
Protocol weather codes use the Chinese weather code system. Single-byte codes are encoded as 2-byte big-endian (high byte `0x00` first, low byte second). **Amended by 004-round4-field-fixes FR-021**: the code bytes were little-endian in the original capture; field verification shows the display expects big-endian.

| weatherCode (2-byte BE, hex) | Code (dec) | `WeatherData.conditions` | English | 中文 |
|------------------------------|------------|--------------------------|---------|------|
| `0000` | 00 | `clear` | Sunny / Clear | 晴 |
| `0001` | 01 | `cloudy` | Cloudy | 多云 |
| `0002` | 02 | `overcast` | Overcast | 阴 |
| `0003` | 03 | `shower` | Shower | 阵雨 |
| `0004` | 04 | `thundershower` | Thundershower | 雷阵雨 |
| `0005` | 05 | `thundershowerWithHail` | Thundershower with Hail | 雷阵雨伴有冰雹 |
| `0006` | 06 | `sleet` | Sleet | 雨夹雪 |
| `0007` | 07 | `lightRain` | Light Rain | 小雨 |
| `0008` | 08 | `moderateRain` | Moderate Rain | 中雨 |
| `0009` | 09 | `heavyRain` | Heavy Rain | 大雨 |
| `000A` | 10 | `storm` | Storm | 暴雨 |
| `000B` | 11 | `heavyStorm` | Heavy Storm | 大暴雨 |
| `000C` | 12 | `severeStorm` | Severe Storm | 特大暴雨 |
| `000D` | 13 | `snowFlurry` | Snow Flurry | 阵雪 |
| `000E` | 14 | `lightSnow` | Light Snow | 小雪 |
| `000F` | 15 | `moderateSnow` | Moderate Snow | 中雪 |
| `0010` | 16 | `heavySnow` | Heavy Snow | 大雪 |
| `0011` | 17 | `snowstorm` | Snowstorm | 暴雪 |
| `0012` | 18 | `foggy` | Foggy | 雾 |
| `0013` | 19 | `iceRain` | Ice Rain / Freezing Rain | 冻雨 |
| `0014` | 20 | `duststorm` | Duststorm | 沙尘暴 |
| `0015` | 21 | `lightToModerateRain` | Light to Moderate Rain | 小到中雨 |
| `0016` | 22 | `moderateToHeavyRain` | Moderate to Heavy Rain | 中到大雨 |
| `0017` | 23 | `heavyRainToStorm` | Heavy Rain to Storm | 大到暴雨 |
| `0018` | 24 | `stormToHeavyStorm` | Storm to Heavy Storm | 暴雨到大暴雨 |
| `0019` | 25 | `heavyToSevereStorm` | Heavy to Severe Storm | 大暴雨到特大暴雨 |
| `001A` | 26 | `lightToModerateSnow` | Light to Moderate Snow | 小到中雪 |
| `001B` | 27 | `moderateToHeavySnow` | Moderate to Heavy Snow | 中到大雪 |
| `001C` | 28 | `heavySnowToSnowstorm` | Heavy Snow to Snowstorm | 大到暴雪 |
| `001D` | 29 | `dust` | Dust | 浮尘 |
| `001E` | 30 | `sand` | Sand | 扬沙 |
| `001F` | 31 | `strongDuststorm` | Strong Duststorm | 强沙尘暴 |
| `0035` | 53 | `haze` | Haze | 霾 |
| `0063` | 99 | `unknown` | Unknown | 未知 |

> **Note**: All codes are confirmed from device protocol analysis (weather2 reference).
> The single-byte Chinese weather code is placed in the low byte of the 2-byte BE value;
> the high byte is always `0x00` and is transmitted first.
> Example: code 53 (haze) → wire `00 35` → weatherCode `0x0035`; code 1 (cloudy) →
> wire `00 01`, so cloudy 15°C is `31 01 01 01 00 01 0F`.

---

## Protocol Discovery Notes

Since this is a commercial product with fixed BLE implementation:

### Notification Protocol
1. **Do not reverse-engineer beyond documented format** - use only confirmed command structures
2. **Icon mapping** must match exact table values - transmit 0 or 2-8 only (1 = "invalid" is rejected by the display; unmapped sources default to 0)
3. **Message length** byte must accurately reflect UTF16 byte count
4. **Message data** positions 4-(3+length) must contain valid UTF16 big-endian message data
5. **Error handling**: If display returns unexpected format, log and retry with known good commands
6. **Testing**: Use only the confirmed `0c 00 00 08` + message format for notifications

### Time Sync Protocol
1. **Do not reverse-engineer beyond documented format** - use only confirmed command structures
2. **Byte 0** must be `02` for time commands (not `31` which is weather)
3. **All bytes** must match exact protocol structure - fields start at byte 2 (device-verified; no state byte before the year)
4. **Payload size** must be exactly 10 bytes
5. **Firmware updates** may change protocol - document version dependency

### Weather Update Protocol
1. **Do not reverse-engineer beyond documented format** - use only confirmed command structures
2. **Bytes 0-3** must be `31 01 01 01`
3. **weatherCode** (bytes 4-5) must map to valid condition per protocol table
4. **All positions** must match exact structure
5. **Payload size** must be exactly 7 bytes

**Device Discovery and Filtering**:

When scanning for BLE devices, filter results using the Service UUID to identify the correct display:

```
Android BLE Scan Filter Example:
- Service UUID: BF400001-DFE4-4CE7-AC84-75737BE65351
- This filters scan results to only show devices advertising this UUID
- Required device address will then be confirmed from scan results

Write Operations:
- Use Write Characteristic UUID: BF400002-DFE4-4CE7-AC84-75737BE65351
- Notification write: 12 + message bytes payload as specified above
- Time write: 10-byte payload as specified above
- Weather write: 7-byte payload as specified above
- All BLE writes must target this specific characteristic

Platform-Specific Notes:
- Android: Use BluetoothLeScanner with ScanFilter.Builder.addServiceUuid()
- iOS: Use CBCentralManager scanWithServices:options:
- Both platforms should filter by the Service UUID above for reliable device discovery
```

## Contract: Notification Transfer

**Direction**: Smartphone → Display  
**Purpose**: Forward notification summary to display with icon

```json
{
  "type": "notification_transfer",
  "icon": "0",                  // Instagram (from icon table)
  "message": "ABCD",           // UTF16 BE decoded message
  "raw_payload": "0c0000080041004200430044",
  "description": "Notification with Instagram icon, message ABCD"
}
```

**Raw BLE Command** (12 bytes minimum): `0c 00 00 08 00 41 00 42 00 43 00 44`

**Field Descriptions**:
- `type`: Must be "notification_transfer" (identifies payload type)
- `icon`: Icon index from protocol table (0=Instagram, 2=Whatsapp, 4=Facebook, etc.)
- `message`: UTF16 BE decoded message string
- `raw_payload`: Hex string of complete BLE command for debugging/verification
- `description`: Human-readable description of notification

**Example**:
- Input: Instagram icon, message "Hello"
- UTF16 BE: `00 48 00 65 00 6c 00 6c 00 6f` (H-e-l-l-o = 5 chars = 10 bytes)
- Length byte: `0a` (10 hex = 10 bytes, 5 Unicode chars)
- Full command: `0c 00 00 0a 00 48 00 65 00 6c 00 6c 00 6f`
- JSON: `{"type":"notification_transfer","icon":"0","message":"Hello","raw_payload":"0c00000a00480065006c006c006f"}`

**Constraints**:
- Raw payload must start with `0c 00 00`
- Icon value must be a transmissible table value (0 or 2-8; 1 = invalid is rejected)
- Length byte must equal actual UTF16 byte count of message data
- Message data must be valid UTF16 big-endian (2 bytes per character, high byte first)
- Raw payload size = 4 + length byte count

---

## Contract: Time Sync

**Direction**: Smartphone → Display  
**Purpose**: Correct/ synchronize display clock using device's fixed protocol

```json
{
  "type": "set_time",
  "command": "0201180C1F173B3B0300",
  "description": "Set display to Dec 31, 2024 23:59:59, Tuesday"
}
```

**Raw BLE Command**: `02 01 18 0C 1F 17 3B 3B 03 00` (10 bytes)

**Field Descriptions**:
- Byte 0: `02` (head for time commands)
- Byte 1: `01` (subHead)
- Byte 2: year - 2000 (e.g., 24 = 2024)
- Byte 3: month (1-12)
- Byte 4: day (1-31, valid for month)
- Byte 5: hour (0-23, 24-hour format)
- Byte 6: minute (0-59)
- Byte 7: second (0-59)
- Byte 8: weekday (1=Sunday, 2=Monday, ..., 7=Saturday)
- Byte 9: state (set = 0, query = 1)

**Example Commands**:
- Set to Dec 31, 2024 23:59:59, Tuesday: `02 01 18 0C 1F 17 3B 3B 03 00`
- Set to Dec 29, 2024 23:59:59, Sunday: `02 01 18 0C 1D 17 3B 3B 01 00`
- Set to Jan 1, 2025 00:00:00, Wednesday: `02 01 19 01 01 00 00 00 04 00`
- Query current time: `02 01 18 0C 1F 17 3B 3B 03 01` (state at byte 9 = 01)

**Constraints**:
- Byte 0 must be `02` for time commands
- All bytes must match exact protocol structure
- Payload size must be exactly 10 bytes

---

## Contract: Weather Update

**Direction**: Smartphone → Display  
**Purpose**: Transmit current weather conditions to display

```json
{
  "type": "weather_update",
  "weather_code": "0000",         // Clear/Sunny; 2-byte BE, hex-encoded as 4 chars
  "temperature_celsius": 21,     // From position 6
  "raw_payload": "31010101000015",
  "description": "Weather update with clear conditions, 21°C"
}
```

**Raw BLE Command** (7 bytes): `31 01 01 01 00 00 15`

**Field Descriptions**:
- `type`: Must be "weather_update" (identifies payload type)
- `weather_code`: Protocol weather code (2-byte BE, maps to condition per the Weather Code Mapping Table above)
- `temperature_celsius`: Current temperature in Celsius (signed byte, two's complement: `0x15`=21°C, `0xFF`=-1°C, `0xCE`=-50°C)
- `raw_payload`: Hex string of complete 7-byte BLE command for debugging/verification

**Constraints**:
- Raw payload must be exactly 7 bytes
- weather_code must map to valid condition per the Weather Code Mapping Table
- temperature uses two's complement signed byte encoding
- All other constraints as per protocol specification

---

## Validation

All BLE commands must match the exact byte structure above. Any deviation will not be interpreted correctly by the display. Use hex inspection tools to verify transmitted bytes match expected format.

**Example Validation** (for notification transfer):
```
Input: Instagram icon, message "ABCD"
Expected hex: 0c0000080041004200430044
Actual transmitted: must match exactly
Status: PASS only if bytes are identical
```

**Example Validation** (for time set command):
```
Input: Set to Dec 31, 2024 23:59:59, Tuesday
Expected hex: 0201180C1F173B3B0300
Actual transmitted: must match exactly
Status: PASS only if bytes are identical
```

**Example Validation** (for weather update):
```
Input: Clear conditions, 21°C
Expected hex: 31010101000015
Actual transmitted: must match exactly
Status: PASS only if bytes are identical
```

**Example Validation** (for weather update with negative temperature):
```
Input: Foggy, -1°C
Expected hex: 310101010012FF
Actual transmitted: must match exactly
Status: PASS only if bytes are identical
Note: temperature -1°C = 0xFF (two's complement), weatherCode foggy = 0x0012 (code 18), bytes 4-5 big-endian
```