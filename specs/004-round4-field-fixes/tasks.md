# Tasks — Round 4 Field Fixes

**Status legend**: [ ] not started, [~] in progress, [X] done, [!] blocked

## Phase 0: Contract amendment

- [X] T001 Amend `001-ble-display-sync/contracts/ble-contracts.md` weather
      section: bytes 4-5 big-endian, table/notes/examples updated
      (CLOUDY `31 01 01 01 00 01 19`).

## Phase 1: RED

- [X] T002 Flip `WeatherCommandEncoderContractTest` to BE expectations
      (foggy `… 00 12 FF`, cloudy `… 00 01 0F`, per-byte code assertions).
- [X] T003 Flip `WeatherPayloadFormatterTest` to BE payloads (stored-hex
      example, `code 0x0012` decoding unchanged).
- [X] T004 Add `LastSyncTrackerTest` (initial null, record visible,
      successive records replace, failure flag preserved).

## Phase 2: Weather big-endian (FR-021)

- [X] T005 `WeatherCodeMapper.mapToBytes`/`mapFromBytes` BE + KDoc.
- [X] T006 `WeatherCondition.toHexCode` returns code-value hex; KDocs on
      `WeatherData.weatherCode` and `WeatherCommandEncoder`.
- [X] T007 `WeatherPayloadFormatter` decodes BE.

## Phase 3: GATT lifecycle + scan button (FR-023/FR-024)

- [X] T008 `BleManager.releaseGatt()` on all paths (connect start,
      STATE_DISCONNECTED, discovery failure, connect catch, disconnect).
- [X] T009 `SyncAlarmReceiver` cleans up in `finally`; failure paths
      record a failed `LastSyncRecord`.
- [X] T010 Scan coroutine cleanup wrapped in `NonCancellable`.

## Phase 4: UI (FR-019/FR-020/FR-022/FR-025)

- [X] T011 `bottom_nav_item_color.xml` + applied to the bar (text+icon).
- [X] T012 Workbench/Logs: `navListener` field + `onResume` snap-back.
- [X] T013 Rules/Clear buttons → `TonalButton`.
- [X] T014 `LastSyncTracker` + `tv_last_sync` + recording from
      MainActivity (manual sync/weather) and SyncAlarmReceiver jobs.

## Phase 5: Verify

- [X] T015 Full gate green (`testDebugUnitTest`,
      `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`,
      `ktlintCheck`, `assembleDebug`); README + this spec updated; temp
      logs deleted.
- [X] T016 Device re-verification checklist recorded in the round report
      (nav colors, nav snap-back, cloudy payload hex, Rules/Clear
      backgrounds, disconnect→rescan, dialog outside-tap, last-sync line).
