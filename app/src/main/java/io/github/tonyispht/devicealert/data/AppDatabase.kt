package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [WatchEntryEntity::class, DetectionEntity::class], version = 2, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchEntryDao(): WatchEntryDao
    abstract fun detectionDao(): DetectionDao

    companion object {
        /** Adds the detection history table. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `detections` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timeMillis` INTEGER NOT NULL, " +
                        "`entryId` INTEGER NOT NULL, " +
                        "`label` TEXT NOT NULL, " +
                        "`address` TEXT NOT NULL, " +
                        "`advertisedName` TEXT, " +
                        "`rssi` INTEGER NOT NULL)",
                )
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "devicealert.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
