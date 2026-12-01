# Connection loss & recovery — as-is analysis (001 FR-005 gap)

**Date**: 2026-12-01
**Status**: analysis only — no code changes in this document
**Trigger**: field observation — after the display↔phone link drops, the app does
not reconnect (UI stays Disconnected, notifications stay queued until the user
acts).

Sources: `BleManager.kt`, `MainActivity.kt`, `service/SyncForegroundService.kt`,
`schedule/SyncAlarmReceiver.kt`, `connection/AutoConnectPolicy.kt`,
`service/TransferBus.kt`, `service/NotificationTransferService.kt`,
`data/Display.kt`, specs `001` / `002` / `003`.

## 1. Connection owners (as-is)

There is **no single connection owner**. Three independent `BleManager`
instances exist, each with its **own GATT client and its own
`connectionStatus` StateFlow**:

| Owner | Created | Connects when | Status visible in UI? |
|---|---|---|---|
| `MainActivity` | `MainActivity.kt:104` (onCreate) | device select (`:345`), Sync now / startup `performSync` (`:621`) | **yes — the Home status line shows only this instance** (`:364-370`) |
| `SyncForegroundService` | `SyncForegroundService.kt:63` (onCreate) | `onStartCommand` → `connectToDisplay()` (`:81`, `:118`) | no |
| `SyncAlarmReceiver` (one-shot) | per alarm job (`SyncAlarmReceiver.kt:65`, `:136`) | time-sync job (`:86`), weather job (`:184`); `cleanup()` disconnects in `finally` (`:127`, `:233`) | no |

At app start **two** GATT connections are opened (activity + service); the
10-minute time-sync alarm may add a **third transient one** every tick
(connect → sync → disconnect).

## 2. What happens on a mid-session drop

`BleManager`'s callback (`BleManager.kt:224-236`) on `STATE_DISCONNECTED`:

1. logs `Disconnected from <addr>`, `releaseGatt()` (disconnect+close),
2. sets its own status to `DISCONNECTED`, clears `connectedDeviceAddress`,
3. posts `onDisconnected?.invoke()` on the main thread (`:229`),
4. resumes a still-pending `connect()` continuation with an exception.

Then **nothing else happens**:

- **No reconnect attempt, no retry loop, no backoff anywhere at the connection
  level.** `connect(address)` (`:187`) is one-shot with a 10 s timeout
  (`:314-322`).
- **`onDisconnected` / `onReconnected` are dead API**: declared
  (`BleManager.kt:62-66`), `onDisconnected` invoked but **never assigned**,
  `onReconnected` **never assigned and never invoked** (repo-wide grep).
- `SyncForegroundService` never observes its `bleManager.connectionStatus`
  (no collector in the file), so the service does not notice a drop at all;
  its `onStartCommand` is the only thing that ever calls `connectToDisplay()`.
- `MainActivity.observeConnectionStatus()` only renders the activity's own
  instance into the status line / Disconnect button / scan button
  (`:507-535`); it takes no recovery action.

## 3. Existing recovery paths (what *does* reconnect today)

| Trigger | Effect | Visible as "reconnected"? |
|---|---|---|
| **Sync now** (or startup `performSync`) | lifts `autoConnectSuspended`, `startForegroundService()` → service `connectToDisplay()` (publishes transport + `drainQueue`, `SyncForegroundService.kt:138-139`) **and** activity `bleManager.connect` (`MainActivity.kt:621`) | yes (UI instance connects) |
| **Select display** | activity instance connects + publishes transport (`:345-347`) | yes |
| **Time-sync alarm** (default every 10 min) | fresh one-shot connect → sync → `cleanup()` disconnect (`SyncAlarmReceiver.kt:86`, `:127`); does **not** republish the transport, does **not** drain the queue, does **not** restart the service | **no** — transient seconds-long link, UI instance stays Disconnected |
| **Weather alarm** (default 6 h) | same one-shot connect, plus `ensureForegroundService()` in `finally` (`:234`) → service reconnects + drains queue | partially (only if the activity instance is also reconnected, which it is not) |
| **System restarts the sticky service** | `START_STICKY` (`:84`) → `connectToDisplay()` | no (service instance only) |
| **Manual disconnect** (003 FR-011, intended) | `autoConnectSuspended=true`, both GATTs released, service stopped; every automatic path skips via `AutoConnectPolicy`; only Sync now / device select reconnect | n/a — this is the spec'd behavior |

