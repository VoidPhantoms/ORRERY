package io.orrery.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public final class SqliteDatabase {
    private static final int CURRENT_SCHEMA_VERSION = 3;

    private final Path file;

    public SqliteDatabase(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    public Path file() {
        return file;
    }

    public void initialize() throws SQLException, IOException {
        Files.createDirectories(file.getParent());
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS schema_version (
                            version INTEGER PRIMARY KEY,
                            applied_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                        )
                        """);
                boolean applied;
                try (var result = statement.executeQuery(
                        "SELECT 1 FROM schema_version WHERE version = 1")) {
                    applied = result.next();
                }
                if (!applied) executeMigration(statement, 1, "/db/migration/V1__initial_schema.sql");
                boolean auditMigrationApplied;
                try (var result = statement.executeQuery("SELECT 1 FROM schema_version WHERE version = 2")) {
                    auditMigrationApplied = result.next();
                }
                if (!auditMigrationApplied) executeMigration(statement, 2, "/db/migration/V2__audit_integrity.sql");
                boolean schoolMigrationApplied;
                try (var result = statement.executeQuery("SELECT 1 FROM schema_version WHERE version = 3")) {
                    schoolMigrationApplied = result.next();
                }
                if (!schoolMigrationApplied) executeMigration(statement, 3, "/db/migration/V3__school_student_identity.sql");
                connection.commit();
            } catch (Exception exception) {
                connection.rollback();
                if (exception instanceof SQLException sqlException) {
                    throw sqlException;
                }
                if (exception instanceof IOException ioException) {
                    throw ioException;
                }
                throw new SQLException("Unable to apply database migration", exception);
            }
        }
        restrictPermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
    }

    private void executeMigration(Statement statement, int version, String resource)
            throws SQLException, IOException {
        String migration;
        try (var input = getClass().getResourceAsStream(resource)) {
            if (input == null) throw new IOException("Database migration " + version + " is missing");
            migration = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        for (String sql : splitStatements(migration)) statement.execute(sql);
        statement.executeUpdate("INSERT INTO schema_version(version) VALUES (" + version + ")");
    }

    private static void restrictPermissions(Path path,
            java.util.Set<java.nio.file.attribute.PosixFilePermission> permissions) {
        try {
            if (Files.exists(path)) Files.setPosixFilePermissions(path, permissions);
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            // Filesystems without POSIX permissions rely on operating-system account isolation.
        }
    }

    public Connection openConnection() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA journal_mode = DELETE");
        }
        return connection;
    }

    public void backupTo(Path destination) throws SQLException, IOException {
        Path target = destination.toAbsolutePath().normalize();
        if (target.equals(file) || (Files.exists(target) && Files.exists(file) && Files.isSameFile(target, file))) {
            throw new IllegalArgumentException("Backup destination must differ from the live database");
        }
        Files.createDirectories(target.getParent());
        Files.deleteIfExists(target);
        String escaped = target.toString().replace("'", "''");
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("VACUUM INTO '" + escaped + "'");
        }
        restrictPermissions(target, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
    }

    public void restoreFrom(Path source) throws SQLException, IOException {
        Path backup = source.toAbsolutePath().normalize();
        if (!Files.isRegularFile(backup) || backup.equals(file) ||
                (Files.exists(file) && Files.isSameFile(backup, file))) {
            throw new IllegalArgumentException("Choose a separate, existing database backup");
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + backup);
             Statement statement = connection.createStatement();
             var result = statement.executeQuery("PRAGMA integrity_check")) {
            if (!result.next() || !"ok".equalsIgnoreCase(result.getString(1))) {
                throw new SQLException("The selected backup failed its integrity check");
            }
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + backup);
             Statement statement = connection.createStatement();
             var result = statement.executeQuery(
                     "SELECT COUNT(*) FROM schema_version WHERE version = 1")) {
            if (!result.next() || result.getInt(1) != 1) {
                throw new SQLException("The selected database is not a supported ORRERY backup");
            }
        } catch (SQLException exception) {
            throw new SQLException("The selected database is not a supported ORRERY backup", exception);
        }
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + backup);
             Statement statement = connection.createStatement();
             var result = statement.executeQuery("SELECT COALESCE(MAX(version), 0) FROM schema_version")) {
            if (!result.next() || result.getInt(1) > CURRENT_SCHEMA_VERSION) {
                throw new SQLException("The selected backup was created by a newer ORRERY version");
            }
        }
        Files.createDirectories(file.getParent());
        Path staged = file.resolveSibling(file.getFileName() + ".restore-" + java.util.UUID.randomUUID());
        try {
            Files.copy(backup, staged);
            try {
                Files.move(staged, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(staged, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            restrictPermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            initialize();
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static java.util.List<String> splitStatements(String script) {
        java.util.List<String> statements = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean singleQuoted = false;
        boolean doubleQuoted = false;
        for (int i = 0; i < script.length(); i++) {
            char character = script.charAt(i);
            if (character == '\'' && !doubleQuoted) {
                if (singleQuoted && i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                    current.append(character).append(script.charAt(++i));
                    continue;
                }
                singleQuoted = !singleQuoted;
            } else if (character == '"' && !singleQuoted) {
                if (doubleQuoted && i + 1 < script.length() && script.charAt(i + 1) == '"') {
                    current.append(character).append(script.charAt(++i));
                    continue;
                }
                doubleQuoted = !doubleQuoted;
            }
            if (character == ';' && !singleQuoted && !doubleQuoted) {
                String sql = current.toString().trim();
                boolean trigger = sql.matches("(?is)^CREATE\\s+TRIGGER\\b.*");
                if (!trigger || sql.matches("(?is).*\\bEND\\s*$")) {
                    if (!sql.isEmpty()) {
                        statements.add(sql);
                    }
                    current.setLength(0);
                } else {
                    current.append(character);
                }
            } else {
                current.append(character);
            }
        }
        String remaining = current.toString().trim();
        if (!remaining.isEmpty()) {
            statements.add(remaining);
        }
        return statements;
    }
}
