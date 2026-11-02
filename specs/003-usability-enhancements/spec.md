# Feature Specification: Usability Enhancements (Field Feedback Round 3)

**Feature Branch**: `003-usability-enhancements`

**Created**: 2026-10-17

**Status**: Draft

**Input**: User description: "1. Disconnect button (holding the BLE connection blocks other apps from connecting). 2. Tapping a log line should copy it to the clipboard. 3. The weather card should show content equal to what is sent to the BLE display. 4. Show the latitude/longitude sent to OpenWeatherMap in small text. 5. Obfuscate the lat/lng sent to OpenWeatherMap somewhat (that precision is not needed). 6. Notification transfer should only forward entries that match the rules. 7. Transfer rules should be saved to a DB or similar. 8. Add a format specification using regular-expression capture groups to the transfer rules. 9. Support placeholders such as the source package name in the transfer message. 10. There are too many buttons in a row - propose a (bottom) navigation button bar layout."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Rule-Driven Notification Transfer (Priority: P1)

Notifications are forwarded to the display only when at least one user-defined rule is satisfied by them; rules survive app restarts; and a satisfied rule may reshape the transferred message with a format template that can reference regex capture groups and notification placeholders (title, body, source package). With no rules at all, nothing is transferred (strict mode, user decision), while the workbench history keeps recording every captured notification.

**Why this priority**: This changes the core behavior of the existing notification feature (001 FR-002) and is the user's most substantive request - it turns the transfer from "everything" into a deliberate, rule-controlled pipeline. Persistence and formatting only become meaningful once the gate exists.

**Independent Test**: Without any rules, generate a notification and verify nothing is written to the display while the workbench still records it; then create a matching rule and verify only matching notifications are transferred, that the rule remains after an app restart, and that a format template with `{1}`/`{package}` produces the reshaped message on the display.

**Acceptance Scenarios**:

1. **Given** zero rules exist, **When** any notification is posted, **Then** nothing is transferred or queued, the diagnostics log records the skip, and the workbench history still gains the entry.
2. **Given** a rule "source package substring must contain `com.example.chat`", **When** a notification from that package arrives, **Then** it is transferred (and queued only when disconnected); a notification from another package is not.
3. **Given** a rule was created, **When** the app is restarted, **Then** the rule is still present and gates transfers as before.
4. **Given** a satisfied rule with format `{package}: {title} - {body}`, **When** the notification is transferred, **Then** the display receives exactly the rendered template instead of the default `title: body`.
5. **Given** a satisfied REGEX rule with pattern `Order (\d+) shipped` and format `{1}番の注文が発送`, **When** a content "Order 12345 shipped today" is transferred, **Then** the display message is `12345番の注文が発送`.
6. **Given** only rules that are not satisfied (or are invalid regex), **When** a notification arrives, **Then** it is not transferred.

---

### User Story 2 - Connection Control and Screen Navigation (Priority: P2)

The tester can release the BLE connection from the main screen with a Disconnect button (so other apps can use the display), can copy a diagnostics-log line to the clipboard with one tap, and moves between the main screen, the notification workbench and the log screen through a persistent bottom navigation bar instead of a column of stacked buttons.

**Why this priority**: Practical day-to-day usability of the already-shipped features; independent of US1 (works with or without rules).

**Independent Test**: While connected, tap Disconnect and verify the app releases the GATT link, does not silently reconnect until the user triggers Sync now / Select display, and that queued notifications are sent after reconnection; tap a log line and paste it somewhere; use each bottom tab to switch screens.

**Acceptance Scenarios**:

1. **Given** the display is connected, **When** the user taps Disconnect, **Then** every GATT connection the app holds is closed, the status shows Disconnected, and periodic sync jobs skip reconnecting while suspended.
2. **Given** manual disconnect was used, **When** the user taps Sync now (or selects a device), **Then** auto-connect is re-enabled, the app reconnects and any queued notifications are drained.
3. **Given** the log screen, **When** the user taps any log line, **Then** the full line text is copied to the clipboard and a confirmation toast appears.
4. **Given** any of the three screens, **When** the user taps a bottom-nav tab, **Then** the corresponding screen opens, its tab stays selected, and repeated taps do not stack duplicate screen instances.
5. **Given** the reworked main screen, **When** the user looks at it, **Then** the former standalone "View logs" and "Notification test" buttons are gone (reachable via tabs) while Sync now, permissions, API key and connection controls remain.

