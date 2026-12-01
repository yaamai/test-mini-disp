# Contracts: Notification Test Workbench

**Feature**: [spec.md](../spec.md) | **Data model**: [data-model.md](../data-model.md) | **Date**: 2026-10-17

These contracts pin the behavior shared by unit tests, UI, and field validation. This feature
does NOT change any BLE protocol contract - notification payload bytes remain exactly as
defined in `specs/001-ble-display-sync/contracts/ble-contracts.md`.

---

## C1. Match Semantics (truth table)

> **Amended by 007 (FR-034/FR-035, 2026-10-30)**: a rule is a non-empty list of
> conditions (each with its own target/matcher/pattern/expectation) joined by one
> combinator `ALL` (AND) / `ANY` (OR). Targets gained `TITLE` and `BODY`.
> `evaluateCondition` = the per-condition truth table below; the rule result reduces
> those results via the combinator; **any INVALID condition makes the whole rule
> INVALID**. Entry `matched`, the transfer gate, icon and format resolution still
> consume rule-level `SATISFIED` only. `{1}`..`{9}` format groups come from the
> rule's first REGEX condition.

Input value = target field of the history entry:

- `CONTENT` -> `title + " " + body` of the entry (the same content the transfer uses)
- `SOURCE_PACKAGE` -> `sourcePackage` of the entry (always present)

Matcher result `R`:

| Matcher | R = true |
|---------|----------|
| `SUBSTRING` | `value.contains(pattern)` (case-sensitive) |
| `REGEX` | `Pattern.matches`-style search: `pattern` found anywhere in `value` (`Pattern.compile(pattern).matcher(value).find()`) |

If `REGEX` fails to compile -> evaluation = `INVALID` (never an exception, never a crash, FR-007).

Satisfaction (full truth table):

| Expectation | R | Evaluation |
|-------------|---|------------|
| `MUST_MATCH` | true | `SATISFIED` |
| `MUST_MATCH` | false | `NOT_SATISFIED` |
| `MUST_NOT_MATCH` | true | `NOT_SATISFIED` |
| `MUST_NOT_MATCH` | false | `SATISFIED` |
| any (invalid regex rule) | - | `INVALID` (rule skipped) |

**Entry matched flag** = at least one `SATISFIED` evaluation among all valid rules (FR-005).
Zero rules / zero valid rules -> no match status shown (not "unmatched").

## C2. History Capture Contract

> **Amended by 003 (FR-015, 2026-10-17)**: capture and live transfer are no longer the
> same population - capture keeps recording every non-excluded notification, while the
> LIVE transfer/queue step is additionally gated by `NotificationTransferGate`
> (at least one SATISFIED rule; strict: zero rules = transfer nothing). The workbench
> manual resend is exempt from that gate.

- Capture occurs for every notification passing the shared exclusions:
  ongoing notifications, the app's own package (same filters as live transfer), regardless
  of any rule evaluation.
- Each capture appends one `NotificationHistoryEntry`; capacity 100, oldest dropped;
  UI order newest first.
- Capture works with no BLE connection and no transport published (history never depends on
  `TransferBus`).
- History is session-scoped: cleared on app restart; the workbench never claims otherwise.

## C3. Resend Contract (US3)

