package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [WatchEntryEntity::class, DetectionEntity::class, SeenDeviceEntity::class, ResolvedNameEntity::class, ResolvedModelEntity::class, SensorReadingEntity::class, SensorRuleEntity::class], version = 5, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchEntryDao(): WatchEntryDao
    abstract fun detectionDao(): DetectionDao
    abstract fun seenDeviceDao(): SeenDeviceDao
    abstract fun resolvedNameDao(): ResolvedNameDao
    abstract fun sensorDao(): SensorDao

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

        /** Adds the seen-devices table. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `seen_devices` (" +
                        "`address` TEXT NOT NULL, " +
                        "`name` TEXT, " +
                        "`title` TEXT, " +
                        "`firstSeenMillis` INTEGER NOT NULL, " +
                        "`lastSeenMillis` INTEGER NOT NULL, " +
                        "`minRssi` INTEGER NOT NULL, " +
                        "`maxRssi` INTEGER NOT NULL, " +
                        "`visits` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`address`))",
                )
            }
        }

        /** Adds saved device names, sensor history and sensor alert rules. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `resolved_names` (`address` TEXT NOT NULL, `name` TEXT NOT NULL, `timeMillis` INTEGER NOT NULL, PRIMARY KEY(`address`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sensor_readings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`address` TEXT NOT NULL, `kind` TEXT NOT NULL, `value` REAL NOT NULL, `timeMillis` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sensor_readings_address_kind_timeMillis` ON `sensor_readings` (`address`, `kind`, `timeMillis`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sensor_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`address` TEXT NOT NULL, `deviceLabel` TEXT NOT NULL, `kind` TEXT NOT NULL, `op` TEXT NOT NULL, " +
                        "`threshold` REAL NOT NULL, `enabled` INTEGER NOT NULL)",
                )
            }
        }

        /** Adds model numbers read from devices. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `resolved_models` (`address` TEXT NOT NULL, `model` TEXT NOT NULL, `timeMillis` INTEGER NOT NULL, PRIMARY KEY(`address`))")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "devicealert.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}