Queue behavior: the listener publishes writes through `TransferBus.transport`;
on a write failure `NotificationTransferService.transferNotification` re-queues
(`NotificationTransferService.kt:76-80`), and `drainQueue` runs **only** in
`SyncForegroundService.connectToDisplay()` success (`:139`). So after a drop
notifications wait for a *service* reconnect.

## 4. Gaps vs. specification

1. **001 FR-005 is not implemented** (`specs/001-ble-display-sync/spec.md:78`):
   *"automatic reconnect with retry/backoff … no user action required"*, and
   the edge case *"connection lost during time correction → retry the
   connection"* (`:65`). The code has no connection-level retry/backoff at all.
   (The only backoff in the codebase is `TimeSyncManager.syncAt`'s
   **write** retry on the same transport, `TimeSyncManager.kt:56-93` — it
   cannot recover a dropped link.)
2. **001 FR-001** *"time correction … on BLE reconnect"* — with no auto
   reconnect, a mid-session drop is only ever corrected by the next
   time-sync alarm's transient connect, never by a real recovery connection.
3. **State machine not implemented as documented**: `data/Display.kt:26-28`
   and `001/data-model.md:108-110` claim
   `connected --(timeout)--> reconnecting`, `reconnecting --(success)--> connected`;
   in reality `RECONNECTING` is only set while an explicit `connect()` is in
   flight (`BleManager.kt:199`), and no timeout ever transitions a live
   connection to `RECONNECTING`.
4. **002 tasks T003 note is inaccurate** (`specs/002-…/tasks.md:40`):
   *"BleManager's internal auto-reconnect needs no re-publish"* — BleManager
   has **no** internal auto-reconnect.
