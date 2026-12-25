# ORRERY Security and Quality Review

**Date:** 25 December 2026  
**Base revision:** `781b97b0e39494fc79c5c7f1004e846f3dae8730`  
**Scope:** JavaFX/SQLite desktop and Kotlin/Compose/Room Android source, data access, migrations, exports, backups/restores, manifest, FileProvider, notifications and core user workflows.

## Findings and remediations

| ID | Severity | Finding | Status |
|---|---|---|---|
| ORR-01 | Medium | Android inventory CSV accepted unescaped fields and formula-like values. | Fixed: common encoder quotes cells, doubles embedded quotes and neutralises formulas after leading whitespace/control characters. |
| ORR-02 | Medium | Student archival checked open loans outside the state-change transaction. | Fixed: guard and state update now share one Room transaction. |
| ORR-03 | Low | Search and archive-filter state leaked between catalogue, student and circulation screens. | Fixed: independent filters; issue pickers and reports use complete data. |
| ORR-04 | Low | Small displays could clip forms/settings and invalid numeric settings silently used defaults. | Fixed: scrollable forms/settings, numeric keyboards and explicit invalid-input messages. |
| ORR-05 | Low | A plaintext temporary backup could remain cached after export. | Fixed: unique staging file is removed in a finally block. |
| ORR-06 | Low | Reports exported the current filtered view rather than the full library. | Fixed: full independent report data streams. |
| ORR-07 | Low | Independent review caught a duplicate restore audit entry introduced by the first patch. | Fixed before final validation: retain the existing single transactional backup-restored entry. |
| ORR-08 | Medium | Database and Android JSON backups are not application-layer encrypted. | Residual risk documented. |
| ORR-09 | Medium | Offline single-device mode has no app sign-in or role-based access. | Product/deployment limitation documented. |
| ORR-10 | Medium | Local append-only triggers are not cryptographic tamper evidence against device owner/root/admin. | Boundary documented. |

## Positive controls observed

- Android manifest omits INTERNET, disables Auto Backup and exposes only the launcher Activity.
- FileProvider is non-exported and limited to `cache/exports/`.
- Core SQL uses bound parameters and transaction boundaries; archive guard is now atomic with its write.
- Android JSON restore limits file size and record counts and validates relationships before one transaction.
- Desktop SQLite enables foreign keys and sets owner-only database-file permissions where supported.

## Verification limits

The preceding revision passed desktop Maven verify and successfully packaged Linux DEB, Windows MSI and macOS DMG. Android project validation and main Kotlin source compilation passed, but Android unit assertions did not run because Maven Central returned HTTP 429 while resolving JUnit/coroutines-test. This revision adds regression tests for CSV encoding and student-field validation, and CI retries only explicit HTTP 429 dependency failures. Physical-device/emulator, dynamic penetration, rooted-device and cryptographic at-rest tests have not been performed.

Before real student data is entered, use a strongly locked/encrypted device and store backups privately. Shared devices need authenticated accounts and role-based access.
