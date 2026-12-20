# ORRERY architecture

## Runtime shape

ORRERY is a single-user, offline-first JavaFX desktop application. Its runtime has four layers:

1. **Presentation (`ui`)** — JavaFX navigation, tables, dialogs, keyboard commands and status/error notifications. Presentation classes only call the application service; they do not issue SQL.
2. **Application and domain (`service`, `domain`)** — validation, ISBN checks, circulation decisions, date/fine calculations and typed records. `Clock` is injected into the service for deterministic date-boundary tests.
3. **Persistence (`db`)** — short-lived JDBC connections, SQLite schema creation/migration, parameterized SQL, transaction boundaries, audit entries, backups and restoration.
4. **Local data** — SQLite in the user's ORRERY home directory and optional cover images referenced by local paths.

The UI submits database work to one named, single-thread executor. This keeps JDBC and file operations off the JavaFX application thread and serializes database replacement during restore. Each repository operation opens/closes its own connection; connections enable foreign keys and a bounded busy timeout.

## Schema and invariants

`V1__initial_schema.sql` creates:

- `books`: unique ISBN, positive copy count, metadata and archive flag.
- `members`: unique member code and active flag.
- `loans`: book/member references, issue/due/return dates, fine in paise and renewal count.
- `fine_payments`: partial or final payments against returned loans.
- `settings`: borrowing days, daily fine in paise, renewal limit and appearance.
- `audit_log`: local record of operational changes.
- `schema_version`: applied schema version.

Critical loan issue, return, renew, payment and settings changes are transactional. Database constraints and triggers reinforce active-member status, non-archived title, copy availability, duplicate active member/title loans, one-way returns, and fine-payment limits. Returns calculate `max(0, days between due date and return date) × daily rate`. Active overdue fines accrue in the dashboard and overdue report; returned fines remain outstanding until paid. Loan history prevents destructive book/member deletion.

The SQLite backup uses `VACUUM INTO` to create a consistent snapshot. Restore checks SQLite integrity and ORRERY schema identity, copies the candidate to a staging file, and atomically replaces the live database where supported.

## Build and distribution

Maven dependency and plugin versions are pinned in `pom.xml`; the project targets Java 21. The shade plugin builds a runnable jar. GitHub Actions runs `mvn verify` on Linux, Windows and macOS runners, then invokes `jpackage` on the matching runner to produce `.deb`, `.msi` and `.dmg` packages. Each package includes a runtime image. Tag pushes (`v*`) publish the three artifacts as GitHub Release assets.

Packages are currently unsigned. Release signing/notarization requires platform certificates and secrets and is intentionally not simulated by the build.

## Verification

The automated integration suite uses temporary SQLite databases and a fixed clock. It exercises fresh schema creation, empty state, CRUD/search, duplicate and invalid inputs, issue/renew/return, copy availability, overdue fine calculation, partial payments, archival/removal rules, settings, persistence, and backup/restore validation. `CsvExporterTest` covers quoting and spreadsheet-formula injection mitigation.
