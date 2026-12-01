# Phase 1 Data Model: Notification Test Workbench

**Date**: 2026-10-17 | **Plan**: [plan.md](./plan.md) | **Spec**: [spec.md](./spec.md)

All entities are session-scoped (in memory, cleared on app restart) - see research R2.

---

## Entity: NotificationHistoryEntry

One captured notification of the current session.

| Field | Type | Constraints / Validation | Source |
|-------|------|---------------------------|--------|
| `id` | UUID | required, generated at capture | capture time |
| `title` | String | non-null, already truncated to display transfer limit (max 50 chars) | notification extras |
| `body` | String | non-null, already truncated to display transfer limit (max 200 chars) | notification extras (big text preferred, same as transfer) |
| `sourcePackage` | String | required non-null (captured from the status-bar notification; own-package and ongoing notifications never enter the store) | `sbn.packageName` |
| `capturedAt` | Instant | required, epoch millis of the original post time | `sbn.postTime` |
| `transferred` | (not stored) | resend outcome is transient UI state, never persisted on the entry (spec: resend does not create/modify history) | - |

**Validation rules (store level)**
- Append only through the single capture call used by the listener (FR-001).
- Capacity: exactly 100 entries; appending entry 101 drops the oldest.
- Order exposed to UI: newest first.

**Derived**: `content` for matching = `title + " " + body` (documented in contracts).

## Entity: MatchRule

> **Amended by 007 FR-034 (2026-10-30)**: a rule is now
> `id + conditions: List<RuleCondition> + combinator: ALL|ANY + icon + format`.
> `RuleCondition` keeps the former per-rule field set
> (`target` ∈ SOURCE_PACKAGE|CONTENT|TITLE|BODY, `matcher`, `pattern`,
> `expectation`); evaluation reduces conditions via the combinator and an
> invalid-regex condition makes the whole rule INVALID. Legacy stored JSON
> decodes as a single-condition ALL rule. See
> `specs/007-rule-groups-debug-filter/data-model.md`.

A user-defined expectation (FR-003). No separate name - a rule is identified in the list by
`target` + `pattern` (spec assumption).

| Field | Type | Constraints / Validation |
|-------|------|---------------------------|
| `id` | UUID | required, generated at creation |
| `target` | enum `CONTENT` \| `SOURCE_PACKAGE` | required, exactly one |
| `matcher` | enum `REGEX` \| `SUBSTRING` | required, exactly one |
| `pattern` | String | required, trimmed, non-empty (editor rejects empty); max 200 chars |
| `expectation` | enum `MUST_MATCH` \| `MUST_NOT_MATCH` | required, exactly one |
| `icon` | Int? (0, 2-8) | optional send-icon override (FR-010); `null` = auto (package-mapped, unmapped default 0); validated as transmissible (1 rejected, the display does not accept it); never influences matching |

**Store operations**: `create(rule)`, `update(rule)`, `delete(id)`, and two prefill helpers
(FR-004): `ruleFromContent(entry)` (target `CONTENT`, matcher `SUBSTRING`, pattern from the
entry's content) and `ruleFromPackage(entry)` (target `SOURCE_PACKAGE`, matcher `SUBSTRING`,
pattern = entry's source package) - exposed as `StateFlow<List<MatchRule>>`.

**Validity**: the editor performs a live syntax check when `matcher == REGEX` and refuses to
save a syntactically invalid pattern (inline error, contract C4). Defensively, if a stored
rule nonetheless fails to compile at evaluation time, it is flagged in the list and skipped
during evaluation (FR-007).

## Entity: RuleEvaluation (derived, never stored)

Per (entry, rule) result computed by the pure `NotificationRuleEvaluator`.

| Variant | Meaning |
|---------|---------|
| `SATISFIED` | pattern result equals the rule's expectation |
| `NOT_SATISFIED` | pattern result differs from the expectation |
| `INVALID` | rule pattern is a syntactically invalid regular expression; excluded from evaluation |

**Entry-level derivation**: `matched(entry) = any rule (valid) is SATISFIED for the entry`.
With zero (valid) rules, entries are shown without match status (spec US2 scenario 6).

## Store States & Transitions

```
NotificationHistoryStore
  empty(cap) --capture--> [entry] --capture--> [newer, ... older] ... --capture #101--> drop oldest
  reset (app restart) -> empty

NotificationRuleStore
  [] --ruleFromContent/ruleFromPackage (prefill)--> editor(prefilled) --save--> [rule]
  [rule] --edit--> updated (evaluation rederived within 1 s, SC-002)
  [rule] --delete--> removed (evaluations for it disappear from rows)
```

## Resend Transient State (per row, UI-level)

```
IDLE --user taps resend--> SENDING --transport ok--> SUCCESS (with time)
                               |--not connected--> FAILED("display not connected")
                               |--write/transfer error--> FAILED(reason)
FAILED --user taps resend--> SENDING ...        (retries allowed, US3 scenario 3)
```

- Only matched rows expose the resend action (spec US3).
- SENDING disables the row's resend button (no double-send).
- All transitions logged via `AppLogger` (constitution I); outcome also visible in the
  diagnostics log.

## Relationships

```
NotificationHistoryEntry 1 --- * RuleEvaluation * --- 1 MatchRule
WorkbenchActivity  --reads-->  NotificationHistoryStore, NotificationRuleStore
WorkbenchActivity  --writes--> (none of the above on resend; transient row state only)
SmacloNotificationListenerService --appends--> NotificationHistoryStore
TransferBus --provides--> BleTransport --used by--> listener (live) and WorkbenchActivity (resend)
```
