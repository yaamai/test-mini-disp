# Tasks — Connection Recovery (single owner + battery-bounded auto-reconnect)

**Status legend**: [ ] not started, [X] done

## Phase 0: RED

- [X] T001 RED `connection/ReconnectPolicyTest`: burst schedule
      (immediate first attempt, D·2ⁿ delays, 30 s cap, attempts exhausted →
      Defer, Off → Defer immediately), stable-window reset, flap guard
      (3 unstable → Defer), trigger semantics (deferred → one attempt,
      burst running → Ignore, cold start → burst), suspension blocks all
      automatic events, manual connect resets deferral, settings-driven D.

## Phase 1: Policy + settings model

- [X] T002 Implement `connection/ReconnectPolicy.kt` (pure; phases, `Next`,
      live providers, constants 60 s / 3 / 30 s) until T001 is green.
- [X] T003 `AppSettings.reconnectAttempts` (`reconnect_attempts`, default
      5, allowed 0/3/5/10) + `reconnectBaseDelayMs`
      (`reconnect_base_delay_ms`, default 1000, allowed 1000/2000/5000) with
      getter fallback.

## Phase 2: ConnectionManager

- [X] T004 `ConnectionManager` (object): `init` from `SmacloApplication`,
      single `BleManager`, status collection → publish/clear `TransferBus` +
      queue drain on CONNECTED + stable timer + policy dispatch;
      `requestAutoConnect()`, `ensureConnected(timeout)`, `connectNow()`,
      `manualDisconnect()`; expose `bleManager` + `transport`.
- [X] T005 Attempt worker: schedule `Next.Schedule` with coroutine delays,
      run `bleManager.connect`, map failure → `onAttemptFailed`; cancel
      jobs on manual disconnect; logs for every decision (FR-I).

## Phase 3: Rewire owners

- [X] T006 `MainActivity`: remove own `BleManager`/`bleTransport`; status
      UI, scan, Sync now (`connectNow`), device select, Disconnect →
      manager; TimeSync/Weather adapters over the manager's `bleManager`.
- [X] T007 `SyncForegroundService`: drop own GATT/transport/`cleanup`;
      `onStartCommand` → `requestAutoConnect()`; `releaseConnection`
      callers adjusted to `ConnectionManager.manualDisconnect()` + stop.
- [X] T008 `SyncAlarmReceiver`: time/weather jobs use
      `ensureConnected()` + write on the live link; remove per-job
      `BleManager`/`cleanup()`; weather keeps `ensureForegroundService`.

## Phase 4: Settings UI

- [X] T009 Settings "Connection recovery" section: retries spinner
      (Off/3/5/10) + interval spinner (1 s/2 s/5 s), strings, persistence
      (FR-039).

## Phase 5: Verify + docs

- [X] T010 Full gate green (`testDebugUnitTest`,
      `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`,
      `ktlintCheck`, `assembleDebug`).
- [X] T011 Docs: `Display.kt` state-machine comment + 001 data-model note,
      analysis `connection-recovery.md` §7 status, 002 tasks T003
      correction, README (architecture + recovery section), spec status →
      implemented.
- [X] T012 Device re-verification checklist recorded (blip recovery ≤2 s,
      display-off outage recovery ≤1 interval, flap → one attempt/trigger,
      manual disconnect unchanged, settings Off/5 s behavior, alarm tick
      writes without reconnect cycle, UI status = single link).
