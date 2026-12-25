# ORRERY cross-platform data compatibility

Android uses the desktop-compatible `orrery.db` SQLite schema and the Room entities mirror the desktop tables:

- `books`: ISBN, title, author, publisher, category, shelf, copy counts and archive state.
- `members`: student ID, name, email/phone, class, section and active state.
- `loans`: book and student references, issue/due/return dates, fine paise, renewals and issue-time student name/class/section snapshots.
- `fine_payments`, `settings`, `audit_log`: circulation payments, policy and local audit history.

Android imports and exports a versioned JSON backup format. Export produces:

```json
{
  "format": "orrery-library-backup",
  "version": 1,
  "books": [],
  "members": [{ "className": "Class 8", "section": "A" }],
  "loans": [{ "studentNameSnapshot": "Student name", "classSnapshot": "Class 8", "sectionSnapshot": "A" }],
  "finePayments": [],
  "settings": {}
}
```

`finePayments` may be omitted in version 1 and is treated as an empty list. The added `className`, `section`, `studentNameSnapshot`, `classSnapshot` and `sectionSnapshot` JSON properties are optional in older version-1 backups; missing properties default to empty strings. New backups include them. Legacy loans keep their recorded student name and show class/section as not recorded if the older data never captured it. Payment records identify their returned loan by ISBN, member code and issue date. Filenames should end in `.json`. A restore validates references, duplicate records, circulation counts and payment totals, then replaces library tables in one SQLite transaction only after an explicit confirmation.

The desktop can consume the same JSON when the desktop importer is implemented or in a future release; the format is intentionally independent of the SQLite file layout. Raw desktop SQLite backup files remain desktop-compatible snapshots and are not auto-imported into Android.


## Audit history and restore scope

The Android JSON backup contains catalogue, student, loan, fine-payment and settings data; it does not package the append-only audit ledger. Restoring a JSON backup retains the destination device's existing audit ledger and appends a `backup-restored` event. Moving data to another device therefore does not move the source device's audit history. Do not use this JSON format as the sole cross-device institutional audit archive.
