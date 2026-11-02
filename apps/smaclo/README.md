# smaclo — BLE Display Sync Android App

smaclo is an Android application that synchronizes a BLE display with the paired
smartphone. It corrects the display's clock, forwards notifications, and pushes
weather updates over a fixed, vendor-defined BLE GATT protocol.

## Module

```
android/app   ← single Gradle module (application id com.example.smaclo)
```

## BLE Protocol

The display exposes one service and one writable characteristic.

| Item | UUID |
|---|---|
| Service UUID | `BF400001-DFE4-4CE7-AC84-75737BE65351` |
| Write Characteristic UUID | `BF400002-DFE4-4CE7-AC84-75737BE65351` |

Notification message text is UTF-16 **big-endian** (device-verified); the
weather code is a 2-byte **big-endian** short (field-verified, 004 FR-021);
time fields are single bytes.
Three fixed layouts are written to the single write characteristic.

### 1. Time correction — 10 bytes

```
02 01 YY MM DD HH MM SS WD STATE
```

| Byte | Field | Constraint |
|---|---|---|
| 0 | Head | `0x02` |
| 1 | Sub-head | `0x01` |
| 2 | Year offset | `0-99` (year − 2000) |
| 3 | Month | `1-12` |
| 4 | Day | `1-31` (valid for month) |
| 5 | Hour | `0-23` (24-hour) |
| 6 | Minute | `0-59` |
| 7 | Second | `0-59` |
| 8 | Weekday | `1=Sunday … 7=Saturday` |
| 9 | State | `0x00` = set, `0x01` = query |

Layout verified against the physical display during field validation (2026-10):
an earlier spec put the state byte at index 2, which the device interprets as
the year offset and shifted every subsequent field (displayed 17:13 / date 1/1).

The payload carries no time zone. The encoder resolves the supplied instant to
device-local wall-clock time (`ZonedDateTime.withZoneSameInstant(ZoneId.systemDefault())`)
before extracting fields.

### 2. Notification — minimum 12 bytes

```
0c 00 <icon> <len> <UTF16 BE message>
```

| Byte | Field | Constraint |
|---|---|---|
| 0 | Head | `0x0C` |
| 1 | Sub-head | `0x00` |
| 2 | Icon | `0`, `2-8` (1 = invalid: display rejects it, never sent; unmapped sources default to 0) |
| 3 | Length | UTF-16 byte count (even) |
| 4+ | Message | UTF-16 big-endian (high byte first) |

The length byte equals the UTF-16 byte count (2 bytes per BMP character,
4 bytes per surrogate pair). Short messages are space-padded so the total
payload is at least 12 bytes.

Icon mapping (see `contracts/ble-contracts.md`):

| Icon | App |
|---|---|
| 0 | Instagram |
| 1 | Invalid (rejected by the display - never transmitted) |
| 2 | Whatsapp |
| 3 | X (Twitter) |
| 4 | Facebook |
| 5 | Wechat |
| 6 | iMessage |
| 7 | Viber |
| 8 | LINE |

Unmapped sources map to icon 1 (invalid).

### 3. Weather — 7 bytes

```
31 01 01 01 <code BE high> <code BE low> <temp>
```

