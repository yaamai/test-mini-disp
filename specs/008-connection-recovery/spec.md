# Feature Specification: Connection Recovery (single owner + battery-bounded auto-reconnect)

**Feature ID**: 008-connection-recovery
**Date**: 2026-12-01
**Status**: implemented
**Parent**: 001-ble-display-sync FR-005 (this feature implements it); preserves 003 FR-011 semantics; analysis basis: `specs/001-ble-display-sync/connection-recovery.md`

## User Problem

1. **No recovery after an unexpected drop (field observation).** When the
   display↔phone link drops (display off, out of range, interference), the
   app stays Disconnected: the Home status never changes, notifications stay
   queued, and only Sync now / device selection bring the link back. 001
   FR-005 requires *automatic reconnect with retry/backoff, no user action*.
2. **Root causes (see analysis).** Three independent `BleManager` instances
   (activity / foreground service / each alarm job) hold separate GATT links
   and separate status flows; nothing observes a mid-session drop (the
   `onDisconnected`/`onReconnected` callbacks are dead code); alarm jobs open
   a transient third connection every tick (connect + GATT discovery +
   disconnect, 144×/day at the default 10 min) that is invisible to the UI
   and the notification queue.
3. **Any fix must not increase battery consumption** (NFR-001 ≤ 5 %/24 h).

## Desired Behavior

- FR-037: **Single connection owner.** A process-wide `ConnectionManager`
  owns the only `BleManager`/GATT link and is the single source of the
  connection status (`StateFlow`). The activity UI, the foreground service,
  `TransferBus` publish/clear and the transfer gate all read that one status.
  - Alarm jobs (time sync, weather) **reuse the live link**: while CONNECTED
    they only write; when not connected they ask the manager instead of
    opening their own GATT. The per-tick connect/disconnect cycles are gone.
  - The notification retry queue **drains automatically on every transition
    to CONNECTED** (not only when the service starts).
  - Manual disconnect (003 FR-011) keeps its exact semantics: while
    `autoConnectSuspended` no automatic connect of any kind may run (burst,
    trigger, alarm job); only Sync now / device selection clear the flag and
    reconnect; the foreground service still stops.
- FR-038: **Battery-bounded automatic reconnect.** On an *unexpected*
  disconnect while not suspended and a display is paired:
  1. **Burst** — up to N attempts (N = FR-039 setting, `Off` = 0): first
     attempt immediately, then delays `D, 2D, 4D, …` capped at 30 s (D =
     FR-039 interval setting). Every attempt is a direct `connectGatt` to the
     stored address (**never a scan**), bounded by the existing 10 s connect
     timeout, with **no wakelock** (plain coroutine delays inside the
     already-running process).
  2. Success → status `CONNECTED`, transport published, queue drained. A
     connection that lasts ≥ 60 s is **stable** and resets the flap counter.
  3. **Defer** — when the burst is exhausted (display off / out of range)
     the manager stops touching the radio entirely. It re-arms on **triggers**:
     time-sync alarm tick, weather alarm tick, service start, app start /
     Sync now, device selection. A trigger in deferred state allows **at most
     one attempt**; a trigger while a burst is already running is ignored.
     Worst-case recovery without user action = one time-sync interval
     (existing 006 setting, 1–1440 min).
  4. **Flap guard** — 3 connections that each drop before lasting 60 s push
     the manager into deferred state (one attempt per trigger), so a flapping
     link cannot burn battery in a loop.
  5. While suspended: never auto-connect (003 FR-011).
- FR-039: **Configurable recovery timers** (Settings screen, new
  "Connection recovery" section):
  - **Reconnect retries**: `Off / 3 / 5 / 10` (default **5**) → N of FR-038.
  - **Reconnect interval**: `1 s / 2 s / 5 s` (default **1 s**) → base delay D
    (delays are `D, 2D, …` capped 30 s).
  - The defer/recovery bound is **not** a new timer: it follows the existing
    time-sync interval (006).
  - Stable window (60 s) and flap limit (3) are internal constants
    (simplicity). Setting changes apply to the next reconnect decision
    without an app restart (providers are read live).

## Scenarios

1. **Brief blip** (interference): the link drops → burst attempt at t+0
   succeeds → status Reconnecting→Connected within ~1 s, queued
   notifications drain. No user action.
2. **Display off for hours**: drop → burst (defaults: t+0, 1 s, 2 s, 4 s,
   8 s, each ≤10 s connect timeout) fails → deferred, radio idle; every
   time-sync tick (≤10 min) allows one attempt. Display turned back on →
   next tick reconnects, syncs, drains the queue. No user action.
3. **Flapping display**: three connections that die before 60 s → deferred →
   only one attempt per trigger until a connection survives 60 s.
4. **Manual disconnect** (003): Disconnect button → suspended, link released,
   service stopped; no automatic reconnect within one interval (SC-007
   unchanged); Sync now clears the flag, reconnects, drains the queue.
5. **Settings**: retries `Off` → no burst (defer immediately, recovery rides
   the alarm); interval `5 s` → delays 0, 5, 10, 20, 30 s (cap hit).
6. **Time-sync tick while connected**: writes directly through the live
   link — zero connect/disconnect cycles.
7. **UI truth**: the Home status always reflects the single link
   (Reconnecting during attempts, Connected/Disconnected otherwise) — no
   more status that diverges from the transport.

## Out of Scope

- Automatic scanning / rediscovery (the paired address is known; direct
  connect only).
- OS-level bonding (`createBond`), multi-display support.
- Changing the exact-alarm cadence (006 owns it) or weather/notification
  protocol behavior.
- Wakelock-based retry in doze (deliberately none — doze naturally defers
  the timers; recovery rides `setExactAndAllowWhileIdle` alarms).
- A master "auto-reconnect" switch separate from the existing manual
  disconnect suspension.

## Battery acceptance

- NFR-001 / T062 (`adb shell dumpsys batterystats`, ≤5 %/24 h) measured for
  three scenarios and recorded in
  `specs/001-ble-display-sync/validation-results.md`: steady connected,
  display-off outage ≥ 8 h, flapping link (power-cycling the display).
- Steady-state radio budget must not exceed today's: 1 persistent GATT
  (was 2 + 1 transient tick) and zero per-tick connect cycles.

## Contract notes

- `TransferBus` publish/clear timing stays "published while connected"
  (now performed by `ConnectionManager` on status transitions) — contract
  C3/C5 wording unchanged.
- 002 tasks T003's claim of a "BleManager internal auto-reconnect" is
  corrected to reference `ConnectionManager`.
- `data/Display.kt` / 001 `data-model.md` state-machine comments are
  updated to the real machine (DISCONNECTED/RECONNECTING/CONNECTED driven by
  the manager; RECONNECTING only while an attempt is in flight).
