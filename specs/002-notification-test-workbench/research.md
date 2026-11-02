# Phase 0 Research: Notification Test Workbench

**Date**: 2026-10-17 | **Plan**: [plan.md](./plan.md)

All items below were resolved from code inspection of the existing app (001) and the
clarified scope decisions of the spec. No NEEDS CLARIFICATION remains in the Technical Context.

---

## R1. How the workbench resend (and the live path) gets a BLE transport

**Decision**: Introduce `service/TransferBus.kt` - a tiny process-wide holder for the current
`NotificationTransferService.BleTransport` (plus the `isConnected` view it already carries).
Publishers: `SyncForegroundService` after a successful connect (and on its own teardown with
self-matching clear), `MainActivity` after its UI-session connect (self-matching clear in
`onDestroy`). Readers: `SmacloNotificationListenerService` (live path) and
`WorkbenchActivity` resend. Publish-on-connect only; a stale transport fails writes, which the
existing transfer path already converts to queue/retry and the workbench converts to a visible
failure (contract in `contracts/workbench-contracts.md`).

**Rationale**: Code inspection found a **pre-existing gap**: `SmacloNotificationListenerService.setBleTransport`
has zero callers, and the listener holds its own `NotificationTransferService` instance while
`SyncForegroundService` drains a different instance - so live notifications currently queue into
an orphaned queue and never reach BLE. `MainActivity`, `SyncForegroundService` each already own
a separate `BleManager`, so "one manager per owner" is the established pattern; the bus only
routes to a transport, it does not own connection lifecycle.

**Alternatives considered**:
- *Third `BleManager` inside `WorkbenchActivity`*: rejected - duplicate GATT connections to the
  same device, connect/disconnect churn on every resend, and it would NOT fix the orphaned
  listener queue (the live path would still be untestable for comparison).
- *Bind to `SyncForegroundService` from the activity*: rejected - service binding ceremony,
  lifecycle plumbing, and still needs the listener fixed separately.
- *Shared singleton `BleManager` refactor*: rejected as a larger 001 refactor (touches every
  call site) that exceeds YAGNI for this feature; revisit only if dual managers misbehave in
  field validation.

## R2. History and rule storage scope

**Decision**: Both history and rules are **session-scoped in memory**. History: singleton
`object NotificationHistoryStore` - copy-on-write `StateFlow<List<NotificationHistoryEntry>>`,
append-on-capture, cap 100 (oldest dropped), newest-first ordering, single process. Rules:
`object NotificationRuleStore` with the same `StateFlow` pattern and CRUD + prefill helper.

**Rationale**: User chose session memory for history; extending the same scope to rules keeps
the feature consistent and removes any storage contract, schema, or migration story
(constitution V, YAGNI). A tester recreates a handful of rules in seconds; the 24-hour soak
(T059) and the 500-notification run (T067) happen without restarting the app.

**Alternatives considered**:
- *Persist rules via SharedPreferences + org.json*: rejected as premature (no user request;
  serialization contract + tests for zero demonstrated need). Trivial to add later without
  changing the store's public interface.
- *Room/database for history*: rejected - violates Simplicity, conflicts with the explicit
  session-scope decision.

## R3. When rules are evaluated

**Decision**: Derived evaluation - `NotificationRuleEvaluator` is a pure function
`(entry, rule) -> RuleEvaluation` (satisfied / not satisfied / invalid), and the workbench
combines the two `StateFlow`s (history, rules) to recompute all evaluations on any change.
Evaluations are not stored.

**Rationale**: With ≤100 entries and a handful of rules the whole recompute is trivially inside
the 1-second requirement (SC-002); derived state cannot go stale or desynchronize from its
inputs; the pure evaluator is directly unit-testable (RED-first).

**Alternatives considered**:
- *Persist evaluations alongside entries*: rejected - stale on rule edit, duplicated state.
- *Evaluate lazily inside list `onBindViewHolder`*: rejected - scatters match semantics into UI
  code, harder to test, and per-row visible/invisible inconsistencies.

## R4. Resend mechanics

**Decision**: Resend calls a **no-queue variant** of the transfer path
(`transferNow(entry, transport)` or equivalent `queueOnFailure=false`, added to
`NotificationTransferService`) with the `TransferBus` transport; the workbench reports the
outcome per contract C3. The existing `transferNotification` cannot be reused as-is: it queues
on BOTH the not-connected branch and the write-exception branch (verified in code), which would
violate C3's no-queue guarantee and could deliver an unexpected duplicate later when the
foreground service drains the queue - so the live path's queueing behavior itself stays
untouched. Outcome (success or failure reason) is shown on the row via a per-row transient
status and logged with `AppLogger` (payload hex dump already emitted inside the transfer path).
Resend does not create a new history entry (spec assumption).

**Rationale**: Reuses the exact live path's encoder and logging, so a successful resend is
meaningful evidence for T058/T067. Spec FR-008 requires a clear error instead of silent
queueing when disconnected - the transport's `isConnected` is checked first for the fast path,
and the no-queue variant covers the race window after that check. BleManager's write timeout
is 5 s (connection timeout 10 s), so the 10 s outcome budget (SC-003) holds.