| Byte | Field | Constraint |
|---|---|---|
| 0-3 | Fixed header | `31 01 01 01` |
| 4-5 | Weather code | 2-byte big-endian (34 Chinese conditions) |
| 6 | Temperature | Signed byte (two's complement), −50…+60 °C |

Examples:

- Clear, 21 °C → `31 01 01 01 00 00 15`
- Foggy, −1 °C → `31 01 01 01 00 12 FF`
- Cloudy, 25 °C → `31 01 01 01 00 01 19`

#### API key configuration (FR-009)

The OpenWeatherMap key is entered at runtime: the Weather card's **API key**
button opens a dialog (password field with visibility toggle) whose Save/Clear
actions persist to `AppSettings.openWeatherMapApiKey`. Resolution order is
`AppSettings` value → `strings.xml` build-time default (`YOUR_API_KEY_HERE`
placeholder counts as unset) → skip fetch with a logged error. The shared rules
live in `weather/WeatherApiKey.kt` and are used by both the foreground weather
job and the background alarm job.

#### Weather card transmission details (003 FR-013/FR-014)

Below the human-readable condition line the weather card shows exactly what left
the phone: a decoded `Sent: 21°C · Clear (code 0x0000)` line, the raw 7-byte
payload as spaced hex in monospace (`Sent: 31 01 01 01 00 00 15`), and
`Sent coordinates: 35.68, 139.69` - or `No coordinates sent (city search)` when
the fetch had no fix. Coordinates are rounded half-up to 2 decimals
(`weather/LocationObfuscator`) *before* the OpenWeatherMap query, so the shown
values are the queried ones; a stale re-send reports its cached payload.

#### Notifications workbench (002; screen title "Notifications", 005 FR-026)

The **Notifications** bottom tab opens `workbench/WorkbenchActivity`:

- **History** — session-scoped list (cap 100, newest first) of the notifications
  captured by the listener, shown with separate title / body / source package /
  capture time lines; capture and evaluation work with no BLE connection
  (contracts C2/C5).
- **Rules** — target × matcher × pattern × expectation, managed via the
  full-screen `workbench/RuleEditActivity` (inline validation incl. invalid-regex
  rejection); every row shows per-rule badges and a `matched` flag derived on
  each change. Each row has an **Add rule** button (long-press works too) with
  the two FR-004 prefill actions (from-content / from-package). Rules may also
  pin a **send icon** (Auto or a transmissible protocol icon, 0 or 2-8, FR-010) and
  an optional **message format** template (003 FR-017: `{title}` `{body}`
  `{package}` `{1}`..`{9}` regex groups, `{{`/`}}` escapes, 120-char render cap).
  For live transfers the first satisfied rule that declares an icon/format wins
  (mirroring order); the format never influences matching.
- **Live transfer gate (003 FR-015)** — a posted notification reaches the display
  (or the queue) only while at least one rule evaluates `SATISFIED`; with zero
  rules nothing is transferred, each skip is logged, and history capture still
  records every non-excluded notification. The manual resend below is exempt.
- **Resend** — matched rows get a manual resend button that transmits through
  `NotificationTransferService.transferNow`, a **no-queue** variant (the live
  path's queue-on-failure behavior is unchanged), reporting success/failure on
  the row and in the diagnostics log; the current rules' icon/format apply, the
  gate does not.
- **Persistence (003 FR-016)** — rules are written as Gson JSON into
  SharedPreferences on every create/update/delete and loaded once in
  `SmacloApplication.onCreate` (`notification/RulePersistence` +
  `NotificationRuleStore.attach`), surviving restarts; corrupt data logs and
  starts with no rules. History itself stays session-scoped (cap 100).

`service/TransferBus.kt` is the process-wide holder of the live BLE transport,
published by `MainActivity` / `SyncForegroundService` after connect. It also owns
the single shared `NotificationTransferService`, which fixes the pre-existing
wiring gap where the listener's transport was never set and its queue was never
drained (`setBleTransport` had no callers - 001 FR-002 live path).

#### Diagnostics log (FR-008, 003 FR-012)

The **Logs** tab opens `LogActivity`: a live-rendered ring buffer of the
in-memory diagnostics log (BLE scan results, GATT events, payload hex dumps,
gate skips), refreshed on every new entry. Tapping a line copies its full text
to the clipboard and shows a confirmation toast.

#### Connection management & bottom navigation (003 FR-011/FR-018)

- While CONNECTED/RECONNECTING the connection card shows a **Disconnect**
  button: it closes both GATT owners (the activity's and the foreground
  service's), stops the service, sets `AppSettings.autoConnectSuspended`, and
  makes every automatic connect path skip with a log line - foreground-service
  start, the 10-minute time-sync job and the 6-hour weather job (each alarm
  still reschedules itself; the service stays down until a reconnect).
  **Sync now** and **Select display** clear the flag, restart the service,
  connect, and drain the notification queue.
- The main screen, workbench and log screen share a bottom navigation bar
  (**Home / Notifications / Logs**); tab switches use
  `FLAG_ACTIVITY_REORDER_TO_FRONT` so screens are never duplicated, and the
  main screen's former "View logs" / "Notification test" buttons are gone.
  Each screen restores its own selection when resumed (004 FR-020), and the
  selected item colors follow theme attributes via
  `res/color/bottom_nav_item_color.xml` (`colorPrimary` selected /
  `colorSecondary` unselected; 004 FR-019, dark-mode fix 005 FR-028).

#### Round-4 field fixes (004)

- **GATT release on every path** (004 FR-023): `BleManager.releaseGatt()`
  closes the client on connect-start (double-connect), remote disconnect,
  service-discovery failure and connect errors; the alarm receiver's
  time-sync/weather jobs clean up in a `finally`. A display disconnected via
  **Disconnect** therefore reappears in the scan list.
- **Scan button never sticks** (004 FR-024): the scan coroutine's cleanup
  runs under `NonCancellable`, so dismissing the device dialog with an
  outside tap re-enables **Select** immediately.
- **Last sync block** (004 FR-025; separate slots since 005 FR-029): below
  **Sync now**, Home shows one line each for the latest time sync and the
  latest weather update - kind, outcome, content and wall-clock time, e.g.
  `14:32 · Time sync · 2026-10-18T05:32:00Z` and
  `13:55 · Weather · 21°C Clear`. Backed by the in-memory `LastSyncTracker`
  (session-scoped, like the log); recorded from manual Sync now, the
  periodic time job and the periodic weather job.
- **Tonal top-right buttons** (004 FR-022): the Workbench **Rules** and
  Logs **Clear** buttons use the Material tonal style so they read as
  actions.

#### Round-5 settings & dark-mode polish (005)

- **Dark-mode legibility** (005 FR-027/FR-028): the theme no longer
  hardcodes Material3 light color tokens (they were identical to the M3
  light defaults anyway). In dark mode tonal buttons now pair the night
  container with the matching night content color (readable text), and the
  bottom nav shows the bright night `colorPrimary` for the selected item.
- **Sync interval settings** (005 FR-030; flexible since 006): Home's
  **Settings** button opens `settings/SettingsActivity` with two spinners.
  Time sync offers 1/2/5/10/15/30/60/120/240/480/1440 minutes and weather
  update offers 1/2/3/4/6/8/12/24/48/72/168 hours, plus a **Custom…**
  entry that accepts any whole number inside the range (1–1440 minutes /
  1–168 hours; invalid input shows an error and cancel reverts the
  spinner). Saved values persist to `AppSettings` (same keys the
  scheduler, `TimeSyncManager` backoff and `WeatherManager` staleness
  check already read) and the matching alarm is rescheduled immediately.
  The long weather presets stay far under the OpenWeatherMap free-tier
  budget (1,000 requests/day).
- **API key homepage link** (005 FR-031): the API-key dialog shows
  `Get an API key: https://openweathermap.org`; the link opens the
  OpenWeatherMap homepage in the browser.

## Architecture

```
SmacloApplication              rule store attach + load on startup (003 FR-016)
MainActivity
├── BleManager                 scan / connect / GATT write (+ Disconnect, 003 FR-011)
├── TimeSyncManager            encode + write time, retry w/ backoff
├── NotificationTransferService encode + queue + drain (+ no-queue transferNow)
├── WeatherManager             fetch (Retrofit) → encode → write, stale fallback
├── WeatherApiKey              resolve runtime key → strings.xml default (FR-009)
├── SyncScheduler              AlarmManager exact alarms (10 min / 6 h defaults; configurable 005 FR-030)
├── SyncIntervalOptions        interval presets, bounds, clamps (005 FR-030, 006)
├── SyncForegroundService      keep BLE link alive (+ publishes TransferBus)
├── LastSyncTracker            per-kind last sync records for the Home block (004 FR-025)
├── SmacloNotificationListenerService  capture → history → rule gate → transfer/queue
├── TransferBus                process-wide live transport + shared queue
├── WorkbenchActivity          Notifications screen (002; title 005 FR-026)
├── RuleEditActivity           rule create/edit screen (002 C4, + format 003 FR-017)
└── SettingsActivity           sync interval settings screen (005 FR-030)
```

Key packages:

- `ble` — protocol encoders, payload validator, icon mapper, UTF-16 big-endian codec, weather payload formatter
- `weather` — Retrofit API, OpenWeatherMap code mapper, repository, location provider, coordinate obfuscator
- `connection` — AutoConnectPolicy (disconnect/suspend decisions, 003 FR-011)
- `data` — Smartphone, Display, NotificationSummary, WeatherData models
- `schedule` — SyncScheduler, SyncAlarmReceiver
- `service` — foreground service, notification listener/transfer, TransferBus
- `notification` — history store, match rules (persisted), pure evaluator, transfer gate, message formatter
- `workbench` — test screen, rule editor, resend actions

## Build & Test

Environment (CI / container):

```bash
export ANDROID_USER_HOME=/tmp/android-user
export ANDROID_SDK_ROOT=/tmp/android-sdk
```

```bash
cd apps/smaclo

# Unit + contract tests
./gradlew :android:app:testDebugUnitTest

# Lint, detekt, ktlint
./gradlew :android:app:lintDebug :android:app:detekt :android:app:ktlintCheck

# Instrumented tests (requires emulator or device)
./gradlew :android:app:connectedDebugAndroidTest

# Debug APK
./gradlew :android:app:assembleDebug
```

## Configuration

- `openweathermap_api_key` — string resource placeholder in `res/values/strings.xml`
  (or set the runtime key from the weather card's API-key dialog, which links to
  https://openweathermap.org). Supply a real key for live weather fetches.
- `AppSettings` (SharedPreferences) holds the paired display address,
  `time_sync_interval_minutes` (default 10), `weather_update_interval_hours`
  (default 6), the runtime OpenWeatherMap key, and the
  `auto_connect_suspended` disconnect flag (003 FR-011). Both intervals are
  editable from the in-app Settings screen (005 FR-030), including custom
  values within 1–1440 minutes / 1–168 hours (006). Match rules live in a
  separate `smaclo_rules` prefs file as Gson JSON (003 FR-016).

## Protocol Notes & Known Gaps

- Notification message characters are transmitted UTF-16 **big-endian**
  (`00 41` for `A`) - field-verified: earlier revisions of the contract claimed
  Little-Endian (`41 00`) and the display never rendered those payloads. The
  weather code follows the same lesson: bytes 4-5 are a 2-byte **big-endian**
  short (004 FR-021 amended the original little-endian capture).
- `last_sync` bookkeeping is in-memory only (`LastSyncTracker`, 004 FR-025;
  no persistent store).
- Exact alarms fall back to inexact alarms when `SCHEDULE_EXACT_ALARM` is revoked (Android 12+).
