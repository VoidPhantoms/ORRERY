# ORRERY cross-platform data compatibility

Android uses the desktop-compatible `orrery.db` SQLite schema and the Room entities mirror the desktop tables:

- `books`: ISBN, title, author, publisher, category, shelf, copy counts and archive state.
- `members`: member code, profile data and active state.
- `loans`: book and member references, issue/due/return dates, fine paise and renewals.
- `fine_payments`, `settings`, `audit_log`: circulation payments, policy and local audit history.

Android imports and exports a versioned JSON backup format. Export produces:

```json
{
  "format": "orrery-library-backup",
  "version": 1,
  "books": [],
  "members": [],
  "loans": [],
  "finePayments": [],
  "settings": {}
}
```

`finePayments` may be omitted in version 1 and is treated as an empty list. Payment records identify their returned loan by ISBN, member code and issue date. Filenames should end in `.json`. A restore validates references, duplicate records, circulation counts and payment totals, then replaces library tables in one SQLite transaction only after an explicit confirmation.

The desktop can consume the same JSON when the desktop importer is implemented or in a future release; the format is intentionally independent of the SQLite file layout. Raw desktop SQLite backup files remain desktop-compatible snapshots and are not auto-imported into Android.
