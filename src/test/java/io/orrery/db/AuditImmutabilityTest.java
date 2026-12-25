package io.orrery.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditImmutabilityTest {
    @TempDir
    Path directory;

    @Test
    void auditHistoryRejectsUpdatesAndDeletes() throws Exception {
        SqliteDatabase database = new SqliteDatabase(directory.resolve("orrery.db"));
        database.initialize();

        try (var connection = database.openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO audit_log(action, entity_type, details)
                    VALUES ('test-entry', 'system', 'append-only check')
                    """);
            assertThrows(SQLException.class, () -> statement.executeUpdate(
                    "UPDATE audit_log SET details='changed' WHERE action='test-entry'"));
            assertThrows(SQLException.class, () -> statement.executeUpdate(
                    "DELETE FROM audit_log WHERE action='test-entry'"));
        }
    }
}