---

### User Story 3 - Weather Transmission Transparency (Priority: P3)

The weather card shows exactly what was transmitted to the display (decoded temperature, condition, 2-byte weather code and the raw payload hex) together with the coordinates that were sent to OpenWeatherMap, which are rounded to 2 decimal places before the request.

**Why this priority**: Verification aid for field debugging (matches how the notification card already exposes wire-level facts); depends on nothing else and blocks nothing.

**Independent Test**: Trigger a weather update and compare the hex line on the card with the WEATHER_UPDATE hex dump in the diagnostics log; check the OWM request query for rounded `lat`/`lon` values.

**Acceptance Scenarios**:

1. **Given** a successful weather update, **When** the user reads the weather card, **Then** it shows `sent: <temp>°C · <condition> (code 0x....)`, the payload hex, and `sent coordinates: <lat>, <lon>` in small text.
2. **Given** the device fix `35.681234, 139.767125`, **When** the app queries OpenWeatherMap, **Then** the request carries `lat=35.68&lon=139.77` and the displayed coordinates are the same rounded values.
3. **Given** no location fix is available (city-name fallback), **When** the card renders, **Then** the coordinate line states that no coordinates were sent instead of showing stale values.
4. **Given** a stale (cached re-send) update, **When** the card renders, **Then** the payload hex shown is the one that was re-sent and the existing stale indicator remains.

---

### Edge Cases

