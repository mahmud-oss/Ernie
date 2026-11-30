package com.example.todo.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Task::class, DailyTask::class, DailyCompletion::class, FocusDay::class],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    abstract fun focusDao(): FocusDao

    companion object {
        /** Adds focus-session history. Migrated rather than wiped, to keep existing to-dos. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `focus_days` (" +
                        "`date` INTEGER NOT NULL, " +
                        "`count` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`date`))",
                )
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "todo.db",
                )
                    .addMigrations(MIGRATION_2_3)
                    // v1 -> v2 changed the schema before any release; wipe old dev data.
                    .fallbackToDestructiveMigration()
                    .build().also { instance = it }
            }
    }
}
