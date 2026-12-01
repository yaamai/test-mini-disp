# Rule Groups, Match Debugging, Package Filter — Plan

**Spec**: 007-rule-groups-debug-filter
**Date**: 2026-10-30

## Constitution alignment

- I Observability: gate/transfer/filter decisions log via `AppLogger`; the
  debug screen is itself an observability surface.
- II Single-Display: no protocol change; gate/icon/format contracts of
  001/002/003 keep their rule-level semantics.
- III Test-First: all six existing rule-related test files are rewritten
  (RED) plus a new `PackageFilterTest` before implementation.
- IV Contract: `MatchRule` shape change is a storage-layer migration only;
  workbench-contracts C1/C4 amended with pointers, BLE untouched.
- V Simplicity: flat condition list (no nested groups), exact-match
  blocklist, one new Activity + one item layout for the debug screen.

## Technical approach

| FR | Approach | Key files |
|----|----------|-----------|
| FR-034 | `MatchRule(id, conditions, combinator, icon, format)` + new `RuleCondition(target, matcher, pattern, expectation)`; enums `Target` gains `TITLE`/`BODY`; `Combinator { ALL, ANY }`; evaluator gains `evaluateCondition` and reduces via the combinator (any INVALID condition → rule INVALID); `RulePersistence` writes `conditions`/`combinator` and still decodes legacy single-condition JSON (wrap → ALL) | `notification/MatchRule.kt` (holds `MatchRule` + `RuleCondition`), `notification/NotificationRuleEvaluator.kt`, `notification/RulePersistence.kt` |
| FR-034 UI | `RuleEditActivity` renders condition rows dynamically (`item_rule_condition.xml`: target spinner, matcher radios, pattern field, expectation radios, remove); combinator RadioGroup; ≥1 condition enforced; per-row live validation; edit mode passes the rule **id** (store lookup), prefill keeps the existing single-condition extras | `workbench/RuleEditActivity.kt`, `res/layout/activity_rule_edit.xml`, `res/layout/item_rule_condition.xml` |
| FR-035 | New `RuleDebugActivity` (entry-id extra → `NotificationHistoryStore` lookup): header, gate verdict, per-rule cards with condition lines `✓/✗/! + description` and `value: "…"`; Workbench long-press gains **Explain match**; row badges switch to `✓/✗/! + short label`; `RuleAdapter` summary joins conditions with AND/OR | `workbench/RuleDebugActivity.kt`, `res/layout/activity_rule_debug.xml`, `res/layout/item_rule_debug.xml`, `workbench/WorkbenchActivity.kt` |
| FR-036 | Pure `PackageFilter.shouldCapture(pkg, blocked, enabled)`; `AppSettings.blockedPackages: Set<String>` + `blockedPackagesFilterEnabled: Boolean` (default true); listener checks before capture; Settings gains toggle + multiline list dialog; row menu **Block this package** adds + enables + toasts | `notification/PackageFilter.kt`, `data/AppSettings.kt`, `service/SmacloNotificationListenerService.kt`, `settings/SettingsActivity.kt`, `res/layout/activity_settings.xml` |

Formatter note (FR-017 carry-over): `{1}`..`{9}` capture groups now come
from the rule's **first REGEX condition** (its target + pattern); a rule
with no REGEX condition renders groups empty — identical behavior for all
pre-007 single-condition rules.

## Risks

- **Migration**: legacy JSON must keep decoding (store never crashes;
  corrupt stays "start empty"). Covered by `RulePersistenceTest` legacy
  cases before touching the writer.
- **Dynamic condition rows + soft keyboard**: rows are re-inflated on
  add/remove only; save-time validation walks the row holders (no hidden
  state divergence).
- **`editIntent` id lookup**: edit mode reads the rule from the store at
  `onCreate`; if it vanished (deleted elsewhere) the screen finishes
  gracefully.
- **Listener runs in its own process?** No — same process; `AppSettings`
  reads are plain SharedPreferences (cheap after first load).

## Device re-verification checklist (T013)

Full gate is green on JVM (`testDebugUnitTest` 340/0, lint/detekt/ktlint/
assemble); the following needs a device or emulator with notification
access granted to smaclo:

1. **AND**: rule with two CONTENT conditions (`Order` AND `#42`) transfers
   only entries containing both; other rules show `✗`/`✓` badges per row.
2. **OR**: switch the same rule to ANY → either condition alone transfers.
3. **NOT**: `SOURCE_PACKAGE = com.a` + `CONTENT not contains "Ad"` → a
   com.a entry carrying "Ad" fails (`✗`, no transfer), without "Ad" passes.
4. **Invalid regex**: condition pattern `[unclosed` → row badge `!`,
   Explain shows `! Invalid regular expression - rule skipped`, gate holds
   that rule (`TRANSFER NO` unless another rule is satisfied).
5. **Explain screen**: long-press a history row → **Explain match** →
   header (time/package/title/body), Transfer gate line, per-rule verdict
   and per-condition `value:` lines match the rule editor's conditions.
6. **Block + toggle**: **Block this package** on a row → the next
   notification from that package never appears in history (filter is on
   by default); Settings shows `Edit blocked list (N)` with the package;
   switching **Filter blocked packages** off captures it again while the
   list stays persisted; restart the app and re-check both.
7. **Legacy rule**: pre-007 single-condition data (or a rule pre-filled
   via From content/From package) edits and saves as one condition with
   ALL, and survives an app restart (`smaclo_rules` JSON keeps
   `conditions`/`combinator`).
