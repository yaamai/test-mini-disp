# Tasks: Notification Test Workbench

**Input**: Design documents from `/specs/002-notification-test-workbench/`
(plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md)

**Prerequisites**: plan.md (required), spec.md (required for user stories), research.md, data-model.md, contracts/

**Tests**: REQUIRED by constitution Principle III (Test-First, NON-NEGOTIABLE) - unit tests and the instrumented resend test are written FIRST and MUST fail before their implementation tasks.

**Organization**: Tasks are grouped by user story to enable independent implementation and testing of each story.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: Which user story this task belongs to (e.g., US1, US2, US3)
- Include exact file paths in descriptions

## Path Conventions

- **Mobile (existing single module)**: paths as in plan.md under `apps/smaclo/android/app/src/{main,test,androidTest}/`
- All paths below are repository-root-relative

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Shared screen chrome resources used by the workbench

- [X] T001 [P] Add shared workbench strings to `apps/smaclo/android/app/src/main/res/values/strings.xml`: workbench title ("Notification test"), notification-access guidance text + action label (FR-009, contract C5), generic empty-state messages ("no notifications captured this session", "no rules defined"), and generic action labels used across stories

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Process-wide transport sharing (research R1) - blocks US3 resend AND closes the pre-existing 001 live-notification wiring gap (`SmacloNotificationListenerService.setBleTransport` has no callers)

**⚠️ CRITICAL**: No resend work (US3) can begin until this phase is complete; US1/US2 may proceed in parallel with it because they do not depend on BLE transport (contract C5)

- [X] T002 [P] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/TransferBus.kt` per research R1: process-wide holder of the current `NotificationTransferService.BleTransport` exposing `publish(transport)`, `clear(transport)` (clear only when the published instance matches - self-matching clear), and a nullable `transport` read; publish-on-connect only, no lifecycle ownership
- [X] T003 Publish to `TransferBus` from both transport owners: in `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SyncForegroundService.kt` call `publish` after successful connect in `connectToDisplay()` and self-matching `clear` in teardown; in `apps/smaclo/android/app/src/main/java/com/example/smaclo/MainActivity.kt` call `publish` at its two connect sites - device selection and `performSync()` (startup / Sync Now) - and self-matching `clear` in `onDestroy()` (depends T002; **corrected by 008 FR-037**: publish/clear now happen only inside `ConnectionManager` on status transitions - the activity and service no longer publish themselves, their connect/teardown sites are gone, and `BleManager` has no internal auto-reconnect)
- [X] T004 Fix the live notification path per research R1 in `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SmacloNotificationListenerService.kt`: replace the never-set private `bleTransport` field (and dead `setBleTransport`) with a read of `TransferBus.transport` at capture time, keeping the existing queue fallback when no transport is published; log which path was taken via `AppLogger` (constitution I) (depends T002, T003)

**Checkpoint**: Live notification transfer of 001 is now wired; transport available to all readers

---

## Phase 3: User Story 1 - Notification History (Priority: P1)

**Goal**: The workbench lists notifications captured during the current session (content, source package, capture time), newest first, cap 100, with notification-access guidance and empty states - no rules, no BLE required.

**Independent Test**: quickstart.md Test 1 - grant notification access, trigger ≥10 notifications from different apps, open the workbench and verify all entries newest first with content/package/time within 2 s (SC-001), exclusions match the transfer pipeline (contract C2).

### Tests for User Story 1 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T005 [P] [US1] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/NotificationHistoryStoreTest.kt` asserting: append surfaces a new `StateFlow` list; capacity exactly **100 entries; appending entry 101 drops the oldest**; UI order **newest first**; repeated appends never mutate previously emitted lists (copy-on-write); store-level exclusion of entries the pipeline never captures is documented by only accepting complete `NotificationHistoryEntry` values (validation via `NotificationHistoryEntry` init rules)

### Implementation for User Story 1

