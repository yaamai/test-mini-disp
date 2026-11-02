# Round 4 Field Fixes — Plan

**Spec**: 004-round4-field-fixes
**Date**: 2026-10-18

## Constitution alignment

- I Observability: GATT close on every path is logged via existing
  AppLogger calls in BleManager.
- II Single-Display: no change to the one-display model.
- III Test-First: weather BE expectations are flipped first (RED), the
  LastSyncTracker is covered by a new unit test; UI/XML fixes are verified
  by the compile/lint gates (no Robolectric in this codebase).
- IV Contract: 001 ble-contracts weather section amended in the same
  changeset as the encoder change; spec/plan/data-model/tasks all carry
  FR-019..FR-025.
- V Simplicity: no new dependencies; LastSyncTracker is a ~20-line
  singleton StateFlow holder.

## Technical approach

| FR | Approach | Key files |
|----|----------|-----------|
| FR-019 | Color state list in `res/color/`, applied via `app:itemTextColor`/`app:itemIconTint` | `res/color/bottom_nav_item_color.xml`, `layout/view_bottom_nav.xml` |
| FR-020 | Extract `navListener` to a field in Workbench/Log; snap selection in `onResume` (same pattern as Main) | `WorkbenchActivity.kt`, `LogActivity.kt` |
| FR-021 | Swap byte order in `WeatherCodeMapper.mapToBytes/mapFromBytes`, decode in `WeatherPayloadFormatter`; `WeatherCondition.toHexCode` returns the code-value hex (`0035` for HAZE, which its KDoc always claimed) | `WeatherCodeMapper.kt`, `WeatherPayloadFormatter.kt`, `WeatherData.kt`, `WeatherCommandEncoder.kt` (docs), contract tests |
| FR-022 | Style swap to `Widget.Material3.Button.TonalButton` | `activity_workbench.xml`, `activity_log.xml` |
| FR-023 | `BleManager.releaseGatt()` used by `disconnect()` and on connect-start / STATE_DISCONNECTED / service-discovery-failure / connect-catch; `SyncAlarmReceiver` moves `bleManager` out of `try` and cleans up in `finally` | `BleManager.kt`, `SyncAlarmReceiver.kt` |
| FR-024 | Wrap the scan coroutine's cleanup in `withContext(NonCancellable + Dispatchers.Main)` | `MainActivity.kt` |
| FR-025 | `LastSyncTracker` (StateFlow of `LastSyncRecord`) recorded from Main's manual sync/weather paths and the alarm receiver's jobs; `tv_last_sync` under the Sync button | `LastSyncTracker.kt`, `MainActivity.kt`, `SyncAlarmReceiver.kt`, `activity_main.xml` |

## GATT lifecycle (FR-023 detail)

Leak paths closed:

1. `connectGatt` overwrote an existing `bluetoothGatt` without closing it
   (double-connect).
2. `STATE_DISCONNECTED` callback never called `close()`.
3. Service-not-found / discovery-failure paths resumed with an exception
   but left the GATT open.
4. `connect()`'s catch block left the GATT open.
5. `SyncAlarmReceiver.handleTimeSync`/`handleWeatherUpdate` only called
   `cleanup()` on the success path.

All now funnel through `releaseGatt(gatt)` (disconnect + close, idempotent,
only nulls the fields when the released gatt is the current one).

## Risks

- Device protocol unknowns: the field report states the display expects
  big-endian codes (current transmission shows the wrong condition on the
  device); the hex examples given by the user carry a 6-byte typo but the
  intent (high-byte-first) is unambiguous.
- `toHexCode` previously returned low-first (`3500` for HAZE) while its
  KDoc and `fromHexCode` both assume value hex (`0035`); aligning to
  `0035` is a latent-bug fix with no known consumer of the old format.
