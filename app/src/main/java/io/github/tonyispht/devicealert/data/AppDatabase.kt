package io.github.tonyispht.devicealert.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [WatchEntryEntity::class, DetectionEntity::class, SeenDeviceEntity::class, DeviceDayEntity::class, ResolvedNameEntity::class, ResolvedModelEntity::class, SensorReadingEntity::class, SensorRuleEntity::class, SpotEntity::class], version = 8, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun spotDao(): SpotDao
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

        /**
         * Turns the seen-devices cache into the device collection: new columns on seen_devices and the device_days
         * history table. Existing rows are kept; their days seen and sightings are filled in from what they stored.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `readName` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `model` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `vendor` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `type` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `category` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `addressKind` TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `daysSeen` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `sightings` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `peakAtOnce` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `clueMfr` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `clueServices` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `notes` TEXT")
                db.execSQL("ALTER TABLE `seen_devices` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `device_days` (`address` TEXT NOT NULL, `day` INTEGER NOT NULL, " +
                        "`sightings` INTEGER NOT NULL, `maxRssi` INTEGER NOT NULL, PRIMARY KEY(`address`, `day`))",
                )
                backfill(db, java.util.TimeZone.getDefault())
            }

            /** Fills in what the old rows allow: the first and last day, visits as sightings, and address kind from the address. */
            fun backfill(db: SupportSQLiteDatabase, zone: java.util.TimeZone) {
                val rows = ArrayList<Array<Any>>()
                db.query("SELECT `address`, `firstSeenMillis`, `lastSeenMillis`, `maxRssi`, `visits` FROM `seen_devices`").use { c ->
                    while (c.moveToNext()) rows += arrayOf(c.getString(0), c.getLong(1), c.getLong(2), c.getInt(3), c.getInt(4))
                }
                for (r in rows) {
                    val address = r[0] as String
                    val first = r[1] as Long
                    val last = r[2] as Long
                    val rssi = r[3] as Int
                    val visits = r[4] as Int
                    val d1 = io.github.tonyispht.devicealert.core.CollectionMerge.dayNumber(first, zone.getOffset(first).toLong())
                    val d2 = io.github.tonyispht.devicealert.core.CollectionMerge.dayNumber(last, zone.getOffset(last).toLong())
                    val kind = if (io.github.tonyispht.devicealert.core.AppleGrouping.isRandomAddress(address)) "RANDOM" else "PUBLIC"
                    db.execSQL(
                        "UPDATE `seen_devices` SET `daysSeen` = ?, `sightings` = ?, `addressKind` = ? WHERE `address` = ?",
                        arrayOf<Any>(if (d1 == d2) 1 else 2, visits, kind, address),
                    )
                    db.execSQL(
                        "INSERT OR IGNORE INTO `device_days` (`address`, `day`, `sightings`, `maxRssi`) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(address, d2, visits, rssi),
                    )
                    if (d1 != d2) db.execSQL(
                        "INSERT OR IGNORE INTO `device_days` (`address`, `day`, `sightings`, `maxRssi`) VALUES (?, ?, ?, ?)",
                        arrayOf<Any>(address, d1, 1, rssi),
                    )
                }
            }
        }

        /** Why an alert fired, so History can explain it. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `detections` ADD COLUMN `kind` TEXT")
                db.execSQL("ALTER TABLE `detections` ADD COLUMN `why` TEXT")
                db.execSQL("ALTER TABLE `detections` ADD COLUMN `keys` TEXT")
            }
        }

        /** Where devices were heard, for the map. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `device_spots` (`address` TEXT NOT NULL, `cellLat` INTEGER NOT NULL, " +
                        "`cellLon` INTEGER NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `rssi` INTEGER NOT NULL, " +
                        "`name` TEXT, `firstMillis` INTEGER NOT NULL, `lastMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`address`, `cellLat`, `cellLon`))",
                )
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "devicealert.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .build()
    }
}