- [X] T006 [P] [US1] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/NotificationHistoryEntry.kt` per data-model.md: `id` UUID, `title` (truncated to display transfer limit, max 50 chars), `body` (max 200 chars), `sourcePackage` required non-null, `capturedAt` Instant; enforce constraints in `init` like the existing `NotificationSummary`
- [X] T007 [US1] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/NotificationHistoryStore.kt`: singleton with single-lock copy-on-write `StateFlow<List<NotificationHistoryEntry>>`, `capture(entry)` enforcing **capacity 100 dropping oldest**, newest-first exposure, no persistence (research R2) (depends T005, T006)
- [X] T008 [US1] Record history from the capture point in `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/SmacloNotificationListenerService.kt`: inside `onNotificationPosted` immediately after the existing exclusion filters and `extractNotificationSummary` (i.e. exactly the notifications entering the transfer pipeline, before the transport branch - research R6, contract C2), append to `NotificationHistoryStore`; must work with no transport published (depends T006, T007; execute AFTER T004 since both edit this file)
- [X] T009 [P] [US1] Create layouts `apps/smaclo/android/app/src/main/res/layout/activity_workbench.xml` (list container + empty/guidance states) and `apps/smaclo/android/app/src/main/res/layout/item_workbench_notification.xml` (content, source package, capture time rows; placeholders for match badges and resend added by US2/US3), plus any US1-only strings in `res/values/strings.xml` (depends T001 for shared strings)
- [X] T010 [US1] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/workbench/WorkbenchActivity.kt`: RecyclerView list bound to `NotificationHistoryStore` (recompose on StateFlow), empty-state message (contract C5), notification-access guidance state using `NotificationManagerCompat.getEnabledListenerPackages` + `ACTION_NOTIFICATION_LISTENER_SETTINGS` button (FR-009, research R8); register the activity in `apps/smaclo/android/app/src/main/AndroidManifest.xml` (label from T001) (depends T007, T009)
- [X] T011 [US1] Add the "Notification test" entry button to `apps/smaclo/android/app/src/main/res/layout/activity_main.xml` (beside "View Logs" pattern) and wire it in `apps/smaclo/android/app/src/main/java/com/example/smaclo/MainActivity.kt` to start `WorkbenchActivity` (watch detekt TooManyFunctions threshold 19/20 - keep handler as a one-line listener) (depends T010)

**Checkpoint**: US1 independently testable via quickstart Test 1 (MVP of this feature)

---

## Phase 4: User Story 2 - Rules and Match Status (Priority: P2)

**Goal**: Rules (target × matcher × pattern × expectation) are created/edited/deleted with prefill-from-entry; every history row shows per-rule results and a matched flag (≥1 satisfied), updated within 1 s of any rule change (SC-002).

**Independent Test**: quickstart.md Test 2 - create `CONTENT/SUBSTRING/SMACLO/MUST_MATCH`, trigger one matching and one non-matching notification, verify satisfied/matched vs not-satisfied; edit expectation to `MUST_NOT_MATCH` and see all rows flip within 1 s; invalid regex rejected at save (contracts C1/C4).

### Tests for User Story 2 ⚠️

> **NOTE: Write these tests FIRST, ensure they FAIL before implementation**

- [X] T012 [P] [US2] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/NotificationRuleEvaluatorTest.kt` asserting the FULL truth table of contracts C1: `SUBSTRING` case-sensitive contains; `REGEX` via `matcher.find()` (pattern found anywhere); `MUST_MATCH`/`MUST_NOT_MATCH` satisfaction matrix; `CONTENT` target value = `title + " " + body`; `SOURCE_PACKAGE` target; invalid regex -> `INVALID` (never throws); evaluation of missing/empty fields never crashes
- [X] T013 [P] [US2] Write unit test `apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/NotificationRuleStoreTest.kt` asserting: create/edit/delete emits new lists on `StateFlow`; the two prefill helpers of FR-004 - `ruleFromContent(entry)` yields `target=CONTENT, matcher=SUBSTRING` with pattern from the entry content, `ruleFromPackage(entry)` yields `target=SOURCE_PACKAGE, matcher=SUBSTRING` with pattern = the entry's source package, both defaulting to `MUST_MATCH`; id preserved on edit; trim + reject empty pattern (pattern required, trimmed, non-empty); reject pattern longer than 200 chars