Call: resend uses a **non-queuing variant** of the transfer path (same encoder, same
logging - only the live path's queue-on-failure side effect is disabled), invoked with the
transport from `TransferBus`.

| Situation | Required observable outcome | Must NOT happen |
|-----------|-----------------------------|-----------------|
| Transport published and `isConnected == true` | Outcome reported within **10 s** (SC-003): success, or failure with reason; payload written equals the standard notification transfer bytes for that entry | Silent swallow |
| No transport published, or `isConnected == false` | Immediate visible failure: "display not connected"; nothing written | Queueing, crash, fake success |
| Write/transfer exception | Visible failure with reason; row returns to resendable state | Crash, history mutation |
| Resend tapped again after failure | New attempt allowed (row state machine in data-model.md) | Blocked state |

Additional rules:
- **No-queue guarantee**: because the live `transferNotification` queues on both the
  not-connected branch and on write exception, resend MUST NOT reuse it as-is; it must call a
  variant with queue-on-failure disabled. If the transport disconnects between the fast-path
  check and the write, the result is a visible failure and the notification is **not** queued -
  the live path's queue behavior applies only to live notifications.
- Resend button exists only on rows where `matched == true`.
- While `SENDING`, the row's resend button is disabled (no concurrent duplicate send).
- Resend does not add, remove or modify history entries (spec assumption).
- Every attempt logs start/outcome via `AppLogger` (payload hex dump comes from the transfer
  path) so results appear in the diagnostics log (constitution I).

## C4. Rule Editor Contract (FR-003/FR-004/FR-007/FR-010/FR-017)

> **Amended by 003 (FR-017, 2026-10-17)**: added the optional `format` template field
> and its validation row.
>
> **Amended by 007 (FR-034, 2026-10-30)**: the editor manages a list of condition rows
> (add/remove, at least one row, combinator toggle ALL/ANY) with the same per-pattern
> validation applied to every row; icon and format stay rule-level. "Edit existing rule"
> now passes the rule id (store lookup); the two prefill actions still deliver a
> single-condition rule. Rule identity display = first condition target+pattern (`+N`
> when more follow).

Fields: target (CONTENT | SOURCE_PACKAGE), matcher (REGEX | SUBSTRING), pattern, expectation
(MUST_MATCH | MUST_NOT_MATCH), send icon (Auto | transmissible protocol icon 0 or 2-8),
format template (optional, 003 FR-017).

| Validation | Behavior |
|------------|----------|
| Empty/whitespace-only pattern | Save rejected with inline error |
| Pattern longer than 200 chars | Save rejected with inline error |
| `REGEX` with syntactically invalid pattern | Save rejected with inline error (live check) |
| Send icon (FR-010) | Optional selector: **Auto (from app)** default or a transmissible protocol icon (0 or 2-8; 1 = "invalid" is rejected by the display and is not offered); stored on the rule; applied only while a rule is satisfied (first satisfied rule with an icon, in list order); never influences matching |
| Format template (003 FR-017) | Optional text, <= 200 chars (live inline check), trimmed on save, empty stored as `null`; placeholders `{title}` `{body}` `{package}` `{1}`..`{9}`, `{{`/`}}` escape, unknown `{tokens}` kept literally; applied as the transferred message while the rule is satisfied (first satisfied rule WITH a format, in list order; default `title: body` when none/blank; rendered output capped at 120 chars); never influences matching |
| Prefill from history entry (FR-004) | **Two row actions**: "from content" -> editor with `target=CONTENT`, `matcher=SUBSTRING`, pattern prefilled from the entry's content; "from package" -> editor with `target=SOURCE_PACKAGE`, `matcher=SUBSTRING`, pattern prefilled from the entry's source package; expectation defaults to `MUST_MATCH`, icon defaults to Auto, format starts empty; nothing is saved until the user confirms |
| Edit existing rule | Same validation; id preserved; evaluations rederived ≤ 1 s (SC-002) |
| Delete | Immediate removal, evaluations disappear from all rows |

Rule identity in the list = `target` + `pattern` (no separate name).

## C5. Screen States Contract (FR-008 / FR-009)

> **Amended by 003 (FR-018, 2026-10-17)**: the entry point is the "Notifications"
> tab of the shared bottom navigation bar; the standalone main-screen button is removed.

Entry point: "Notifications" bottom-nav tab (formerly a "Notification test" button on the
main screen, beside View Logs).

| State | Shown content |
|-------|----------------|
| Notification access not enabled | Guidance text + action opening the system notification-access settings screen; no misleading empty list |
| Access enabled, history empty | Empty-state message ("no notifications captured this session") |
| Access enabled, history present | Rows per data-model; per-rule badges; matched flag; resend on matched rows (resend disabled/error when disconnected per C3) |
| Rules empty | History shown without match status (C1 zero-rule rule) |

Capture and rule evaluation MUST work with no BLE connection; only resend requires one (FR-008).

## C6. Non-Contracts (explicitly out of scope)

- No persistence of **history** across app restart (research R2).
  **Amended by 003 (FR-016, 2026-10-17)**: **rules** ARE persisted (SharedPreferences + JSON,
  loaded at startup); only history stays session-scoped.
- No automatic resend on match (user decision - manual button only).
  **Amended by 003 (FR-015)**: live transfer now requires at least one SATISFIED rule
  (strict gate); manual resend remains gate-exempt as an explicit action.
- No change to BLE payloads, UUIDs, or the 001 notification contract (FR-010 only selects a different transmissible value of the existing icon byte at position 2; icon 1 is never selected).
- No background/scheduled work introduced (battery budget of 001 unaffected).
