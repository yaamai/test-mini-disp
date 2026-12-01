# Data Model — 008 Connection Recovery

## AppSettings (new keys)

| Key | Type | Default | Allowed | Meaning |
|---|---|---|---|---|
| `reconnect_attempts` | Int | `5` | `0, 3, 5, 10` (0 = Off) | FR-038 burst size N; getter falls back to 5 on any out-of-range value |
| `reconnect_base_delay_ms` | Long | `1000` | `1000, 2000, 5000` | FR-039 base delay D; getter falls back to 1000 on out-of-range |

Existing keys involved (unchanged): `paired_display_address`,
`auto_connect_suspended`, `time_sync_interval_minutes` (defer bound),
`weather_update_interval_hours`.

## ConnectionManager (process singleton)

| Field | Type | Meaning |
|---|---|---|
| `bleManager` | `BleManager` (lateinit, app context) | the single GATT owner |
| `status` | `StateFlow<ConnectionStatus>` | delegate of the manager's `BleManager` — the one status everyone reads |
| `transport` | `NotificationTransferService.BleTransport` | `isConnected` = status == CONNECTED; published/cleared on transitions |
| `attemptJob` / `stableJob` | `Job?` | pending scheduled attempt / stable-window timer (cancelled on manual disconnect) |
| `policy` | `ReconnectPolicy` | pure decision logic (below) |

Status transitions performed by the manager on top of `BleManager`:

- → CONNECTED: `TransferBus.publish(transport)`, drain the retry queue,
  `policy.onConnected()`, start the stable-window timer (60 s).
- → DISCONNECTED: `TransferBus.clear(transport)`, cancel stable timer;
  if suspended → `policy.resetForManualDisconnect()`, else
  `handleNext(policy.onUnexpectedDrop())`.

## ReconnectPolicy (pure, unit-tested)

Phase: `DISCONNECTED | BURST | TRIGGER_ATTEMPT | CONNECTED_AWAITING_STABLE |
CONNECTED_STABLE | DEFERRED`

Inputs (lambdas, read live): `attemptsProvider` (N), `baseDelayMsProvider`
(D), `suspendedProvider`.

Events → `Next`:

| Event | Condition | Effect | Next |
|---|---|---|---|
| `onUnexpectedDrop` | suspended / DEFERRED / BURST / TRIGGER_ATTEMPT | — | `Ignore` |
| `onUnexpectedDrop` | CONNECTED_AWAITING_STABLE | `unstableCycles++`; ≥3 → DEFERRED, else burst | `Defer` / `Schedule(0)` |
| `onUnexpectedDrop` | CONNECTED_STABLE / DISCONNECTED | burst (N=0 → DEFERRED) | `Schedule(0)` / `Defer` |
| `onAttemptFailed` | BURST, `attemptIndex+1 < N` | schedule delay `min(D·2^(k−1), 30 s)` for attempt k | `Schedule(delay)` |
| `onAttemptFailed` | BURST, attempts exhausted | DEFERRED | `Defer` |
| `onAttemptFailed` | TRIGGER_ATTEMPT | DEFERRED | `Defer` |
| `onConnected` | any | phase = CONNECTED_AWAITING_STABLE (stable timer started by manager) | `Ignore` |
| `onStable` | awaiting | phase = CONNECTED_STABLE, `unstableCycles = 0` | `Ignore` |
| `onAutoTrigger` | suspended / CONNECTED_* / BURST / TRIGGER_ATTEMPT | — | `Ignore` |
| `onAutoTrigger` | DEFERRED | phase = TRIGGER_ATTEMPT, one attempt | `Schedule(0)` |
| `onAutoTrigger` | DISCONNECTED | burst | `Schedule(0)` |
| `onManualConnect` | any (suspend flag cleared by manager first) | reset counters/phase → burst | `Schedule(0)` |
| `resetForManualDisconnect` | — | phase = DISCONNECTED, counters 0 | — |

Delay schedule (attempt k, 0-based): `k = 0 → 0 ms`;
`k ≥ 1 → min(D · 2^(k−1), 30_000)` ms.

`Next` = `Schedule(delayMs) | Defer | Ignore` — `Defer` and `Ignore` produce
no radio activity; `Defer` logs "deferred (waiting for trigger)".

## Unchanged entities

- `ConnectionStatus { DISCONNECTED, CONNECTED, RECONNECTING }` (001
  data-model) — semantics: RECONNECTING only while an attempt is in flight.
- `TransferBus` API (`publish`/`clear` self-matching) and
  `NotificationTransferService` queue/drain — callers unchanged, publisher
  becomes the manager.
- `AutoConnectPolicy.decide(suspended)` remains the single gate for
  automatic/scheduled connect paths.
