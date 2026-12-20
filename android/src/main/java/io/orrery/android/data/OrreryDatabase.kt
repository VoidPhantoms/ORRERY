package io.orrery.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.orrery.android.data.entity.*

@Database(
    entities = [Book::class, Member::class, Loan::class, FinePayment::class, Setting::class, AuditEntry::class],
    version = 1,
    exportSchema = true
)
abstract class OrreryDatabase : RoomDatabase() {
    abstract fun dao(): OrreryRepositoryDao

    companion object {
        @Volatile private var instance: OrreryDatabase? = null
        fun get(context: Context): OrreryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, OrreryDatabase::class.java, "orrery.db")
                .addCallback(DatabaseCallback())
                .build().also { instance = it }
        }
    }
}
