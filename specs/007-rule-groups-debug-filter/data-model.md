# Data Model — Rule Groups, Match Debugging, Package Filter

## Entity: RuleCondition (new, 007 FR-034)

One atomic match condition — the pre-007 `MatchRule` field set, verbatim.

| Field | Type | Constraints / Validation |
|-------|------|---------------------------|
| `target` | enum `SOURCE_PACKAGE` \| `CONTENT` \| `TITLE` \| `BODY` | required; `CONTENT` = `title + " " + body` (unchanged), `TITLE`/`BODY` are the raw fields (new) |
| `matcher` | enum `SUBSTRING` \| `REGEX` | required |
| `pattern` | String | required, trimmed, non-empty, max 200 chars (`MatchRule.MAX_PATTERN_LENGTH`) |
| `expectation` | enum `MUST_MATCH` \| `MUST_NOT_MATCH` | required; per-condition NOT (`MUST_NOT_MATCH` + `SUBSTRING` = "does not contain") |

## Entity: MatchRule (amended, 002 FR-003 → 007 FR-034)

| Field | Type | Constraints / Validation |
|-------|------|---------------------------|
| `id` | UUID | required, generated at creation |
| `conditions` | `List<RuleCondition>` | **non-empty** (at least one condition) |
| `combinator` | enum `ALL` \| `ANY` | `ALL` = AND, `ANY` = OR; default on legacy load: `ALL` |
| `icon` | Int? (0, 2-8) | unchanged (FR-010) |
| `format` | String? | unchanged (FR-017), ≤ 200 chars |

Top-level `target`/`matcher`/`pattern`/`expectation` no longer exist on
the Kotlin model; they live inside each `RuleCondition`. Rule identity in
the UI = first condition's `target` + `pattern` plus `+N` when more
conditions follow (display only — `id` is the real identity).

### Evaluation (amended contracts C1)

```
evaluateCondition(entry, cond)  = C1 truth table on cond (INVALID on bad REGEX)
evaluate(entry, rule):
  results = conditions.map { evaluateCondition(entry, it) }
  any INVALID        -> INVALID          (whole rule, never satisfied)
  combinator == ALL  -> all SATISFIED ? SATISFIED : NOT_SATISFIED
  combinator == ANY  -> any SATISFIED ? SATISFIED : NOT_SATISFIED
```

Entry-level `matched`, the transfer gate, icon resolution and format
resolution keep consuming rule-level `SATISFIED` only — no contract
change beyond the model.

### Formatter capture groups (FR-017 carry-over)

`{1}`..`{9}` come from the rule's **first `REGEX` condition** (its target
value + pattern); no REGEX condition → groups render empty. Single-
condition rules behave exactly as pre-007.

## Persistence (amended 003 FR-016)

New wire shape (`smaclo_rules` / `rules_json`):

```json
{"id":"…","conditions":[{"target":"SOURCE_PACKAGE","matcher":"SUBSTRING",
 "pattern":"com.music.player","expectation":"MUST_MATCH"},
 {"target":"TITLE","matcher":"SUBSTRING","pattern":"Ad",
  "expectation":"MUST_NOT_MATCH"}],
 "combinator":"ALL","icon":null,"format":null}
```

Legacy shape (pre-007, still decoded): top-level
`target`/`matcher`/`pattern`/`expectation` (+ optional `icon`/`format`)
→ wrapped into a one-condition `ALL` rule. Decoding rules unchanged:
missing/invalid content → whole load returns null → store starts empty
+ log; unknown fields ignored; writer always emits the new shape.

## Store operations (amended)

`create(conditions, combinator, icon, format)` (was: target/matcher/
pattern/expectation), `update(rule)`, `delete(id)` unchanged; prefill
helpers `ruleFromContent` / `ruleFromPackage` produce single-condition
`ALL` rules (FR-004 behavior preserved).

## Entity: PackageFilter (new, 007 FR-036)

Pure object, no state:

```
shouldCapture(pkg, blocked: Set<String>, enabled: Boolean) =
    !enabled || pkg !in blocked
```

Exact, case-sensitive match on package names (normalized to lowercase
trim on entry from UI). Applied in
`SmacloNotificationListenerService.onNotificationPosted` **before**
`NotificationHistoryStore.capture` — blocked packages never appear in
history and never transfer while enabled.

## AppSettings additions (FR-036)

| Key | Type | Default | Meaning |
|-----|------|---------|---------|
| `blocked_packages` | `Set<String>` | `emptySet()` | persisted blocklist |
| `blocked_packages_filter_enabled` | `Boolean` | `true` | temporary master switch; OFF keeps the list, capture resumes |

Workbench **Block this package**: insert package (lowercased) + set
enabled=true + toast. Settings screen: `Switch` for the flag, dialog
(multiline, comma-separated) to edit the list.

## Entity: RuleDebugActivity input (FR-035)

| Extra | Type | Source |
|-------|------|--------|
| `entry_id` | String (UUID) | Workbench long-press **Explain match** |

Looks the entry up in `NotificationHistoryStore` (same process, session
memory); missing id → finish. Output sections: entry header → gate verdict
(`any rule SATISFIED`, same call as `NotificationTransferGate`) → per-rule
cards (combinator, condition lines with `✓/✗/!`, condition description +
actual field value, rule verdict).

## Derived UI state (Workbench rows, amended)

| Pre-007 | Post-007 |
|---------|----------|
| badge `"<pattern>: SATISFIED"` | `"<mark> <label>"` where mark ∈ `✓`/`✗`/`!`, label = first condition pattern (+`+N` when >1 conditions) |
| rule list summary `"<target>: <pattern>"` | conditions joined by `" AND "` / `" OR "` |
