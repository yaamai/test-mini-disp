# Quickstart Validation: Notification Test Workbench

**Feature**: [spec.md](../spec.md) | **Contracts**: [contracts/workbench-contracts.md](./contracts/workbench-contracts.md) | **Date**: 2026-10-17

Run guide for field validation of 002. Automated gates (unit/instrumented/lint) are run by the
tasks phase - this guide covers the end-to-end on-device scenarios.

## Prerequisites

- Android device/emulator, API 26+, with the app installed:
  ```bash
  cd apps/smaclo && ./gradlew :android:app:installDebug
  ```
- App id: `com.example.smaclo` (launcher activity `MainActivity`)
- **Notification access granted** for smaclo (Settings -> Special app access ->
  Notification access), same prerequisite as live notification transfer (001 FR-002)
- **Paired display + BLE connection** required only for Test 3 (resend); Tests 1, 2, 4 work
  offline (contract C5)
- Open the workbench from the main screen via the **"Notification test"** button

---

## Test 1: History Capture & Display (spec US1, SC-001)

```
Steps:
1. Open the workbench with notification access granted (empty state message expected
   on a fresh session).
2. Trigger at least 10 notifications from different apps (e.g. Messaging, Gmail,
   calendar reminders). Do NOT trigger only the app's own notifications.
3. Return to the workbench (it observes the session store; reopen if already open).

Expected:
- Exactly the captured entries appear, newest first
- Each row shows: content (title + body as transferred), source package, capture time
- Ongoing/media and smaclo-own notifications are ABSENT (contract C2)
- Opening with >= 10 entries takes <= 2 s (SC-001)

Negative checks:
- History is empty after an app restart (session scope, contract C2)
- With notification access revoked, the workbench shows the guidance state and opens
  the system notification-access settings (FR-009, contract C5)
```

## Test 2: Rules & Match Status (spec US2, SC-002)

```
Steps:
1. In the workbench, create a rule:
   target=CONTENT, matcher=SUBSTRING, pattern=SMACLO, expectation=MUST_MATCH.
2. Trigger one notification whose text contains SMACLO and one that does not.
3. On a captured row use the two prefill actions of FR-004: "from content" and
   "from package". Confirm the editor opens with target/matcher/pattern prefilled
   accordingly (CONTENT/substring with the entry's content; SOURCE_PACKAGE/substring
   with the entry's package), expectation = MUST_MATCH, nothing saved until confirmed.
4. Edit the rule's expectation to MUST_NOT_MATCH.

Expected:
- The SMACLO row shows rule SATISFIED and is marked matched; the other row shows
  NOT_SATISFIED (truth table C1)
- After step 4 the statuses flip on ALL visible rows within 1 s, no manual refresh
  (SC-002)
- Entries with no rules defined yet show no match status (zero-rule rule, C1)

Negative checks:
- REGEX rule with invalid pattern (e.g. "[") is rejected at save with an inline error
  (C4); app never crashes (FR-007)
- Empty pattern save is rejected (C4)
- Deleting a rule removes its badges from every row immediately (C4)
```

## Test 3: Resend Matched Notification (spec US3, SC-003)

```
Steps:
1. Pair and connect the display (main screen "Select Display").
2. Ensure a row is matched (Test 2 rule) -> resend button visible on that row.
3. Tap resend.
4. Repeat with the display disconnected (turn it off or move out of range first),
   then with Bluetooth off.

Expected:
- Connected: the display shows the notification again within 10 s (SC-003) and the
  row reports success; the attempt (with payload hex) appears in the diagnostics log
- Disconnected / no transport: immediate visible failure "display not connected",
  nothing is queued, app does not crash (contract C3)
- After a failure the resend button works again (row state machine, data-model)
- Unmatched rows have NO resend button (US3)

Verification aid: the diagnostics log (main screen "View Logs") shows each resend
attempt via AppLogger (constitution I).
```

## Test 4: Stress Interaction - 500 Notifications (spec SC-004)

```
Steps:
1. Run the 500-notification measurement procedure of
   specs/001-ble-display-sync/quickstart.md Test 2 (same run supports T067).
2. Open the workbench during and after the run.

Expected:
- App and workbench remain crash-free (SC-004)
- History shows exactly the 100 most recent entries (cap, contract C2); older ones
  dropped without error
- Opening the workbench and applying rule changes continue to meet the SC-001 (2 s)
  and SC-002 (1 s) timings during and after the run; list scrolling shows no ANR
- Resend still works on any matched row afterwards (C3)
```

---

## Recording Results

Record pass/fail for Tests 1-4 (and the observed resend latency) in
`specs/001-ble-display-sync/validation-results.md` alongside the 001 validation, noting
which test/step each observation came from. Photo evidence for display-side outcomes
(displayed time/weather/notification) should be attached the same way as for 001.
