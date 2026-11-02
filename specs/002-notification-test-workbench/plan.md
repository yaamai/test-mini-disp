# Implementation Plan: Notification Test Workbench

**Branch**: `002-notification-test-workbench` | **Date**: 2026-10-17 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/002-notification-test-workbench/spec.md`

## Summary

Add an on-device notification test workbench: a screen that lists notifications captured during the current session (content, source package, time), evaluates user-defined rules (target × matcher × pattern × expectation) against every entry, marks entries matched when at least one rule is satisfied, and lets the tester manually resend a matched entry through the existing live-transfer path. Technically this is a single-Android-app addition: an in-process session history store (cap 100, `StateFlow`), a pure rule evaluator, a session rule store, a new `WorkbenchActivity`, and a small process-wide transport bus so both the existing listener and the workbench resend use one live BLE transport (closes a pre-existing wiring gap where `SmacloNotificationListenerService.setBleTransport` is never called).

## Technical Context

**Language/Version**: Kotlin 2.1.0 (JDK 17), Android Gradle Plugin 8.7.3

**Primary Dependencies**: AndroidX (AppCompat, ConstraintLayout, Lifecycle), Material Components, kotlinx-coroutines, Retrofit/OkHttp (existing, untouched); `NotificationListenerService` (existing). No new dependencies.

**Storage**: N/A for feature data - history and rules are session-scoped in memory (user decision); existing `AppSettings` SharedPreferences untouched

**Testing**: JUnit 4 unit tests (RED-first per constitution III) + instrumented tests (`androidTest`, in-process fakes per constitution IV); quality gates `testDebugUnitTest`, `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`, `ktlintCheck`

**Target Platform**: Android API 26+ (`applicationId com.example.smaclo`)

**Project Type**: mobile-app (single `:android:app` module in `apps/smaclo/android`)

**Performance Goals**: workbench opens with ≥10 entries within 2 s (SC-001); rule change reflected within 1 s (SC-002); resend outcome within 10 s when connected (SC-003); crash-free during 500-notification run (SC-004)

**Constraints**: fixed BLE notification protocol (unchanged, reuses `NotificationCommandEncoder` contract); history hard cap 100; no background work added (battery budget of 001/NFR-001 unaffected); constitution quality gates must pass

**Scale/Scope**: 2 new screens (workbench, rule editor - the editor became a full-screen Activity after field feedback, see tasks T027) + dialogs, ~7 new main-source files, ~4 new test files, small edits to `MainActivity`, `SmacloNotificationListenerService`, `SyncForegroundService`, `AndroidManifest`

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Gate | Status | Evidence in this plan |
|---|------|--------|------------------------|
| I | Observability (AppLogger + hex dumps, diagnostics log usable) | PASS | Resend outcome and rule errors logged via `AppLogger`; payload hex dump already emitted by the shared transfer path; workbench results also visible in diagnostics log |
| II | Single-Display scope | PASS | Feature targets the one paired display; no multi-display concepts |
| III | Test-First (RED before implementation, NON-NEGOTIABLE) | PASS | tasks.md will require unit tests (`NotificationHistoryStoreTest`, `NotificationRuleEvaluatorTest`, `NotificationRuleStoreTest`) and instrumented test to fail before implementation |
| IV | Integration & Contract Testing | PASS | Resend exercises the BLE write path -> instrumented `WorkbenchResendIntegrationTest` with in-process fake transport; no BLE contract changes (notification payload contract untouched) |
| V | Simplicity (YAGNI, no new deps) | PASS | Session-only stores (no DB/serialization layer), UI patterns mirrored from existing `LogActivity`/`MainActivity` dialogs, no third-party libraries |
| - | Protocol Fixed | PASS | Resend reuses existing `NotificationCommandEncoder` output; no new payloads |
| - | Quality gates | PASS | Full gate list scheduled in tasks (T phase 2) |
| - | FR changes <-> tasks.md same change | PASS | No 001 FR changes; 002 tasks.md created by `/speckit.tasks` in same change set as 002 spec/plan |

**Violations**: none - Complexity Tracking below stays empty.

### Post-Phase-1 Re-check (after design artifacts)

Re-evaluated against research/data-model/contracts: all gates still PASS. One cross-feature item surfaced: the pre-existing gap that `SmacloNotificationListenerService.setBleTransport` has no callers (live notifications queue into an orphaned `NotificationTransferService` instance). The plan closes it via the shared transport bus - this is a **bug fix of existing FR-002 wiring**, not an FR change, and requires no protocol or contract change. Test-first and instrumented coverage still apply to the resend path.

## Project Structure

### Documentation (this feature)

```text
specs/002-notification-test-workbench/
├── plan.md              # This file (/speckit.plan command output)
├── research.md          # Phase 0 output (/speckit.plan command)
├── data-model.md        # Phase 1 output (/speckit.plan command)
├── quickstart.md        # Phase 1 output (/speckit.plan command)
├── contracts/           # Phase 1 output (/speckit.plan command)
│   └── workbench-contracts.md
├── checklists/
│   └── requirements.md  # from /speckit.specify
└── tasks.md             # Phase 2 output (/speckit.tasks command - NOT created by /speckit.plan)
```

### Source Code (repository root)

```text
apps/smaclo/android/app/src/main/java/com/example/smaclo/
├── MainActivity.kt                         # EDIT: "Notification test" entry button
├── notification/                           # NEW package (002)
│   ├── NotificationHistoryEntry.kt         # session history entry
│   ├── NotificationHistoryStore.kt         # ring buffer cap 100 + StateFlow
│   ├── MatchRule.kt                        # rule model (target/matcher/pattern/expectation)
│   ├── NotificationRuleStore.kt            # session rule CRUD + StateFlow
│   ├── NotificationRuleEvaluator.kt        # pure match semantics incl. invalid-regex result
│   └── NotificationIconResolver.kt         # pure send-icon override (FR-010)
├── workbench/
│   ├── WorkbenchActivity.kt                # history list + status/empty states + resend actions
│   └── RuleEditActivity.kt                 # rule create/edit screen + prefill-from-entry (T027)
├── service/
│   ├── TransferBus.kt                      # NEW: process-wide live BleTransport holder
│   ├── SmacloNotificationListenerService.kt # EDIT: record to history store + read TransferBus
│   ├── SyncForegroundService.kt            # EDIT: publish transport to TransferBus
│   └── NotificationTransferService.kt      # EDIT: add no-queue transferNow for resend (live queue behavior unchanged)
├── ble/NotificationCommandEncoder.kt       # UNCHANGED (fixed protocol)
res/
├── layout/activity_workbench.xml           # NEW
├── layout/item_workbench_notification.xml  # NEW (row: title/body, package, time, badges, actions)
├── layout/item_workbench_rule.xml          # NEW (rule list row: summary, invalid flag, edit/delete)
├── layout/activity_rule_edit.xml           # NEW (target/matcher/pattern/expectation, prefill)
└── layout/activity_main.xml                # EDIT: entry button next to "View Logs"
AndroidManifest.xml                         # EDIT: register WorkbenchActivity + RuleEditActivity

apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/
├── NotificationHistoryStoreTest.kt         # NEW (RED first)
├── NotificationRuleEvaluatorTest.kt        # NEW (RED first)
└── NotificationRuleStoreTest.kt            # NEW (RED first)

apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/
└── WorkbenchResendIntegrationTest.kt       # NEW (RED first; fake transport)
```

**Structure Decision**: keep the single existing `:android:app` module (001 convention). New code is grouped in `notification/` (domain + stores, pure/Android-minimal for unit testing) and `workbench/` (UI); the transport bus lives in `service/` next to its publishers. UI follows the existing `LogActivity` entry pattern and `MainActivity` dialog patterns; list rows use `RecyclerView` (already on the classpath via Material). No new Gradle dependencies.

## Complexity Tracking

> **Fill ONLY if Constitution Check has violations that must be justified**

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| (none) | - | - |
