# Phase 1 Data Model: Usability Enhancements (Round 3)

**Date**: 2026-10-17 | **Plan**: [plan.md](./plan.md) | **Spec**: [spec.md](./spec.md)

---

## Entity: MatchRule (extended)

Same fields as 002 data-model.md plus the format template.

| Field | Type | Constraints / Validation |
|-------|------|---------------------------|
| `id` | UUID | required, generated at creation |
| `target` | enum `CONTENT` \| `SOURCE_PACKAGE` | required |
| `matcher` | enum `REGEX` \| `SUBSTRING` | required |
| `pattern` | String | required, trimmed, non-empty, max 200 chars |
| `expectation` | enum `MUST_MATCH` \| `MUST_NOT_MATCH` | required |
| `icon` | Int? (0, 2-8) | optional send-icon override (FR-010); `null` = auto |
| `format` | String? | NEW (FR-017): trimmed on save, empty stored as `null`, max 200 chars; never influences matching |

**Persistence round-trip** (FR-016): Gson JSON object per rule
`{"id":"...","target":"CONTENT","matcher":"REGEX","pattern":"...","expectation":"MUST_MATCH","icon":null,"format":"..."}`.
Unknown/missing JSON fields fall back to Kotlin defaults (`icon`/`format` null) so a rule file
written by a future version still loads the common fields.

## Store States & Transitions (NotificationRuleStore)

```
[unattached]  (unit tests / before Application.onCreate) - pure in-memory behavior, unchanged

attach(context) once
  prefs empty            -> []
  prefs valid JSON       -> [rules...]  (StateFlow seeded; new observers see loaded list)
  prefs corrupt JSON     -> [] + AppLogger.e  (never crashes)

create/update/delete  -> mutate StateFlow AND write-through JSON (synchronized)
clear()               -> in-memory reset; when attached, also wipes the stored JSON
```

## Entity: AppSettings.autoConnectSuspended (NEW, FR-011)

| Field | Type | Default | Meaning |
|-------|------|---------|---------|
| `autoConnectSuspended` | Boolean | `false` | While `true` every automatic connect path skips connecting (logged); cleared by user-driven reconnect (Sync now / Select display) |

Derived pure decisions (`connection/AutoConnectPolicy`):

| Situation | Decision |
|-----------|----------|
| `!suspended` | auto/scheduled connect allowed |
| `suspended` | foreground-service connect, time-sync job, weather job all skip (log + reschedule) |
| disconnect action while connected | set `suspended=true`, disconnect both GATT owners, `stopSelf()` foreground service |
| Sync now / device select | set `suspended=false`, start foreground service, connect |

## Entity: WeatherStatus (extended, FR-013/FR-014)

| Field | Type | Meaning |
|-------|------|---------|
| temperature / condition / location / lastUpdated / stale / lastError | (unchanged) | as today |
| `sentSummaryLine` | String? | decoded line of the last transmitted (or stale re-sent) payload, `21°C · Clear (code 0x0000)` |
| `sentPayloadHex` | String? | hex of the last written (or stale re-sent) 7-byte payload, `31 01 01 01 ...` |
| `sentLatitude` | Double? | rounded coordinate actually sent (`null` = no fix / city search) |
| `sentLongitude` | Double? | rounded coordinate actually sent (`null`) |

Rendering (`ble/WeatherPayloadFormatter`, pure):

```
line1 = "<temp>°C · <condition> (code 0x<BE hex>)"   # decoded from payload bytes (code order amended by 004 FR-021)
line2 = "<payload hex uppercase spaced>"
line3 = "sent coordinates: <lat>, <lon>" | "no coordinates sent (city search)"
```

`weather/LocationObfuscator.round2(v) = Math.round(v * 100.0) / 100.0` (half-up; keeps values inside lat/lon ranges).

## Entity: NotificationTransferGate (NEW, FR-015)

```
shouldTransfer(entry, rules): Boolean = rules.any { evaluate(entry, it) == SATISFIED }
```

- Zero rules -> `false` (strict mode, user decision).
- `INVALID` rules never count as satisfied (existing evaluator semantics).
- Live path: `false` -> log skip, no transfer, no queue; `true` -> existing transfer/queue flow.
- History capture is **before** the gate and unchanged (all non-excluded notifications).
- Workbench resend does not consult the gate (explicit action).

## Entity: NotificationRuleFormatter (NEW, FR-017)

```
render(format, entry, rule): String               # rule supplies target/pattern/matcher for tokens & groups
resolveMessage(entry, rules): String?             # first SATISFIED rule with format -> render, else null
```

Token table:

| Token | Resolution |
|-------|------------|
| `{title}` / `{body}` / `{package}` | entry fields (`sourcePackage`) |
| `{1}`..`{9}` | group n of `Pattern.compile(pattern).matcher(targetValue).find()`; empty when matcher != REGEX or group absent |
| `{{` / `}}` | literal `{` / `}` |
| other `{...}` | kept literally |

Output: cap 120 chars; caller falls back to default `title: body` when the result is blank.

## Relationships

```
SmacloNotificationListenerService
  --capture--> NotificationHistoryStore (all non-excluded, unchanged)
  --gate(NotificationTransferGate)--> true  --message(NotificationRuleFormatter + icon resolver)--> transfer/queue
                                     --> false --log--> (done)
  --reads--> NotificationRuleStore (StateFlow, seeded by SmacloApplication.attach)

SmacloApplication --attach--> NotificationRuleStore --write-through--> SharedPreferences JSON
MainActivity / SyncForegroundService / SyncAlarmReceiver --read--> AppSettings.autoConnectSuspended
WeatherManager --round(LocationObfuscator)--> WeatherRepository(OWM) ; --status(sent*)--> weather card
```
