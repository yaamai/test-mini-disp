# Tasks: Usability Enhancements (Round 3)

**Input**: [spec.md](./spec.md) | **Plan**: [plan.md](./plan.md) | **Data model**: [data-model.md](./data-model.md)

**Convention**: Test-First (constitution III) - RED tests must compile and fail before each implementation; contracts amended in the same change set as the FRs (constitution IV).

## Phase 0 - Documentation (same change set as FRs)

- [X] T001 [US1/US2/US3] `spec.md`: FR-011..FR-018, user stories P1-P3, edge cases, SC-005..SC-009, assumptions (strict gate / resend exempt / explicit reconnect / Gson / format cap 120 / 3-tab bar)
- [X] T002 `plan.md`: summary, technical context, constitution check, project structure
- [X] T003 `data-model.md`: MatchRule.format, store attach/write-through states, autoConnectSuspended decisions, WeatherStatus.sent*, gate + formatter semantics
- [X] T004 `tasks.md` (this file) **+ contract amendments in the same change set**: `002/contracts/workbench-contracts.md` C2 (capture = all non-excluded; live transfer gated per 003 FR-015), C4 (+format field/validation), C5 (entry point = bottom-nav tab), C6 (rules persisted per 003 FR-016; history still session-scoped), `002/spec.md` FR-001/FR-008/assumption notes, `001/spec.md` FR-002 note

## Phase B - Usability quick wins (each: RED -> GREEN)

- [X] T005 [US2] FR-012 log tap -> clipboard: `LogActivity` item click copies full line via `ClipboardManager` + confirmation toast (`log_line_copied`); UI glue, verified by gates
- [X] T006 [US2] FR-011 connection policy: **RED** `connection/AutoConnectPolicyTest` (suspended skips auto/scheduled connects, disconnect/reconnect transitions) -> implement `connection/AutoConnectPolicy.kt` + `AppSettings.autoConnectSuspended`
- [X] T007 [US2] FR-011 disconnect wiring: main-screen Disconnect button (visible while CONNECTED/RECONNECTING) releases both GATT owners (activity + service via `SyncForegroundService.current.releaseConnection()`), stops the foreground service (`stopSelf()`), `SyncAlarmReceiver` time-sync/weather jobs skip while suspended (log + reschedule) and the service is not restarted until reconnect; Sync now / device select clear the flag, start the foreground service, connect and drain the queue
- [X] T008 [US3] FR-014 coordinate rounding: **RED** `weather/LocationObfuscatorTest` (round half-up to 2 decimals, negatives, stability) -> `weather/LocationObfuscator.kt`; `WeatherManager.fetchWeatherData` rounds before `dataSource.fetchWeather` and records the rounded values
- [X] T009 [US3] FR-013 weather card: **RED** `ble/WeatherPayloadFormatterTest` (decode temp/condition/code from 7-byte payload, hex line, stale payload) -> `ble/WeatherPayloadFormatter.kt` + `WeatherStatus.sentSummaryLine/sentPayloadHex/sentLatitude/sentLongitude` + weather-card small-text lines in `activity_main.xml`/`MainActivity`

## Phase C - Rule-driven transfer (each: RED -> GREEN)

- [X] T010 [US1] FR-015 transfer gate: **RED** `notification/NotificationTransferGateTest` (0 rules -> false, unsatisfied/invalid-only -> false, one satisfied -> true) -> `notification/NotificationTransferGate.kt`; `SmacloNotificationListenerService` captures history first, then gates transfer/queue with a log line on skip
- [X] T011 [US1] FR-016 rule persistence: **RED** `notification/RulePersistenceTest` (round-trip incl. icon/format, empty list, corrupt JSON -> null (store logs + starts empty), missing-field tolerance) -> `notification/RulePersistence.kt` (Gson) + explicit gson dependency + `NotificationRuleStore.attach(context)` load/write-through/clear-wipes + `SmacloApplication` registered in the manifest
- [X] T012 [US1] FR-017 formatter: **RED** `notification/NotificationRuleFormatterTest` (title/body/package placeholders, groups `{1}`-`{9}`, missing group, SUBSTRING group -> empty, `{{`/`}}` escapes, unknown token literal, 120-char cap, first-satisfied-with-format selection, blank render -> null) -> `notification/NotificationRuleFormatter.kt`
- [X] T013 [US1] FR-017 model + editor: `MatchRule.format` (validation <=200, trimmed, empty->null), `NotificationRuleStore.create/update` carry `format`, `activity_rule_edit.xml` `et_format` row with live validation + hint, `RuleEditActivity` read/write/prefill; listener applies `customMessage = resolveMessage(...)` on transfer summaries, workbench resend applies the same message (gate-exempt, icon behavior unchanged)
- [X] T014 [US1] integration: `NotificationSummary.customMessage` transient field honored by `NotificationCommandEncoder.encode(summary)` (fallback to default `title: body`); **RED** encoder contract tests (customMessage replaces / blank falls back / null keeps default) added in the same change set

## Phase D - Bottom navigation (FR-018)

- [X] T015 [US2] `menu/bottom_nav_menu.xml` + shared `layout/view_bottom_nav.xml` included in `activity_main.xml` (content constrained above it), `activity_workbench.xml`, `activity_log.xml`; tab selection set before listener attach; `FLAG_ACTIVITY_REORDER_TO_FRONT` switching without duplicates (+ Home-selection snap-back on the main screen's resume); removed `btn_view_logs` / `btn_notification_test` from `activity_main.xml` and `MainActivity` (workbench/log now reached via tabs)

## Phase E - Verification & docs follow-through

- [X] T016 Full gates: `testDebugUnitTest` (304 tests, 0 failures: 255 baseline + 15 Phase B + 31 Phase C + 3 encoder customMessage), `compileDebugAndroidTestKotlin`, `lintDebug` (0 errors), `detekt`, `ktlintCheck`, `assembleDebug` (fresh APK verified to contain the new classes)
- [X] T017 README follow-through (disconnect/log copy/weather card lines/bottom nav/rule gate+persist+format), 001/002 cross-reference sanity pass (002 T031 delivered note, spec/data-model/plan touch-ups: sentSummaryLine, render signature, service release wording)
- [X] T018 Delete temporary `*.log` files in `apps/smaclo/`, report with device retest checklist (gate on/off, restart persistence, disconnect+resume, rounded OWM query, weather hex equality)
