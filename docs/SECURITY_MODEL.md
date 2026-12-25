# ORRERY security and offline operation

## Local-first data flow

ORRERY stores catalogue, members, loans, settings and audit history locally in SQLite. The Android application does not request Android's INTERNET permission and does not rely on a server for library operations.

Android reminders use WorkManager and read the Room database on the device. They can run while the device is offline. These are scheduled local alerts, not remote push notifications. WorkManager is periodic and can be deferred by battery optimisation; Android 13 and later also requires the user to grant notification permission.

## Integrity controls

- Critical circulation and settings changes use transactions.
- SQLite constraints, foreign keys and triggers enforce inventory availability, active-loan uniqueness, return rules and fine-payment limits.
- Audit entries are append-only through normal app/database SQL access. Triggers reject UPDATE and DELETE against `audit_log`.
- Desktop database and backup files are set to owner-only POSIX permissions where supported. Parent folders and filesystems without POSIX permission support rely on operating-system account isolation.
- Android data stays in app-private storage, and Android Auto Backup is disabled. Explicit JSON export and restore remain available.
- Desktop restore stages the selected backup, applies supported migrations to the staged copy, checks SQLite integrity and foreign-key relationships, and only then replaces the live database. A failed migration leaves the original database untouched. Backups from a newer schema version are rejected.
- Android restore validates backup structure and relationships before applying the restore in one Room transaction.

## Security boundary

A local database cannot be made absolutely immutable against its device owner. A person with root/administrator access, direct filesystem access, a modified application build, or the ability to replace the database can still alter local records and database triggers. Append-only triggers protect audit history from ordinary in-app or SQL updates/deletes; they are not a cryptographic proof against a determined local administrator.

Offline mode also means there is no remote push channel, central server-side ledger, remote backup or multi-device conflict resolution. Those features require a trusted online service and authenticated sync design, intentionally outside this offline-first change.

## Operational guidance

1. Protect the device account with a screen lock and install OS security updates.
2. Keep manual backups in a separately access-controlled location.
3. Periodically verify that a backup can be restored.
4. For institutional or multi-user records requiring independent verification, use a separately controlled authoritative server or signed off-device audit archive. That is a different deployment model from this offline-only application.


## Explicit confidentiality limitations

The databases are **not encrypted at the application layer**. Android Room uses app-private storage; desktop SQLite relies on owner-only file permissions where supported. These measures reduce casual access but do not protect records after device/root/administrator compromise or when an exported backup is copied to an untrusted location. Android JSON backups are plaintext.

The offline single-device edition has no application sign-in or role-based access. Anyone who can unlock the device and open ORRERY can view and change local records. The student register can contain names, class/section and optional contact details; treat devices and exported backups as confidential school records.

Application-layer encryption requires a deliberate cross-platform key, unlock, recovery and migration design and is not represented as implemented. For shared devices or multiple staff, add authenticated identities and role-based permissions before collecting real student contact information.
