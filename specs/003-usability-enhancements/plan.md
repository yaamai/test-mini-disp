# Implementation Plan: Usability Enhancements (Round 3)

**Branch**: `003-usability-enhancements` | **Date**: 2026-10-17 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/003-usability-enhancements/spec.md`

## Summary

Field-feedback round 3 in five work slices: (1) rule-driven transfer - a strict gate (transfer only when a rule is satisfied), SharedPreferences+Gson rule persistence, and per-rule format templates with regex capture groups and notification placeholders; (2) connection control - a Disconnect button that releases every GATT instance the app holds and suspends auto-connect until an explicit user reconnect; (3) small usability wins - log line tap to clipboard and a shared bottom navigation bar (Home / Notifications / Logs) replacing the stacked main-screen buttons; (4) weather transparency - render the last transmitted weather payload (decoded + hex) and the rounded OpenWeatherMap coordinates on the weather card; (5) location obfuscation - round fixes to 2 decimals before the OWM query. All decision points were confirmed with the user before this plan (strict gate, decode+hex display, 2-decimal rounding, 3-tab bar, SharedPreferences+JSON).

## Technical Context

**Language/Version**: Kotlin 2.1.0 (JDK 17), Android Gradle Plugin 8.7.3

**Primary Dependencies**: existing set (AndroidX, Material, coroutines, Retrofit/OkHttp + transitive Gson) plus an **explicit `com.google.code.gson:gson` declaration** (already on the classpath via `converter-gson`); no other new dependencies (constitution V)

**Storage**: rules move from session memory to SharedPreferences JSON (`smaclo_settings`-style prefs file, keyed `rules_json`); history stays session-scoped; `AppSettings` gains `auto_connect_suspended`

**Testing**: JUnit 4, RED-first per constitution III on every pure component (`NotificationTransferGate`, `RulePersistence`, `NotificationRuleFormatter`, `LocationObfuscator`, `WeatherPayloadFormatter`, `AutoConnectPolicy`); quality gates `testDebugUnitTest`, `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`, `ktlintCheck`, `assembleDebug`

**Target Platform**: Android API 26+ (`applicationId com.example.smaclo`)

**Project Type**: mobile-app (single `:android:app` module)

**Performance Goals**: no measurable regressions; transfer gate evaluated per notification with the existing rule list (tiny), JSON I/O on mutations only; SC-005..SC-009 in spec

**Constraints**: BLE protocol unchanged (contract untouched); Android edge-to-edge opt-out theme already set app-wide; disconnect must not kill the alarm rescheduling loop (jobs skip but reschedule); detekt `TooManyFunctions` (threshold 20) and ktlint official rules (no trailing comment on value-argument lines)

**Scale/Scope**: ~8 new main-source files, ~6 new test files, edits to `MainActivity`, `LogActivity`, `SmacloNotificationListenerService`, `SyncForegroundService`, `SyncAlarmReceiver`, `BleManager`(no), `WeatherManager`, `AppSettings`, `MatchRule`, `NotificationRuleStore`, `RuleEditActivity`, 3 layouts + menu/strings, `AndroidManifest` (Application class)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Gate | Status | Evidence in this plan |
|---|------|--------|------------------------|
| I | Observability | PASS | Skipped transfers logged with reason (FR-015), corrupt-JSON logged (FR-016), manual disconnect/suspension logged; weather payload hex already logged and now mirrored on the card |
| II | Single-Display scope | PASS | Disconnect targets the one paired display; no multi-display concepts |
| III | Test-First (RED, NON-NEGOTIABLE) | PASS | tasks.md requires RED tests for all six pure components before their implementations |
| IV | Integration & Contract Testing | PASS | Contract C2/C4/C6 amended in the same change set as FR-015/016/017 (below); gate logic shared between listener and workbench display via one pure function; BLE contracts untouched |
| V | Simplicity (YAGNI, no new deps) | PASS | Gson (already present) over Room; bottom nav reuses existing Activities instead of a Fragment refactor; obfuscation is one rounding line |
| - | Protocol Fixed | PASS | FR-013 only renders bytes already defined in `ble-contracts.md` |
| - | Quality gates | PASS | Full gate list in tasks (Phase E) |
| - | FR changes <-> tasks.md same change | PASS | 003 spec/plan/data-model/tasks and 002 contract amendments created together in this change set |

**Violations**: none - Complexity Tracking below stays empty.

## Project Structure

### Documentation (this feature)

```text
specs/003-usability-enhancements/
├── plan.md              # This file
├── spec.md              # FR-011..FR-018, US1..US3, SC-005..SC-009
├── data-model.md        # MatchRule.format, WeatherStatus fields, gate/persistence states
├── tasks.md             # T001.. (created with FRs, constitution IV)
└── (no research.md/contracts/ - all decisions came from the user Q&A; contracts amended
     in specs/002-notification-test-workbench/contracts/workbench-contracts.md)
