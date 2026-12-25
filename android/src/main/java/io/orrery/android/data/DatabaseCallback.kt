package io.orrery.android.data

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

class DatabaseCallback : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) = installDefaultsAndGuards(db)

    override fun onOpen(db: SupportSQLiteDatabase) {
        // Applies append-only protections to installations created by earlier releases.
        installDefaultsAndGuards(db)
    }

    private fun installDefaultsAndGuards(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('loan_days','14')")
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('fine_per_day_paise','500')")
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('max_renewals','1')")
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('theme','dark')")
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('accent','crimson')")
        db.execSQL("INSERT OR IGNORE INTO settings(setting_key, setting_value) VALUES ('notifications_enabled','false')")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_active_member_book ON loans(member_id,book_id) WHERE returned_on IS NULL")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS books_copy_floor
            BEFORE UPDATE OF total_copies ON books
            WHEN NEW.total_copies < (SELECT COUNT(*) FROM loans WHERE book_id=OLD.id AND returned_on IS NULL)
            BEGIN SELECT RAISE(ABORT,'copy count is lower than active loans'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS loans_issue_guard
            BEFORE INSERT ON loans
            WHEN (SELECT active FROM members WHERE id=NEW.member_id)<>1
              OR (SELECT archived FROM books WHERE id=NEW.book_id)<>0
              OR (SELECT COUNT(*) FROM loans WHERE book_id=NEW.book_id AND returned_on IS NULL)
                 >= (SELECT total_copies FROM books WHERE id=NEW.book_id)
            BEGIN SELECT RAISE(ABORT,'member or book is unavailable for issue'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS loans_return_once
            BEFORE UPDATE OF returned_on ON loans
            WHEN OLD.returned_on IS NOT NULL AND NEW.returned_on IS NOT OLD.returned_on
            BEGIN SELECT RAISE(ABORT,'returned loans cannot be reopened'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS fine_payment_limit
            BEFORE INSERT ON fine_payments
            WHEN (SELECT returned_on FROM loans WHERE id=NEW.loan_id) IS NULL
              OR NEW.amount_paise<=0
              OR NEW.amount_paise+COALESCE((SELECT SUM(amount_paise) FROM fine_payments WHERE loan_id=NEW.loan_id),0)
                 >(SELECT fine_paise FROM loans WHERE id=NEW.loan_id)
            BEGIN SELECT RAISE(ABORT,'payment exceeds a returned loan fine'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS audit_log_no_update
            BEFORE UPDATE ON audit_log
            BEGIN SELECT RAISE(ABORT,'ORRERY audit history is append-only'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS audit_log_no_delete
            BEFORE DELETE ON audit_log
            BEGIN SELECT RAISE(ABORT,'ORRERY audit history is append-only'); END""")
    }
}