- Rules exist but every one of them is unsatisfied or invalid: nothing transfers; history keeps recording; the log explains the skip (no silent drop without a log line, constitution I).
- Corrupt rule JSON in SharedPreferences: app starts with an empty rule list and logs the parse failure - never a crash.
- Manual disconnect while notifications are queued: queue is preserved and drained on the next user-driven reconnect.
- Scheduled time-sync/weather alarms fire while disconnected: jobs are skipped (logged) but still reschedule themselves, so the schedule never dies.
- Format template renders to an empty string (e.g. only unavailable groups): fall back to the default `title: body` message.
- Format longer than the wire limit: truncate the rendered message to 120 chars before encoding (the encoder's hard 255-byte check remains the backstop).
- Regex quantifier braces (`{2,3}`) appear only in `pattern`, never in `format`; `format` needs `{{`/`}}` only to emit literal braces.
- Workbench resend is an explicit user action and stays exempt from the transfer gate (assumption below).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-011**: System MUST provide a disconnect action on the main screen while a connection exists; activating it MUST close every GATT connection the app holds (main activity and foreground service instances), set a persisted `autoConnectSuspended` flag, stop the foreground service, and cause all automatic connect paths (foreground service start, periodic time-sync and weather jobs) to skip connecting (with a log line) until the user explicitly reconnects via Sync now or device selection, which MUST clear the flag and resume normal behavior; notifications queued while disconnected MUST be drained after the next reconnect
- **FR-012**: System MUST copy the full text of a tapped diagnostics-log line to the clipboard and show a confirmation toast
- **FR-013**: The weather card MUST display the content transmitted to the display for the last weather write: decoded temperature, decoded condition, the 2-byte weather code as hex, the raw 7-byte payload as hex, and (small text) the latitude/longitude sent to OpenWeatherMap - or an explicit "no coordinates sent (city search)" note when the fetch had no fix; on a stale re-send the re-sent payload is shown
- **FR-014**: System MUST round the location fix to two decimal places (half-up per value) before querying OpenWeatherMap, and MUST display those rounded values as the sent coordinates
- **FR-015**: System MUST transfer (or, when disconnected, queue) a live notification only when at least one rule evaluates `SATISFIED` for it - strictly: with zero rules nothing is transferred; history capture keeps recording every non-excluded notification exactly as before; each skipped transfer MUST be logged; the workbench's manual resend action is exempt (explicit user action, spec assumption)
- **FR-016**: System MUST persist rules across app restarts by writing the rule list as JSON (Gson) into SharedPreferences on every create/update/delete and loading it once at app startup (Application `onCreate`); corrupt or unparsable data MUST be logged and treated as an empty rule list; `NotificationHistoryStore` remains session-scoped
- **FR-017**: Each rule MAY carry an optional `format` template (max 200 chars) used as the transferred message while that rule is satisfied: placeholders `{title}`, `{body}`, `{package}` expand to the notification fields, `{1}`..`{9}` expand to regular-expression capture groups of the rule pattern matched against the rule target (empty when the matcher is not REGEX or the group did not participate), `{{`/`}}` escape literal braces, and unknown `{tokens}` are kept literally; the message is taken from the FIRST satisfied rule that declares a format (list order, mirroring FR-010 icon resolution), falls back to the default `title: body` when none does or when the rendered result is empty, and the rendered message is truncated to 120 characters; the rule editor MUST expose the field with live length validation
- **FR-018**: The main screen, the workbench and the log screen MUST share a bottom navigation bar with three destinations - Home (main), Notifications (workbench), Logs - where tapping a tab opens its screen without stacking duplicate instances, and the main screen's standalone "View logs" / "Notification test" buttons MUST be removed (their functions move to the tabs)

### Key Entities *(include if feature involves data)*

- **MatchRule** (extended): target, matcher, pattern, expectation, icon override (FR-010), **format template (FR-017, optional)**
- **AppSettings.autoConnectSuspended**: persisted boolean gating all automatic BLE connects (FR-011)
- **WeatherStatus** (extended): `sentSummaryLine`, `sentPayloadHex`, `sentLatitude`, `sentLongitude` (FR-013/FR-014)
- **LocationFix**: rounded to 2 decimals before use (FR-014)

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-005**: With zero rules, 20 generated notifications produce 0 BLE notification writes while the workbench history grows by 20 entries
- **SC-006**: After creating one matching rule, subsequent matching notifications reach the display and non-matching ones do not (verified via diagnostics log hex dumps), and the rule is still present after an app restart
- **SC-007**: After tapping Disconnect, the connection status is Disconnected, no scheduled job reconnects within one full time-sync interval (10 min), and Sync now restores the connection and drains the queue
- **SC-008**: A tapped log line pastes into any other app with identical text
- **SC-009**: The hex line shown on the weather card is byte-identical to the `WEATHER_UPDATE` payload in the diagnostics log, and the OWM query's `lat`/`lon` equal the displayed (rounded) coordinates

## Assumptions

- **Manual resend stays gate-exempt** (user decision pending): the workbench resend button sends the selected entry regardless of rules, because it is an explicit test action; rules still provide its icon/format
- **Reconnect is explicit**: after a manual disconnect, only "Sync now" and "Select display" re-enable auto-connect; there is no timer-based re-enable
- **While suspended**, scheduled time-sync and weather jobs are skipped (and logged) but keep rescheduling; weather is neither fetched nor transmitted during suspension
- **Rule storage** is JSON in SharedPreferences (user decision) - no Room/SQLite; the existing Gson (transitive via converter-gson, declared explicitly) serializes the list; history stays session-scoped (002 research R2 unchanged)
- **Format cap 120 chars**, unknown placeholders kept literally, empty render falls back to the default message (implementation detail pinned here so contract C4 can reference it)
- **Bottom navigation uses the existing multi-Activity structure** (shared menu + `FLAG_ACTIVITY_REORDER_TO_FRONT`) instead of a single-Activity/Fragment refactor - cheapest change that delivers the request (constitution V)
- **No BLE protocol changes**: all existing payload contracts (notification, time, weather) are untouched; FR-013 only *displays* the already-defined bytes
- **Gates unchanged**: `testDebugUnitTest`, `compileDebugAndroidTestKotlin`, `lintDebug`, `detekt`, `ktlintCheck`, `assembleDebug`