**Alternatives considered**:
- *Queue for later drain (mirror live path)*: rejected by spec (no silent queueing for resend).
- *Direct `BleManager.writeData` of an ad-hoc payload*: rejected - bypasses the transfer path
  (loses hex logging/retry) and risks protocol drift from the fixed contract.

## R5. Workbench UI pattern

**Decision**: One `WorkbenchActivity` (registered like `LogActivity`, entry button in
`activity_main.xml` beside "View Logs") with a `RecyclerView` of notification rows
(`item_workbench_notification.xml`) and a rules dialog showing `item_workbench_rule.xml` rows;
`RuleEditActivity.kt` provides create/edit with prefill-from-entry (FR-004) - originally a
dialog, upgraded to a full-screen Activity after field feedback (soft keyboard covered the
dialog, tasks T027). Empty states:
no notification access -> guidance with the system notification-access settings intent;
no history / no rules -> simple empty messages.

**Rationale**: Mirrors existing UI idioms (`LogActivity` entry pattern, `MainActivity`
`AlertDialog` dialog pattern); `RecyclerView` is already on the classpath via Material - no
new dependency; one screen matches the spec's single "workbench" surface.

**Alternatives considered**:
- *Separate rules Activity*: rejected for the rules surface - the spec says rules are managed
  "from within the workbench" (the list stays a dialog on the workbench; only the editor form
  became a lightweight full-screen Activity per field feedback).
- *Tabs* / *Compose*: rejected - no Compose in this project; tabs are overkill for two lists.

## R6. Capture point and exclusions

**Decision**: Record into `NotificationHistoryStore` from inside
`SmacloNotificationListenerService.onNotificationPosted`, immediately after the existing
exclusion filters (ongoing, own package) and `extractNotificationSummary` - i.e. exactly the
notifications that enter the transfer pipeline, before the transport branch.

**Rationale**: Guarantees spec invariant "history and transfer pipeline always agree"
(edge case list) with zero duplicated filtering logic; works even when no transport is
published (history must not depend on BLE).

**Alternatives considered**:
- *Capture from the transfer path (transferNotification)*: rejected - skips queued-when-
  disconnected notifications from history and couples history to transport availability.

## R7. Match semantics details

**Decision**: Implement exactly the spec semantics: target (content = title + body as stored,
source package), matcher (regular expression via `java.util.regex.Pattern` / case-sensitive
substring `contains`), expectation (must match / must not match). `PatternSyntaxException`
maps to `RuleEvaluation.invalid`; invalid rules are excluded from evaluation and flagged in the
rule list (FR-007). "Matched" entry flag = OR over satisfied evaluations (spec FR-005).
Patterns are evaluated against the history entry fields verbatim; empty pattern -> rule cannot
be saved (editor validation).

**Rationale**: Full truth table is pinned in `contracts/workbench-contracts.md` so unit tests,
UI and docs cannot diverge.

**Alternatives considered**:
- *Case-insensitive default / wildcard matcher*: rejected - not requested; regular expression
  already covers case-insensitivity for testers who want it (`(?i)`).
- *Multiple patterns per rule*: rejected - YAGNI; testers chain rules instead.

## R8. Notification-access guidance

**Decision**: When the listener is not enabled (settings `ACTION_NOTIFICATION_LISTENER_SETTINGS`
available and listener disabled), the workbench shows guidance with a button opening that
settings screen (FR-009). Detection: `NotificationManagerCompat.getEnabledListenerPackages`
contains own package.

**Rationale**: Standard Android pattern, no new permission (access already required by FR-002
of 001), keeps the screen honest instead of showing a misleading empty list.

**Alternatives considered**: *Assume granted silently*: rejected by FR-009.

## R9. Performance & threading

**Decision**: Stores mutate under a single lock with copy-on-write lists exposed as
`StateFlow` (reads are lock-free); evaluation happens on the collector's context in the
activity's `lifecycleScope` (main thread - workload is trivial at cap 100). Resend runs in
`lifecycleScope` on `Dispatchers.IO` (same pattern as existing transfer calls).

**Rationale**: Matches existing coroutine patterns (`MainActivity`, `SyncAlarmReceiver`);
satisfies SC-001 (2 s) and SC-002 (1 s) with wide margin; no threads introduced.

## R10. Test strategy mapping (constitution III/IV)

**Decision**:
- Unit (RED first): `NotificationHistoryStoreTest` (cap, order, exclusions at store level,
  thread-safe append), `NotificationRuleEvaluatorTest` (full truth table incl. invalid regex),
  `NotificationRuleStoreTest` (CRUD, prefill, StateFlow updates).
- Instrumented (RED first): `WorkbenchResendIntegrationTest` (fake transport: matched entry
  resend writes one payload ≤10 s; disconnected -> visible failure, nothing queued; payload
  equals the entry's transfer bytes - contract link).
- UI/UX verification is manual via `quickstart.md` Tests 1-4 (field validation).

**Rationale**: Extract from feature spec: the resend path crosses the BLE boundary, so
constitution IV mandates instrumented coverage; evaluator/store logic stays in fast unit tests.

---

**Phase 0 status**: all unknowns resolved; no NEEDS CLARIFICATION in Technical Context.
Proceed to Phase 1 (data-model, contracts, quickstart).
