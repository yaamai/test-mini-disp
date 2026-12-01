# Connection Recovery — Plan

**Spec**: 008-connection-recovery
**Date**: 2026-12-01

## Constitution alignment

- I Observability: every policy decision, attempt, defer and trigger logs
  via `AppLogger`; the existing status line + diagnostics log surface the
  shared state (no new screens).
- II Single-Display: one paired address, one connection owner; no protocol
  (`ble/`) changes at all.
- III Test-First: `ReconnectPolicy` is written as pure logic with a RED unit
  test suite (schedule, defer, flap guard, suspension, settings-driven
  delays) before any wiring.
- IV Contract: 003 FR-011 (manual disconnect) and TransferBus C3/C5
  (published while connected) keep their observable behavior; 001 FR-005 is
  *implemented*, not amended. 002 tasks T003 note corrected.
- V Simplicity: policy constants fixed (60 s stable window, 3-flap limit,
  30 s delay cap); only two user-facing timers (FR-039). No nested
  reconnect managers, no new services, no wakelocks.

## Technical approach

| FR | Approach | Key files |
|----|----------|-----------|
| FR-038 | Pure `ReconnectPolicy`: phase machine (DISCONNECTED / BURST / TRIGGER_ATTEMPT / CONNECTED_AWAITING_STABLE / CONNECTED_STABLE / DEFERRED) returning `Next = Schedule(delay) / Defer / Ignore`; live providers for N (attempts) and D (base delay); delay schedule `0, D, 2D, …` capped 30 s | `connection/ReconnectPolicy.kt`, `connection/ReconnectPolicyTest.kt` |
| FR-037 | `ConnectionManager` object: `init(context)` from `SmacloApplication`; owns the single `BleManager`; collects its status → publish/clear `TransferBus`, drain queue on CONNECTED, stable timer (60 s), dispatch `Next`; APIs `requestAutoConnect()` (fire-and-forget), `suspend ensureConnected(timeout)` (alarm jobs), `suspend connectNow()` (Sync now / device select, clears suspension), `manualDisconnect()` (003 FR-011); exposes `bleManager` (scan/adapters) and `transport` | `ConnectionManager.kt`, `SmacloApplication.kt` |
| FR-037 rewire | `MainActivity`: drop its own `BleManager`/transport; UI status, scan, Sync now, device select, Disconnect go through the manager. `SyncForegroundService`: no own GATT; `onStartCommand` → `requestAutoConnect()`; keeps FGS role + `getNotificationTransferService`. `SyncAlarmReceiver`: no own GATT/`cleanup()`; jobs `ensureConnected()` then write on the live link; weather job keeps `ensureForegroundService` | `MainActivity.kt`, `service/SyncForegroundService.kt`, `schedule/SyncAlarmReceiver.kt` |
| FR-039 | `AppSettings.reconnectAttempts` / `reconnectBaseDelayMs` with allowed-set validation; Settings screen section "Connection recovery" with two preset spinners (Off/3/5/10, 1 s/2 s/5 s) following the existing spinner wiring | `data/AppSettings.kt`, `settings/SettingsActivity.kt`, `res/layout/activity_settings.xml`, `values/strings.xml` |
| Docs | `Display.kt` state-machine comment, 001 data-model note, analysis doc §7 status, 002 tasks T003 correction, README architecture/sections | `data/Display.kt`, `specs/001-…`, `specs/002-…/tasks.md`, `README.md` |

## Risks

- **Attempt-failure vs unexpected-drop double signal**: a failed `connect()`
  also flips the status to DISCONNECTED. The policy ignores drops while in
  BURST/TRIGGER_ATTEMPT phases, and the attempt coroutine alone advances the
  schedule — no double counting (unit-tested).
- **Owner teardown**: the service's `onDestroy` must *not* release the
  manager's link (system restarts would kill it); only `manualDisconnect`
  tears down, per 003 FR-011.
- **Cold start ordering**: `ConnectionManager.init` runs in
  `SmacloApplication.onCreate` before any activity/service/receiver touches
  it (same pattern as `NotificationRuleStore.attach`).
- **Doze**: coroutine `delay` timers slip in doze by design (no wakelock);
  recovery then rides the exact-alarm triggers — accepted and spec'd.
- **Battery regression**: guarded by the bounded burst (≤ N attempts, cap
  30 s), the defer state, the flap breaker, and the removal of 144/day
  transient connect cycles; verified via T062 three-scenario measurement.

## Device re-verification checklist (T012)

Record results in `specs/001-ble-display-sync/validation-results.md`
alongside the T062 battery measurement (adb + physical display required):

- [ ] **Blip recovery**: power-cycle the display mid-session → Home shows
      Reconnecting → Connected within ≤2 s (first burst attempt is
      immediate); no manual action.
- [ ] **Display-off outage**: display off ≥8 h → burst exhausts → status
      stays quiet (radio idle, no scan/wakelock in logcat) → display back
      on + next time-sync alarm → recovered within one alarm interval.
- [ ] **Flap guard**: 3 rapid power-cycles (each link dies <60 s) → after
      the 3rd, logcat shows "deferred" and no further attempts until a
      trigger; a trigger (Sync now) fires exactly one attempt.
- [ ] **Manual disconnect unchanged (003 FR-011)**: Disconnect → every
      automatic path logs "manual disconnect in effect" (service start,
      both alarm jobs, burst); Sync now / device select re-enable and
      connect; transport stays unpublished while suspended.
- [ ] **Settings behavior**: retries Off → unexpected drop logs "deferred"
      with zero attempts; interval 5 s → attempt delays 5/10/20/30 s in
      logcat; defaults restored after Off/5 s → 5 attempts from 1 s.
- [ ] **Alarm tick without reconnect cycle**: while connected, one
      time-sync alarm tick writes on the live link (logcat: no
      connectGatt/discoverServices for that tick) and the queue drains on
      reconnect only when something was queued.
- [ ] **UI truth**: Home status, Disconnect button availability and the
      transfer gate all follow the single `ConnectionManager.status` flow
      (rotate/recreate the activity during a drop - no divergence).
- [ ] **Battery (NFR-001/T062)**: `dumpsys batterystats` over 24 h for
      the three scenarios (steady / display-off ≥8 h / flapping) - record
      BLE connect cycles and estimated cost vs the pre-008 baseline
      (144 transient connects/day).
