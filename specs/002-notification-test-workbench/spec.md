# Feature Specification: Notification Test Workbench

**Feature Branch**: `002-notification-test-workbench`

**Created**: 2026-10-17

**Status**: Draft

**Input**: User description: "Add a screen that (1) keeps read notifications as a history, (2) lets the user define rules for notifications - notification content and source application package name - using regular expressions or plain substring containment with a match / no-match expectation, (3) shows whether each history entry matched the rules and, for matched entries, offers a resend button, so that notification transfer can be tested without hand-crafting notifications."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Notification History (Priority: P1)

The tester opens the workbench from the app's main screen and sees every notification the app has captured since it was launched, newest first: the notification content (title and body as they would be transferred), the source application's package name, and the capture time. Nothing is persisted across app restarts - the list reflects the current session.

**Why this priority**: This is the foundation of the whole feature. Without seeing what was actually captured, none of the later rule matching or resending can be trusted, and it immediately removes the need to inspect notifications indirectly (the original pain: "crafting a targeted notification is hard").

**Independent Test**: Grant notification access, generate several notifications (e.g. from different apps), open the workbench, and verify each appears with content, source package and time, newest first - no rules and no BLE connection required.

**Acceptance Scenarios**:

1. **Given** notification access is granted and the app has captured N notifications this session, **When** the user opens the workbench, **Then** the list shows N entries newest first with content, source package and capture time.
2. **Given** the history is empty, **When** the user opens the workbench, **Then** an empty-state message is shown and no crash occurs.
3. **Given** more than the history capacity (100) notifications have been captured, **When** the user opens the workbench, **Then** exactly the 100 most recent entries are shown and older ones have been dropped.

---

### User Story 2 - Rules and Match Status (Priority: P2)

The tester defines rules - for each rule: a target (notification content or source package), a matcher (regular expression or substring), a pattern, and an expectation (must match / must not match). Every history entry then shows, per rule, whether that rule is satisfied, and the entry itself is marked "matched" when at least one rule is satisfied. A rule can be prefilled from an existing history entry so the tester does not have to retype package names or content.

**Why this priority**: The match status is what turns raw history into a pass/fail test instrument ("did the notification I care about contain SMACLO?"). It depends on US1 (history) and is a prerequisite for the resend shortcut in US3.

**Independent Test**: Create a rule "content substring, must contain, `SMACLO`", generate one notification containing that word and one that does not, and verify the first entry shows the rule satisfied / marked matched while the second shows it unsatisfied.

**Acceptance Scenarios**:

1. **Given** a rule "source package, substring, must contain, `com.example.app`", **When** a notification from that package is captured, **Then** its entry shows the rule as satisfied and the entry as matched.
2. **Given** a rule with the inverted expectation "must not contain `TEST`", **When** a captured entry contains `TEST`, **Then** that rule shows as unsatisfied for the entry.
3. **Given** a history entry, **When** the user chooses "from content" or "from package" on it, **Then** the rule form opens with the corresponding target and matcher set and the pattern prefilled from that entry (content or source package) for editing, and nothing is saved until confirmed.
4. **Given** an existing rule, **When** the user edits its pattern, **Then** the match status of all visible entries updates within 1 second.
5. **Given** a rule whose regular expression is invalid, **When** evaluation runs, **Then** the rule is flagged as invalid in the rule list, no entry is evaluated against it, and the app does not crash.
6. **Given** no rules exist, **When** the user views the history, **Then** entries are listed without match status and no crash occurs.

---

### User Story 3 - Resend Matched Notifications (Priority: P3)

For an entry marked matched, the tester taps a resend button and the app transmits that exact notification again through the same path used for live notifications; the outcome (success or the failure reason) is shown next to the entry or as a message.

**Why this priority**: Resending lets the tester repeat a transfer deterministically (e.g. retry during display-side verification, or re-run a notification for the 500-notification measurement), but it only makes sense once history (US1) and rules (US2) can identify the right entries.

**Independent Test**: With the display connected, capture a notification, define a matching rule, tap resend, and verify the display shows the notification again and the success is reported.

**Acceptance Scenarios**:

1. **Given** a connected display and a matched entry, **When** the user taps resend, **Then** the notification is transmitted through the live-transfer path and success is reported within 10 seconds.
2. **Given** the display is not connected, **When** the user taps resend, **Then** a clear failure message is shown, nothing is silently queued, and the app does not crash.
3. **Given** a resend failure (e.g. write error), **When** the attempt completes, **Then** the failure reason is shown and the entry can be resent again.

---

### Edge Cases

