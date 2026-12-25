package io.orrery.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.orrery.android.data.entity.*

@Database(
    entities = [Book::class, Member::class, Loan::class, FinePayment::class, Setting::class, AuditEntry::class],
    version = 2,
    exportSchema = true
)
abstract class OrreryDatabase : RoomDatabase() {
    abstract fun dao(): OrreryRepositoryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE members ADD COLUMN class_name TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE members ADD COLUMN section TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE loans ADD COLUMN student_name_snapshot TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE loans ADD COLUMN class_snapshot TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE loans ADD COLUMN section_snapshot TEXT NOT NULL DEFAULT ''")
                db.execSQL("""
                    UPDATE loans
                    SET student_name_snapshot = COALESCE((SELECT full_name FROM members WHERE members.id=loans.member_id), ''),
                        class_snapshot = COALESCE((SELECT class_name FROM members WHERE members.id=loans.member_id), ''),
                        section_snapshot = COALESCE((SELECT section FROM members WHERE members.id=loans.member_id), '')
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_members_class_section ON members(class_name, section)")
            }
        }

        @Volatile private var instance: OrreryDatabase? = null
        fun get(context: Context): OrreryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, OrreryDatabase::class.java, "orrery.db")
                .addMigrations(MIGRATION_1_2)
                .addCallback(DatabaseCallback())
                .build().also { instance = it }
        }
    }
}
