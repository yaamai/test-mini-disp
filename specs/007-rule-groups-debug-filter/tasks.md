# Tasks — Rule Groups, Match Debugging, Package Filter

**Status legend**: [ ] not started, [X] done

## Phase 0: RED

- [X] T001 Rewrite rule tests for the new model (RED): evaluator
      (condition truth table incl. TITLE/BODY, ALL/ANY, INVALID
      propagation), persistence (legacy migration + new shape), store
      (create signature, prefill), gate/resolver/formatter helpers.

## Phase 1: Model + behavior

- [X] T002 `RuleCondition` + `MatchRule` (conditions/combinator,
      `Target.TITLE`/`BODY`) + evaluator `evaluateCondition`/reduction.
- [X] T003 `RulePersistence`: new `conditions`/`combinator` wire shape +
      legacy single-condition decode (wrap → ALL).
- [X] T004 Store `create(conditions, …)` + prefills; formatter
      first-REGEX-condition groups; gate/icon consumers verified green.

## Phase 2: Rule editor UI

- [X] T005 `activity_rule_edit.xml` restructure + `item_rule_condition.xml`
      + combinator toggle + strings.
- [X] T006 `RuleEditActivity`: dynamic condition rows (add/remove, live
      per-row validation, ≥1 condition), id-based edit intent, prefill
      single-condition extras.

## Phase 3: Match-debug screen

- [X] T007 `RuleDebugActivity` + `activity_rule_debug.xml` +
      `item_rule_debug.xml` + manifest registration + strings.
- [X] T008 Workbench: compact `✓/✗/!` badges, long-press **Explain
      match**, `RuleAdapter` AND/OR summary.

## Phase 4: Package filter

- [X] T009 `PackageFilter` + `AppSettings.blockedPackages` /
      `blockedPackagesFilterEnabled` (FR-036).
- [X] T010 Listener capture-time exclusion (before history capture).
- [X] T011 Settings toggle + list dialog; row-menu **Block this package**
      + strings.

## Phase 5: Verify

- [X] T012 Full gate green (unit/androidTest/lint/detekt/ktlint/assemble);
      002 spec/data-model/contracts amended; README updated; temp logs
      deleted.
- [X] T013 Device re-verification checklist recorded (composite rule
      AND/OR, NOT conditions, invalid regex `!`, Explain screen, block +
      toggle-off, legacy rule edit).
