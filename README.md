# ORRERY

**ORRERY** is an offline-first desktop library system built with Java 21, JavaFX and SQLite. Catalogue, member, circulation and report data stay on the local device; the application does not require an account, API key, server or network connection at runtime.

![ORRERY dashboard](docs/images/orrery-dashboard.png)

The catalogue view:

![ORRERY catalogue](docs/images/orrery-catalogue.png)

## What it does

- **Observatory:** live inventory, available copies, active borrowers, overdue loans, accrued/unpaid fines, 14-day circulation activity and popular titles.
- **Catalogue:** ISBN-10/13 validation, duplicate protection, copy counts, local cover paths, combined search, category filters, sorting, archive/restore and safe deletion.
- **Students:** unique admission/student IDs, full name, required class and section, contact details, active/inactive status, search and borrowing history.
- **Circulation:** issue books to registered students, automatically record the student's name, class and section at issue time, renew and return; configurable due dates; daily INR fines; partial/final fine payments; and transaction history.
- **Reports:** inventory, borrowing, overdue, fine, class/section-aware student activity and audit reports; UTF-8 CSV export and printing.
- **System:** configurable circulation policy, dark/light appearance, four selectable accent palettes, SQLite backup/restore with integrity checks, and append-only local audit history.
- **Android Observatory:** animated 14-day issue/return graph, circulation attention indicators and responsive inventory metrics.
- **Offline reminders (Android):** opt-in daily local notifications for overdue and soon-due loans. These are device-scheduled alerts, not remote push notifications.

Loan defaults are 14 days, ₹5 per overdue day and one renewal. Change them in **System**. Fines are calculated per calendar day after the due date; returning on the due date incurs no fine.
For a guided preview, **System → Load demonstration data** adds a small sample collection and circulation history to an otherwise empty library. It is an explicit action and cannot be loaded over existing records.

## Run from source

Install a JDK 21 and Maven 3.9 or newer, then:

```sh
mvn test
mvn javafx:run
```

Build the executable application jar with:

```sh
mvn package
java -jar target/orrery-1.0.0.jar
```

The app creates its database on first launch. Set `-Dorrery.home=/path/to/data` to choose another data directory; by default it uses `~/.orrery/orrery.db` (or the equivalent home directory on Windows/macOS). Book-cover images are referenced by local file path.

## Desktop controls

- `Ctrl+K` / `⌘K`: command palette with local book/member search and navigation.
- `Ctrl+N`: add a catalogue title or member from the corresponding screen; otherwise opens Circulation.
- `Esc`: collapse/expand the navigation rail.
- Tables and the window resize with the available desktop space. Use **System** to switch between dark/light appearance and select one of five accents: crimson, teal, cyan, amber or rose.

## Build and installation

`jpackage` builds a self-contained native package on the matching operating-system runner:

| Platform | Package |
| --- | --- |
| Linux | `.deb` |
| Windows | `.msi` |
| macOS | `.dmg` |

The supplied purple-and-white library mark is used in the desktop sidebar/window and Android launcher/app bar. The desktop packaging workflow derives native PNG, ICO and ICNS assets from the same source image using the JDK, then embeds the matching icon in Linux, Windows and macOS installers.

The GitHub Actions workflow runs tests, builds each desktop installer and self-contained desktop app bundle, and produces the Android APK plus Android App Bundle. Once every platform build succeeds, a final CI job assembles them into one `ORRERY-CI-Distributions-vX.Y.Z.zip` artifact. It contains Android APK/AAB files, Linux/Windows/macOS installers, and the matching desktop app bundles, with a SHA-256 checksum list. Individual artifacts remain available separately in the same workflow run. Push a version tag such as `v1.0.0` to attach the complete bundle and the individual installer/APK/AAB files to a GitHub Release. Android release APK/AAB files appear only when release-signing secrets are configured; otherwise the Android outputs are clearly marked debug builds. Desktop packages are not code-signed/notarized by this workflow; macOS may display its standard first-launch Gatekeeper confirmation.

The platform packages include a Java runtime. From a checkout, use `mvn verify` to run tests and build. To package locally, run Maven on the target operating system and use `jpackage` with the shaded jar in `target/`.

## Data safety

The SQLite database is local. Critical circulation and settings changes use database transactions and foreign-key constraints. Audit entries are append-only through normal SQL access. Desktop database directories and backups receive owner-only POSIX permissions where supported; Android data remains in the app sandbox and Android Auto Backup is disabled. Books or members with circulation history cannot be permanently removed; archive them instead. **System → Create backup** produces a consistent SQLite snapshot. Restore validates the selected database before replacing the current file.

These controls improve tamper resistance; they cannot stop a device owner, rooted device, administrator or someone with direct filesystem access from editing or replacing local database files. See [Security model](docs/SECURITY_MODEL.md).

Database migrations live in `src/main/resources/db/migration`. Application services own validation and business rules; repository code owns prepared SQL and transaction boundaries. UI operations that access the database run on a dedicated worker thread.

## Project map

```text
src/main/java/io/orrery/
  db/          SQLite connection, schema initialization and prepared repositories
  domain/      Library records and command inputs
  service/     Validation, circulation rules and CSV export
  ui/          JavaFX application, navigation and views
src/main/resources/
  db/migration/
  io/orrery/ui/orrery.css
src/test/java/  service and database integration tests
tools/          JDK-only platform icon packager
docs/           architecture and screenshots
.github/workflows/build-and-release.yml
```

See [Architecture](docs/ARCHITECTURE.md) for data flow, invariants and packaging details.

## Android native edition

The Android application is in [`android/`](android/) and uses Kotlin, Jetpack Compose, Material 3, AndroidX, Room and Gradle Kotlin DSL. It is fully offline and maintains the desktop-compatible catalogue, student class/section, issue-time student identity, circulation, settings and audit data model. JSON backups are documented in [DATA_COMPATIBILITY.md](docs/DATA_COMPATIBILITY.md).

Build locally with JDK 17 and Android SDK 36:

```sh
./gradlew :android:assembleDebug
./gradlew :android:bundleDebug
./gradlew :android:testDebugUnitTest :android:lintDebug
```

The Android CI artifact includes `ORRERY-Android-v1.0.0-debug.apk` (installable debug APK) and `ORRERY-Android-v1.0.0-debug.aab` (debug App Bundle). Release APK/AAB files are included only when all four repository release-signing secrets are configured; otherwise the workflow clearly identifies the outputs as debug builds. Gradle's module output filenames can vary, so CI discovers the generated files instead of assuming fixed module paths.