- Notification access not granted: the workbench shows guidance to enable notification access instead of an empty mystery list.
- Very rapid notification bursts (500-notification stress run): the history stays capped at the 100 most recent entries, the list remains responsive, and no crash occurs.
- Invalid regular expression in a rule: the rule is flagged invalid, skipped during evaluation, and never crashes the app.
- Resend while disconnected: a clear error is reported; no automatic queueing occurs for resend (unlike the live path).
- History does not survive app restart: expected (session scope) - the workbench must not claim otherwise.
- Notifications the app itself would not transfer (ongoing media playback, the app's own notifications) are also excluded from history, so history and transfer pipeline always agree.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: System MUST capture every notification that passes the live-transfer exclusions (ongoing notifications and the app's own notifications) into a session-scoped history, newest first, capped at 100 entries with the oldest dropped beyond the cap *(Amended by 003 FR-015: capture is decoupled from the transfer itself - capture keeps recording everything non-excluded even when the rule gate blocks the live transfer)*
- **FR-002**: System MUST display, for each history entry, the notification content (title and body as used for transfer), the source application package name, and the capture time
- **FR-003**: System MUST let the user create, edit and delete rules, where each rule consists of: a target (notification content or source package), a matcher (regular expression or substring), a pattern, and an expectation (must match / must not match); the pattern is trimmed, must be non-empty, and is limited to 200 characters *(Amended by 007 FR-034: a rule is now a non-empty list of such conditions joined by one combinator ALL (AND) / ANY (OR); targets gained TITLE and BODY; per-condition expectation provides NOT)*
- **FR-004**: System MUST let the user create a new rule from an existing history entry via two actions: **from-content** (target = notification content, matcher = substring, pattern prefilled from that entry's content for editing) and **from-package** (target = source package, matcher = substring, pattern prefilled with that entry's source package)
- **FR-005**: System MUST evaluate every rule against every history entry and display the per-rule result on each entry; an entry is marked "matched" when at least one rule is satisfied (an entry with an inverted expectation is satisfied when the pattern does NOT appear) *(Amended by 007 FR-034/FR-035: rule satisfaction reduces its conditions via the combinator; any condition with an invalid regex makes the whole rule INVALID; row badges show compact ✓/✗/! marks and the full breakdown lives in RuleDebugActivity)*
- **FR-006**: System MUST let the user resend a matched history entry through the same transmission path as live notifications, and MUST report the outcome (success or failure reason)
- **FR-007**: System MUST flag rules with invalid patterns and exclude them from evaluation without crashing
- **FR-008**: The workbench MUST be reachable from the app's main screen; capture and rule evaluation MUST work without a BLE connection; resend MUST report a clear error when no display is connected *(Amended by 003 FR-018: reached via the "Notifications" bottom-nav tab)*
- **FR-009**: When notification access is not granted, the workbench MUST show guidance for enabling notification access instead of an empty history
- **FR-010**: System MUST let each rule optionally carry a send-icon override (transmissible protocol icon value 0 or 2-8; 1 = "invalid" is rejected by the display and never selectable); when a notification about to be transferred (live or resend) is matched by a satisfied rule that declares an icon, that icon is used instead of the automatic package mapping. Rules are scanned in list order and the first satisfied rule with an icon wins; if none applies, the package-mapped icon is used (unmapped packages default to icon 0 = Instagram). The icon MUST NOT influence matching itself

### Key Entities *(include if feature involves data)*

- **NotificationHistoryEntry**: one captured notification of the current session - content (title, body as used for transfer), source package name, capture time
- **MatchRule**: a user-defined expectation - target (content / source package), matcher (regular expression / substring), pattern, expectation (must match / must not match), optional send-icon override (0 or 2-8; 1 = invalid rejected; absent = automatic package mapping; FR-010)
- **RuleEvaluation**: derived per (entry, rule) result - satisfied / not satisfied / rule invalid; the "matched" flag of an entry is derived from its evaluations

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: After the app has captured at least 10 notifications, the tester can open the workbench and see all of them with content, source package and capture time within 2 seconds
- **SC-002**: A rule created or edited in the workbench is reflected as updated match status on all visible history entries within 1 second, with no manual refresh
- **SC-003**: With a display connected, resending a matched entry results in the notification being transmitted and the outcome reported within 10 seconds
- **SC-004**: During the 500-notification stress run, the workbench never crashes, the history stays capped at the 100 most recent entries, and opening the workbench and applying rule changes continue to meet SC-001 and SC-002 timings during and after the run

## Assumptions

- **Session scope** (user decision): history exists only for the current app session and is cleared on app restart; it is not preserved across restarts
- **Rules follow the same session scope**: rules are cleared on app restart along with history (no persistence layer in v1) *(Superseded by 003 FR-016: rules are now persisted in SharedPreferences + JSON; history remains session-scoped)*
- **History capacity**: 100 entries, oldest dropped (aligned with stress-test scale, keeps memory bounded)
- **Rule evaluation scope** (user decision): rules are a single list applied to every history entry; an entry is "matched" when at least one rule is satisfied
- **Manual resend only** (user decision): matched entries expose a resend button; there is no automatic retransmission on match
- **Prefill**: rule creation from a history entry prefills target and pattern fields but does not auto-save
- **A rule is identified in the list by its target and pattern** (no separate rule name required)
- **History shows exactly the content that the transfer pipeline uses** (already truncated to the display's transfer limits), so what is seen is what is sent
- **Notification access** is a pre-existing prerequisite (same as the live notification transfer feature); this feature does not grant it itself
- **Resend does not create a new history entry** - it reuses the existing entry and reports its outcome there
- All work in this feature runs while the workbench is in use; it adds no background or scheduled work, so it does not affect the existing battery budget measurements
