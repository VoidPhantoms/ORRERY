-- Append-only audit history for normal application SQL access.
INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('accent', 'crimson');

CREATE TRIGGER IF NOT EXISTS audit_log_no_update
BEFORE UPDATE ON audit_log
BEGIN
    SELECT RAISE(ABORT, 'ORRERY audit history is append-only');
END;

CREATE TRIGGER IF NOT EXISTS audit_log_no_delete
BEFORE DELETE ON audit_log
BEGIN
    SELECT RAISE(ABORT, 'ORRERY audit history is append-only');
END;
