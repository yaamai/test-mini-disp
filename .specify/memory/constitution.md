# smaclo Constitution

## Core Principles

### I. Observability
All BLE operations MUST be logged via AppLogger with hex payload dumps.
The in-app diagnostics log MUST remain available for field validation.

### II. Single-Display Scope
One display per smartphone, one user per install (v1). No multi-user,
no database (SharedPreferences only), no server component.

### III. Test-First (NON-NEGOTIABLE)
Tests are written first and MUST fail before implementation (red-green-refactor).
Protocol encoders, validators, and managers ship with failing-first tests.

### IV. Integration & Contract Testing
contracts/ble-contracts.md is the single source of truth for byte-level
behavior. Any payload change updates the contract doc AND its contract
tests in the same change. Tests MUST include an instrumented integration
path (FakeBleTransport fallback when hardware is absent).

### V. Simplicity
YAGNI: no unnecessary dependencies or abstractions. Each feature MUST be
testable without hardware.

## Additional Constraints

- **Protocol Fixed**: BLE commands MUST use the display's fixed protocol
  (10-byte time / 12+ byte notification / 7-byte weather) — never arbitrary
  BLE structures.
- minSdk 26; exact alarms MUST fall back to inexact when permission is revoked.
- No secrets committed; API keys stay placeholders in the repository.

## Development Workflow & Quality Gates

- Gates before validation sign-off: `testDebugUnitTest`, `lintDebug`,
  `detekt`, `ktlintCheck` — all green.
- FR changes MUST update tasks.md in the same change (spec↔tasks traceability).

## Governance

Constitution supersedes other practices. Amendments require updating this file
explicitly and re-running /speckit.analyze.

**Version**: 1.0.0 | **Ratified**: 2026-10-17 | **Last Amended**: 2026-10-17