5. **Status divergence**: because each owner keeps a private StateFlow, the UI
   can show Disconnected while the service (or the alarm's transient link)
   holds a working connection, and vice versa. `TransferBus.transport`'s
   `isConnected` reflects the *service's* instance, not the UI's.
6. **No Bluetooth-adapter handling**: nothing reacts to the adapter being
   toggled off/on (no `ACTION_STATE_CHANGED` receiver); recovery relies on the
   same user-action paths.
7. **Validation pending**: 001 `validation-results.md` T059 (24 h stability
   soak, disconnect/reconnect counts) and SC-004 are still unpopulated.

## 5. Root cause of the observed behavior

After an unexpected drop (display off / out of range / link loss):

1. Both live instances flip to `DISCONNECTED` → the Home status line shows
   **Disconnected** and stays there; the Disconnect button hides
   (`AutoConnectPolicy.disconnectActionAvailable` → false), so there is no
   "reconnecting" feedback at all.
2. Notification writes fail → everything is **queued**; the queue is only
   drained when the *service* runs `connectToDisplay()` again, which happens
   only on Sync now / app start / weather alarm / sticky-service restart.
3. The only automatic connect that still fires is the **time-sync alarm's
   one-shot** link (≤10 min cadence): it connects, sends time, disconnects
   immediately, does not touch the UI or the transport — so from the user's
   perspective the app "never reconnects", even though a seconds-long link may
   be opened behind the scenes.

In short: **recovery currently requires user action (Sync now / Select
display), which is exactly what 001 FR-005 forbids for the unexpected-drop
case** (the user-action-only rule is correct only for the 003 FR-011 *manual*
disconnect).

## 6. Fix options (for a future round — decision required)

Constraints any option must honor:
- skip reconnect while `autoConnectSuspended` (003 FR-011) or no paired
  address; keep `AutoConnectPolicy` as the single gate;
- bounded exponential backoff + cap (avoid hammering the BLE stack; NFR-001
  battery ≤5 %/24 h);
- reconnect must republish the transport **and** drain the notification queue
  (001 edge case "display powered off");
- one status source for the UI (avoid §4.5 divergence).

Options (increasing invasiveness):

1. **Service-owned reconnect loop** — `SyncForegroundService` collects its
   `connectionStatus`; on unexpected `DISCONNECTED` schedule reconnects with
   backoff (e.g. 1 s → 30 s cap, reset on success), drain queue on success.
   Activity keeps its own instance for manual actions, or better: UI observes
   the service's status. Smallest change that satisfies FR-005.
2. **BleManager-level auto-reconnect** — finally implement the declared
   `onDisconnected`/`onReconnected` contract inside `BleManager` (retry with
   backoff, honoring a `suspended` predicate). Fixes all three owners at once
   but mixes policy into the transport and needs care with the one-shot
   `connect()` continuation/timeout semantics.
3. **Single connection owner (process-wide ConnectionManager)** — one
   `BleManager` shared by activity/service/alarms (holder like `TransferBus`),
   everyone reads one status flow; alarms reuse the live link instead of
   opening transient GATTs. Cleanest end state, largest refactor (out of
   "simplicity" scope unless the team accepts it).
4. **Minimal patch only** — wire `onDisconnected` in `SyncForegroundService`
   to `connectToDisplay()` with a fixed delay retry (no backoff). Fast, but
   still no backoff (spec says retry/backoff) and keeps §4.5 divergence.

Open questions before speckit planning: which option; backoff parameters and
attempt limits (give up → leave DISCONNECTED and log, or keep retrying
forever?); whether the transient time-sync connect should be replaced by
reusing the recovered link (FR-001 "on BLE reconnect"); UI wording while
reconnecting (status line currently has a `RECONNECTING` text already).

## 7. Design direction: single owner with battery-bounded recovery (option 3)

> **Status: implemented (008-connection-recovery)** - shipped as
> `connection/ConnectionManager.kt` (single GATT owner, init from
> `SmacloApplication`) + pure `connection/ReconnectPolicy.kt` (16 unit
> tests), rewired `MainActivity` / `SyncForegroundService` /
> `SyncAlarmReceiver`, Settings "Connection recovery" (008 FR-039), dead
> `BleManager.onDisconnected`/`onReconnected` deleted. Verification of the
> energy claims = NFR-001/T062 with the three scenarios in §7.4.

### 7.1 Energy budget of the status quo (why fear of auto-reconnect is misplaced)

Per day at defaults (10 min time sync / 6 h weather):

- **144 time-sync ticks × (fresh `connectGatt` + GATT service discovery + write + disconnect)** —
  even while the foreground service already holds a live link. Each tick is a
  third, transient GATT to the same device (`SyncAlarmReceiver` builds its own
  `BleManager`). Connect handshakes + GATT DB reads are the radio-heavy part of
  this app's BLE usage, and they repeat 144×/day.
- **2 persistent GATT connections** (activity + service) to the same device.
- **144 exact-alarm wakes** (`setExactAndAllowWhileIdle`, `SyncScheduler.kt:93`)
  — these exist today and are independent of the reconnect design.
- Scanning is user-initiated only (`SCAN_MODE_LOW_LATENCY` in the picker);
  weather is network-dominated (6×/day).

Conclusion: the current waste is **connection churn + duplicate links**, not
the absence of reconnects. A single owner that *keeps* one link and *writes*
from it removes that churn — so the design below is expected to be
**battery-neutral to net-positive**, with the only new cost being bounded
per-outage retry bursts.

### 7.2 Target architecture

- **`ConnectionManager`** (process-wide singleton): owns the single
  `BleManager`; exposes one `status: StateFlow<ConnectionStatus>` and the
  `BleTransport`; entry points `requestConnect()`, `manualDisconnect()`
  (sets `autoConnectSuspended` + tears down — the existing
  `AutoConnectPolicy` stays the single gate).
- All current owners become clients: `MainActivity` (UI + Sync now + device
  select), `SyncForegroundService` (FGS `connectedDevice` keeper + queue
  drain on status→CONNECTED), `SyncAlarmReceiver` (jobs **reuse the live
  link**: encode+write only; connect only when DISCONNECTED, via the manager).
- `TransferBus.transport.isConnected` and the UI status line both read the
  manager's status (fixes §4.5 divergence).
- Steady state: **one** maintained GATT, zero per-tick connect cycles.

### 7.3 Reconnect policy: burst → defer → trigger (the battery guard)

On unexpected `DISCONNECTED` while `!autoConnectSuspended && paired`:

1. **Burst**: at most 5 attempts at 1 s, 2 s, 4 s, 8 s, 16 s (each `connectGatt`
   capped by the existing 10 s timeout). Success → CONNECTED, counters reset,
   notification queue drained.
2. **Defer**: if the burst is exhausted (display off / out of range) → stay
   DISCONNECTED and **stop touching the radio**. Re-arm only on triggers:
   next time-sync alarm (≤10 min default), weather alarm, app
   foreground/Sync now, service (re)start. FR-005's "no user action required"
   still holds — worst case recovery is one alarm interval.
3. **Circuit breaker**: if 3 consecutive bursts end without a *stable*
   connection (connected ≥60 s), suppress further bursts until a trigger
   fires. This caps the worst case for a flapping link at ~3 bursts per
   outage instead of unbounded radio churn.
4. Never while suspended (003 FR-011 unchanged); never an automatic *scan*
   (direct connect to the known address only).
5. **No wakelocks**: retries are plain coroutine/Handler delays inside the
   already-running FGS — in doze the CPU is suspended and the timers slip,
   which *favors* battery; hard-wake recovery rides the existing exact alarms.

### 7.4 Expected energy balance

| | Today | Option 3 |
|---|---|---|
| connect+discovery cycles | 144/day (+ per outage) | 0 while connected; ≤5 per drop burst |
| persistent GATTs | 2 (+1 transient/tick) | 1 |
| radio after display off | (nothing, but also no recovery) | ≤3 bursts/outage, then quiet until alarm |
| wakelocks / auto-scan | none | none (unchanged) |

Verification: existing **NFR-001 / T062** (`dumpsys batterystats` 24 h) plus
three scenarios — steady connected, display-off outage ≥8 h, and a flapping
link (power-cycle the display) — recorded in
`specs/001-ble-display-sync/validation-results.md`.

### 7.5 Parameters (decided in 008)

- burst schedule: `reconnect_attempts` default **5**, delays **1 s, 2 s, 4 s, 8 s, 16 s**
  (D·2ⁿ, 30 s cap), user-tunable in Settings "Connection recovery"
  (retries Off/3/5/10 × interval 1 s/2 s/5 s, 008 FR-039);
- stable window **60 s**, flap limit **3** unstable connections within the
  window -> defer (breaker);
- defer triggers (unchanged from §7.3): time-sync alarm, weather alarm,
  service start, Sync now, device selection - an arriving notification is
  **not** a nudge (battery first);
- recovery bound = alarm interval (user-tunable per 006, 1-1440 min);
- transient one-shot alarm connections: **removed entirely** (jobs call
  `ConnectionManager.ensureConnected()` and write on the live link).

### 7.6 Scope of change

New `ConnectionManager` + pure policy tests (burst/defer/breaker/suspend);
rewire `MainActivity`, `SyncForegroundService`, `SyncAlarmReceiver`,
`TransferBus`, UI observer; delete dead `onDisconnected`/`onReconnected`
API; fix docs (`Display.kt` state-machine comment, 002 tasks T003 note,
001 FR-005 implementation note). No `ble/` protocol changes (constitution II
single-display preserved).
