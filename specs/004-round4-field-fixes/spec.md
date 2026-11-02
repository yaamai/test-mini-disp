# Feature Specification: Round 4 Field Fixes

**Feature ID**: 004-round4-field-fixes
**Date**: 2026-10-18
**Status**: implemented
**Parent**: 001-ble-display-sync / 003-usability-enhancements

Round-4 field feedback on the shipped smaclo Android app: seven defects /
gaps found in real-device use. Pure behavior fixes and one small feature
(last-sync display); no protocol changes beyond the weather-code byte order
amendment (tracked against 001's contract).

## User Problem

Field use revealed:

1. The bottom navigation's selected item is invisible (white text on a
   white surface).
2. Returning to a tab does not restore that tab's own selection in the bar
   (Workbench/Logs); the user has to tap twice.
3. Weather shows CLOUDY as `31 01 01 01 01 00 19` on the card; the code
   bytes must be big-endian (`31 01 01 01 00 01 19`).
4. The top-right text buttons (Rules on Workbench, Clear on Logs) have no
   visible background.
5. Disconnect → Connect: the display does not reappear in the scan list,
   because some Android-side GATT connections are never closed on failure
   paths (alarm-receiver jobs, connect error paths).
6. Disconnect → Connect → tap outside the scan dialog: the Select button
   stays disabled forever (the scan coroutine's cleanup never runs after
   cancellation).
7. Home gives no indication of what the last sync actually did or when.

## Desired Behavior

- FR-019: The bottom navigation renders the selected item with an explicit
  color state list (brand primary) so it is always legible on the bar's
  surface; unselected items use a secondary color.
- FR-020: Each tab screen (Home, Notifications/Workbench, Logs) restores
  its own selection in the bottom bar whenever it is resumed, without
  re-triggering navigation.
- FR-021: The weather code field (payload bytes 4-5) is transmitted
  big-endian (high byte first). CLOUDY therefore transmits as
  `31 01 01 01 00 01 19`. The 001 ble-contracts weather table is amended
  accordingly; encoding, decoding, and the hex-string representation
  (`weatherCode`) all use the code value directly.
- FR-022: The Workbench Rules button and the Logs Clear button use a tonal
  (filled) button style so they are visibly actionable.
- FR-023: Every GATT connection this app opens is closed on every exit
  path (success, remote disconnect, service-discovery failure, connect
  error/timeout, alarm-job failure). A display that was disconnected via
  the Disconnect action always becomes scannable again.
- FR-024: The scan button's enabled state is re-derived from
  `ScanButtonState` even when the scan coroutine is cancelled (dialog
  dismissed by outside tap); Select never remains stuck.
- FR-025: Home shows the most recent sync (time correction or weather
  update) as a one-line summary with a wall-clock time and success/failure
  detail. In-memory only (session-scoped), same persistence policy as the
  003 log.

## Scenarios (traces)

- FR-019/FR-020: Home → tap Notifications → BACK → the bar highlights
  Home's stale selection on the Workbench screen; after the fix the bar
  highlights Notifications as soon as Workbench resumes.
- FR-021: Weather card after a cloudy transmission shows
  payload `31 01 01 01 00 01 19`.
- FR-023: With the display connected, tap Disconnect, then Select: the
  paired device appears in the scan list (previously it stayed hidden
  because an alarm job's GATT was leaked).
- FR-024: Disconnect → open the scan dialog → tap outside: the dialog
  closes and Select is enabled again.
- FR-025: After Sync now succeeds the Home screen shows
  `Last sync · 14:32 · Time sync`; after the following weather update it
  updates to `Last sync · 14:32 · Weather 21°C Clear`.

## Out of Scope

- Persistent (disk-backed) last-sync history.
- Changing which flows record a last-sync entry (notification transfer,
  rules) — only time sync and weather update.
- Rescanning while CONNECTED (Select intentionally stays disabled then;
  003 FR-011 behavior preserved).