### Implementation for User Story 2

- [X] T014 [P] [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/MatchRule.kt` per data-model.md: `id` UUID, `target` enum `CONTENT | SOURCE_PACKAGE`, `matcher` enum `REGEX | SUBSTRING`, `pattern` String (**required, trimmed, non-empty; max 200 chars**), `expectation` enum `MUST_MATCH | MUST_NOT_MATCH`; no separate name field (identity = target + pattern)
- [X] T015 [US2] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/NotificationRuleEvaluator.kt` as a pure function `(entry, rule) -> RuleEvaluation` implementing contracts C1 exactly, mapping `PatternSyntaxException` to `INVALID` (FR-007) (depends T012, T014)
- [X] T016 [US2] Implement `apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/NotificationRuleStore.kt`: singleton `StateFlow<List<MatchRule>>` with `create/update/delete` plus the two prefill helpers `ruleFromContent(entry)` / `ruleFromPackage(entry)` (FR-004, contracts C4) and the same validation constraints as T014 (research R2 - session scope, no persistence) (depends T013, T014)
- [X] T017 [P] [US2] Create rule UI layouts `apps/smaclo/android/app/src/main/res/layout/dialog_rule_edit.xml` (target, matcher, pattern with live validity check, expectation controls) and `apps/smaclo/android/app/src/main/res/layout/item_workbench_rule.xml` (rule summary = target + pattern, invalid flag, edit/delete actions) plus US2 strings incl. validation error messages per contracts C4 (depends T001)
- [X] T018 [US2] Create `apps/smaclo/android/app/src/main/java/com/example/smaclo/workbench/RuleEditorDialog.kt` implementing contracts C4: create/edit modes, the two prefill actions from an entry (FR-004: from-content / from-package, expectation default `MUST_MATCH`), save rejection with inline error for empty/whitespace pattern, pattern > 200 chars, and syntactically invalid `REGEX`; delete confirmation from the rules list (depends T014, T016, T017)
- [X] T019 [US2] Wire rules + match status into `apps/smaclo/android/app/src/main/java/com/example/smaclo/workbench/WorkbenchActivity.kt` and `apps/smaclo/android/app/src/main/res/layout/item_workbench_notification.xml`: rules management entry (list/edit/delete via `RuleEditorDialog`), row actions for the two prefill options ("from content" / "from package" - FR-004), per-row rule badges and matched flag derived by combining `NotificationHistoryStore` + `NotificationRuleStore` flows through `NotificationRuleEvaluator` (derived, never stored - research R3), zero-rule rows show no match status (C1), rule change reflected on all visible rows ≤ 1 s (SC-002); matched rows prepared for the US3 resend action (depends T015, T016, T018, and US1's T010)

**Checkpoint**: US2 independently testable via quickstart Test 2

---

## Phase 5: User Story 3 - Resend Matched Notifications (Priority: P3)

**Goal**: Matched rows expose a resend button that transmits the entry through the live-transfer path with outcome reporting per contracts C3 (≤10 s connected; explicit "display not connected" failure, never queued).

**Independent Test**: quickstart.md Test 3 - connected display: resend succeeds within 10 s (SC-003) and payload equals standard transfer bytes; disconnected: immediate visible failure, nothing queued; failed attempt allows retry.

### Tests for User Story 3 ⚠️

> **NOTE: Write this test FIRST, ensure it FAILS before implementation**

- [X] T020 [P] [US3] Write instrumented test `apps/smaclo/android/app/src/androidTest/java/com/example/smaclo/workbench/WorkbenchResendIntegrationTest.kt` (in-process fake transport, per plan test strategy / constitution IV) asserting: resend of a matched entry issues exactly one transfer write whose bytes equal `NotificationCommandEncoder` output for that entry, outcome reported success within 10 s (SC-003, contract C3); with no transport published -> visible "display not connected" failure, **nothing queued**, no crash; with a transport whose write throws -> visible failure, **nothing queued** (no-queue guarantee, C3); after failure the resend can be attempted again (row state machine); unmatched rows expose no resend action

### Implementation for User Story 3

- [X] T021 [US3] Implement resend in `apps/smaclo/android/app/src/main/java/com/example/smaclo/workbench/WorkbenchActivity.kt` **plus the no-queue transfer variant in `apps/smaclo/android/app/src/main/java/com/example/smaclo/service/NotificationTransferService.kt`**: first add `transferNow(summary, transport)` (or an equivalent `queueOnFailure=false` mode) that reuses the same encoder/logging as `transferNotification` but never queues - the existing queue-on-failure behavior must remain unchanged for the live path; then per-row transient state machine `IDLE -> SENDING -> SUCCESS | FAILED(reason)` (data-model.md), button disabled while `SENDING`, matched-rows-only visibility, fast-path check `TransferBus.transport?.isConnected` for the immediate "display not connected" failure, else `transferNow` on `Dispatchers.IO` with outcome ≤10 s (write timeout is 5 s, connection timeout 10 s - verified in BleManager); log every attempt via `AppLogger` (constitution I); no history mutation (depends T002-T004 foundational, T020, and US2's T019)
- [X] T022 [P] [US3] Finish the resend control in `apps/smaclo/android/app/src/main/res/layout/item_workbench_notification.xml` (resend button + inline outcome text) and add US3 strings (send action, sending, success, "display not connected", failure reason format) to `apps/smaclo/android/app/src/main/res/values/strings.xml` (depends T009 layout, T001)

**Checkpoint**: US3 independently testable via quickstart Test 3

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Documentation, quality gates, and hardware validation handoff

- [X] T023 [P] Document the workbench architecture in `apps/smaclo/README.md`: new `notification/` + `workbench/` packages, `TransferBus` (R1) and its role in the 001 live path fix, session-scope storage note; keep the notification payload section unchanged (protocol untouched)
- [X] T024 Run all quality gates (`:android:app:testDebugUnitTest`, `:android:app:compileDebugAndroidTestKotlin`, `:android:app:lintDebug`, `:android:app:detekt`, `:android:app:ktlintCheck`, `:android:app:assembleDebug` from `apps/smaclo`) and fix all reported issues (constitution Development Workflow)
- [ ] T025 [Hardware] Execute quickstart.md Tests 1-4 on a real device and record outcomes in `specs/001-ble-display-sync/validation-results.md` (shared validation ledger; Test 4 pairs with 001's T059/T067 runs)

---

## Dependency Graph

### Story Completion Order

```
Phase 1 Setup (T001)
      |
      v
Phase 2 Foundational (T002 -> T003 -> T004)   <-- blocks US3; fixes 001 live path
      |
      +---------------------------+
      |                           |
      v                           v
Phase 3 US1 (T005 -> T006/T007    (US1 does not depend on Phase 2,
          -> T008 -> T009         except T008 must run after T004
          -> T010 -> T011)        because both edit the listener file)
      |
      v
Phase 4 US2 (T012/T013 -> T014 -> T015/T016
             -> T017 -> T018 -> T019)
      |
      v
Phase 5 US3 (T020 -> T021; T022 parallel)
      |
      v
Phase 6 Polish (T023, T024) -> Hardware validation gate (T025)
```

### Within-Story Chains

- **US1**: T005 (test) → T006 → T007 → T008 → T009 → T010 → T011
- **US2**: T012/T013 (tests) → T014 → T015 → T016 → T017 → T018 → T019
- **US3**: T020 (test) → T021; T022 parallel with T021 after T009
- **Foundational**: T002 → T003 → T004

### Blocking Task Reference

| Task | Blocks |
|------|--------|
| T002 `TransferBus.kt` | T003, T004, T021 |
| T004 listener transport read | T008 (same file - run sequentially) |
| T007 `NotificationHistoryStore.kt` | T008, T010, T019 |
| T010 `WorkbenchActivity.kt` | T011, T019, T021 |
| T016 `NotificationRuleStore.kt` | T018, T019 |
| T019 match wiring | T021 (matched-row precondition) |

### Parallel Opportunities

- T001 (setup) with nothing else required first
- T002 alone; then T003; then T004 (sequential chain)
- US1: T005 first (RED); after T005, T006 ∥ T009 (different files); T007 after T006; T010 after T007+T009; T011 after T010
- US2: T012 ∥ T013 first (RED); after T014, T015 ∥ T016 ∥ T017 (different files); T018 after T016+T017; T019 last
- US3: T020 first (RED); T021 ∥ T022 after T020/T009
- US1 ∥ Phase 2 (T005-T007, T009 are transport-independent), EXCEPT T008 must follow T004
- T023 can run anytime after T004 (docs, different files)

---

## Parallel Example: User Story 1

```bash
# Launch first (RED, must fail):
Task: "Write unit test apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/NotificationHistoryStoreTest.kt"

# After RED, launch in parallel (different files):
Task: "Create apps/smaclo/android/app/src/main/java/com/example/smaclo/notification/NotificationHistoryEntry.kt"
Task: "Create res/layout/activity_workbench.xml + item_workbench_notification.xml + US1 strings"

# Then sequential:
Task: "Implement NotificationHistoryStore.kt"
Task: "Hook listener capture + create WorkbenchActivity.kt + manifest"
Task: "Add entry button in activity_main.xml / MainActivity.kt"
```

## Parallel Example: User Story 2

```bash
# Launch first (RED, must fail):
Task: "Write NotificationRuleEvaluatorTest.kt (full C1 truth table)"
Task: "Write NotificationRuleStoreTest.kt (CRUD + prefill + validation)"

# Then parallel (different files):
Task: "Create MatchRule.kt"
Task: "Create dialog_rule_edit.xml + item_workbench_rule.xml + US2 strings"

# Then sequential:
Task: "Implement NotificationRuleEvaluator.kt"
Task: "Implement NotificationRuleStore.kt"
Task: "Create RuleEditorDialog.kt"
Task: "Wire badges/matched flag into WorkbenchActivity.kt"
```

---

## Implementation Strategy

1. **MVP first (US1)**: Phase 1 + Phase 2 + Phase 3 deliver an independently testable history viewer (quickstart Test 1) - and with Phase 2 included, fix 001's live notification path so T058 Test 2 becomes meaningful.
2. **Increment US2**: rules + match status (quickstart Test 2) builds directly on US1's store/screen.
3. **Increment US3**: resend on matched rows (quickstart Test 3), covered by the instrumented test.
4. **Polish + hardware gate**: T024 gates, then T025 field validation (pairs with 001's soak/stress runs).

**Checkpoints**: after each story phase, run `:android:app:testDebugUnitTest` before moving on; full gates at T024.

---

## Post-Validation Field Feedback (device round 1)

Fixes from the first hardware validation round (002 Test 1-3 exercised; T025 still
pending). T026-T030 are done; re-verify on device.

- [X] T026 [US3] Fix `apps/smaclo/android/app/src/main/java/com/example/smaclo/BleManager.kt` write path (field report: `BLE write timeout` logged constantly): complete the pending write continuation from `onCharacteristicWrite` (success and failure status) instead of relying on the 5 s timeout only, and serialize writes through a `Mutex` so concurrent transfers (notification / time / weather) cannot overwrite each other's single pending continuation (one outstanding GATT write per connection). Without this every write ended in a spurious timeout exception after the payload had already been delivered, and parallel writers could hang.
- [X] T027 [US2] Replace the rule editor dialog with a full-screen `apps/smaclo/android/app/src/main/java/com/example/smaclo/workbench/RuleEditActivity.kt` + `apps/smaclo/android/app/src/main/res/layout/activity_rule_edit.xml` (field report: the dialog was unusable with the soft keyboard): same contract C4 semantics (create/edit, FR-004 prefill via intent extras, live inline validation, delete confirmation, nothing persisted until save), registered in `AndroidManifest.xml` with `windowSoftInputMode="adjustResize"`; remove `RuleEditorDialog.kt` and `dialog_rule_edit.xml`.
- [X] T028 [US2] Add a visible **Add rule** action to every history row (`btn_row_rule` in `item_workbench_notification.xml`) opening the FR-004 prefill menu (from-content / from-package; previously reachable only via long-press).
- [X] T029 [US1] Split the row display into separate title and body lines (`tv_row_title` / `tv_row_body` in `item_workbench_notification.xml`); contract C5/FR-002 data unchanged - `content` remains the stored and matched value.
- [X] T030 Opt `Theme.Smaclo` out of Android 15 edge-to-edge enforcement (`android:windowOptOutEdgeToEdgeEnforcement`, API 35+, `tools:targetApi`) so content stays clear of the status bar/camera cutout (field report: status bar overlapped the toolbar; `targetSdk 35` forces edge-to-edge).
- [X] T031 [Delivered by 003 FR-018] Add a bottom navigation bar ("buttons navigation") to the app shell (field feedback round 2: "a bottom nav would be nice" - deferred then; implemented by 003 tasks T015 as shared Home / Notifications / Logs destinations with the standalone entry buttons removed).

---

## Post-Validation Field Feedback (device round 2, part 2: send-icon override)

- [X] T032 [US2/US3] Specify FR-010 (send-icon override): `spec.md` FR-010 + MatchRule entity note, `data-model.md` `MatchRule.icon` row, contract C4 fields/rows (icon selector, prefill defaults to Auto, C6 note) - parity with the existing-time changes rule (constitution IV).
- [X] T033 [Test-First] RED tests for FR-010: new `apps/smaclo/android/app/src/test/java/com/example/smaclo/notification/NotificationIconResolverTest.kt` (8 cases: fallback, satisfied-with-icon, unsatisfied skip, list-order precedence, auto-icon skip, MUST_NOT_MATCH satisfaction), `NotificationRuleStoreTest` +5 (store/reject/prefill/update icon), `NotificationCommandEncoderContractTest` +3 (summary icon overrides package mapping, auto mapping, out-of-range icon rejected) - compiled and failed before implementation.
- [X] T034 [US2/US3] Implement FR-010: `MatchRule.icon` (nullable 0-8, validated against the protocol icon table), `NotificationRuleStore.create(icon)` (default null), pure `notification/NotificationIconResolver.kt`, `NotificationSummary.icon` (nullable 0-8) with `create(..., icon)` (see also 001 T074), `NotificationCommandEncoder.encode(summary)` honoring `summary.icon ?: package mapping`, live path `SmacloNotificationListenerService` resolves the icon after capture and transfers/queues the icon-bearing summary, resend path `WorkbenchActivity` resolves it before `transferNow`.
- [X] T035 [US2] Rule editor UI: "Send icon" spinner (`sp_icon` in `activity_rule_edit.xml`, `workbench_rule_icon_choices` array: Auto + Instagram/Whatsapp/X/Facebook/WeChat/iMessage/Viber/LINE) in `RuleEditActivity` - read/written via intent extras, save persists the selection, edit mode restores it.

### Round 2, part 3: icon 1 ("invalid") is not transmissible - sent-icon fixes

- [X] T036 [US2] Field feedback round 2: the display rejects icon 1, so remove it everywhere selectable (default stays Instagram 0): spinner array drops "Invalid / unmapped" (label/icon misalignment fixed too: Whatsapp restored at position 2), `RuleEditActivity` maps positions through `NotificationIconMapper.SENDABLE_ICONS` (`positionForIcon`/`iconAtPosition`, intent extras validated with `isValidIcon`), `MatchRule`/`NotificationSummary` validation rejects 1, spec FR-010 + MatchRule entity, `data-model.md`, and contract C4/C6 rows updated to "0 or 2-8". Wire/encoder/validator/mapper side = 001 T075.