```

### Source Code (repository root)

```text
apps/smaclo/android/app/src/main/java/com/example/smaclo/
├── SmacloApplication.kt                     # NEW: loads persisted rules once (FR-016)
├── MainActivity.kt                          # EDIT: Disconnect button wiring, sync clears suspension, bottom-nav
├── LogActivity.kt                           # EDIT: tap -> clipboard (FR-012), bottom-nav
├── AndroidManifest.xml                      # EDIT: android:name=".SmacloApplication"
├── connection/AutoConnectPolicy.kt          # NEW: pure suspend/enable decisions (FR-011)
├── weather/LocationObfuscator.kt            # NEW: round-to-2-decimals (FR-014)
├── ble/WeatherPayloadFormatter.kt           # NEW: payload -> decoded line + hex (FR-013)
├── notification/NotificationTransferGate.kt # NEW: strict any-SATISFIED gate (FR-015)
├── notification/RulePersistence.kt          # NEW: Gson toJson/fromJson (FR-016)
├── notification/NotificationRuleFormatter.kt# NEW: template rendering (FR-017)
├── notification/MatchRule.kt                # EDIT: +format field
├── notification/NotificationRuleStore.kt    # EDIT: attach(context) load/write-through
├── service/SmacloNotificationListenerService.kt # EDIT: gate + format before transfer
├── service/SyncForegroundService.kt         # EDIT: current/instance releaseConnection(), skip when suspended
├── schedule/SyncAlarmReceiver.kt            # EDIT: skip jobs while suspended (still reschedule)
├── WeatherManager.kt                        # EDIT: round fix, expose sent payload/coords
├── data/AppSettings.kt                      # EDIT: autoConnectSuspended
├── data/NotificationSummary.kt              # EDIT: +customMessage (FR-017)
├── ble/NotificationCommandEncoder.kt        # EDIT: honor customMessage, fallback title: body
├── workbench/WorkbenchActivity.kt           # EDIT: bottom-nav, resend applies format
├── workbench/RuleEditActivity.kt            # EDIT: format field row
res/
├── layout/activity_main.xml                 # EDIT: disconnect button, drop nav-migrated buttons, bottom nav
├── layout/activity_log.xml                  # EDIT: bottom nav
├── layout/activity_workbench.xml            # EDIT: bottom nav
├── layout/activity_rule_edit.xml            # EDIT: et_format row
├── layout/view_bottom_nav.xml               # NEW: shared <include>
├── menu/bottom_nav_menu.xml                 # NEW
├── drawable/ic_nav_{home,notifications,logs}.xml # NEW: tab icons
└── values/strings.xml                       # EDIT: new strings

apps/smaclo/android/app/src/test/java/com/example/smaclo/
├── connection/AutoConnectPolicyTest.kt      # NEW (RED)
├── weather/LocationObfuscatorTest.kt        # NEW (RED)
├── ble/WeatherPayloadFormatterTest.kt       # NEW (RED)
├── notification/NotificationTransferGateTest.kt # NEW (RED)
├── notification/RulePersistenceTest.kt      # NEW (RED)
└── notification/NotificationRuleFormatterTest.kt # NEW (RED)
```

**Structure Decision**: keep the single `:android:app` module; every decision that must be testable is extracted into a pure top-level component (constitution III) while Android glue (clipboard, button listeners, service intent actions) stays thin. Bottom navigation is one shared `view_bottom_nav.xml` included by all three Activity layouts - no Fragment/single-Activity migration.

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| (none) | - | - |
