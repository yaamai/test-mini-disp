# Feature Specification: Rule Groups, Match Debugging, Package Filter

**Feature ID**: 007-rule-groups-debug-filter
**Date**: 2026-10-30
**Status**: implemented
**Parent**: 002-notification-test-workbench (amends FR-003/FR-005) + 003 FR-015

## User Problem

1. **Rules are single conditions only.** The user wants one rule to combine
   several conditions over the package name and the notification content,
   each with contains / does-not-contain / regex matching, joined by AND or
   OR (e.g. package = A AND content not contains B AND not contains C).
2. **Match debugging is opaque.** History rows only show raw
   `SATISFIED` / `NOT_SATISFIED` badges; the user wants a rules-list debug
   screen showing *why* a notification passed or failed, reachable from a
   history row (long-press).
3. **Irrelevant apps pollute the history.** Music titles etc. should not
   appear; the user wants a persistent package filter that is normally
   invisible (filtered-out notifications never show), with the ability to
   toggle it off temporarily.

## Desired Behavior

- FR-034: **Composite rules.** Each rule consists of one or more
  conditions joined by a single combinator `ALL` (AND) or `ANY` (OR).
  A condition = target × matcher × pattern × expectation:
  - target: `SOURCE_PACKAGE` | `CONTENT` (title + " " + body) | `TITLE` | `BODY`
  - matcher: `SUBSTRING` (contains) | `REGEX` (find anywhere)
  - expectation: `MUST_MATCH` | `MUST_NOT_MATCH` (per-condition NOT)
  - pattern rules unchanged: trimmed, non-empty, ≤ 200 chars
  Evaluation: each condition follows the existing C1 truth table; the rule
  is `SATISFIED` when the combinator holds (ALL = every condition
  satisfied, ANY = at least one). **Any condition whose REGEX does not
  compile makes the whole rule `INVALID`** (never counts as satisfied).
  Rule-level semantics elsewhere are unchanged: the transfer gate, icon
  resolution and message format still key off rule-level `SATISFIED`
  (003 FR-015/FR-010/FR-017). Legacy stored rules (pre-007 JSON with a
  single top-level target/matcher/pattern/expectation) are loaded as
  single-condition `ALL` rules automatically.
- FR-035: **Match-debug screen.** A new `RuleDebugActivity` shows, for one
  history entry: the entry summary, the gate verdict
  (`TRANSFER YES` / `TRANSFER NO`), and per rule the combinator, every
  condition with `✓` / `✗` / `!` plus the actual compared value, and the
  rule verdict. It is opened from the history row long-press menu item
  **Explain match** (the existing from-content / from-package prefill
  items stay). History-row badges become compact (`✓` / `✗` / `!` plus a
  short rule label) instead of raw enum names.
- FR-036: **Package filter.** `AppSettings` persists a blocklist
  (`blockedPackages`, exact package names) and an enable flag
  (`blockedPackagesFilterEnabled`, default ON). While enabled, the
  listener excludes blocked packages *before capture*: they never enter
  the history and are never transferred. The Settings screen exposes the
  toggle and a list editor; the history row long-press menu gains
  **Block this package** (adds the package and ensures the filter is on).
  Toggling the filter OFF is the temporary escape hatch: stored list is
  kept, capture resumes immediately.

## Scenarios

1. Rule (ALL): `SOURCE_PACKAGE contains com.music.player` AND
   `TITLE must not contain Ad` → a music notification without "Ad" in the
   title transfers; one with "Ad" does not; neither is affected by other
   rules (ANY rules still evaluated independently).
2. Rule (ANY) with three conditions → a single satisfied condition
   satisfies the rule; two unsatisfied do not.
3. A rule whose second condition has an invalid regex → the rule shows
   `!` in badges and debug, is never `SATISFIED` for any entry, and never
   transfers.
4. Long-press a history row → **Explain match** → the debug screen lists
   each rule with per-condition ✓/✗ and the actual field values, ending
   with the gate verdict.
5. **Block this package** on a music notification → the row stays for the
   session, but new notifications from that package never appear in the
   history; Settings → toggle filter OFF → they appear again while the
   stored list is unchanged.
6. Legacy stored rule (single condition, pre-007 JSON) → behaves exactly
   as before; editing it shows one condition row.

## Out of Scope

- Nested condition groups (a rule is a flat list with ONE combinator).
- Case-insensitive matching / regex flags.
- Wildcard or prefix package matching (exact package names only).
- Persisting notification history across restarts (still session-scoped).
- Blocklist import/export or per-condition enable/disable.
