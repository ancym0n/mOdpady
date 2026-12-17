package pl.modpady.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pl.modpady.app.data.local.dao.CalendarMappingDao
import pl.modpady.app.data.local.dao.LocationDao
import pl.modpady.app.data.local.dao.PickupEventDao
import pl.modpady.app.data.local.dao.ScheduleChangeDao
import pl.modpady.app.data.local.dao.SyncLogDao
import pl.modpady.app.data.local.entity.CalendarMappingEntity
import pl.modpady.app.data.local.entity.LocationEntity
import pl.modpady.app.data.local.entity.PickupEventEntity
import pl.modpady.app.data.local.entity.ScheduleChangeEntity
import pl.modpady.app.data.local.entity.SyncLogEntity

@Database(
    entities = [
        LocationEntity::class,
        PickupEventEntity::class,
        ScheduleChangeEntity::class,
        SyncLogEntity::class,
        CalendarMappingEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun pickupEventDao(): PickupEventDao
    abstract fun scheduleChangeDao(): ScheduleChangeDao
    abstract fun syncLogDao(): SyncLogDao
    abstract fun calendarMappingDao(): CalendarMappingDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_3: Migration = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Schema v1 and v3 are identical
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `locations_new` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `postalCode` TEXT NOT NULL,
                        `streetAddress` TEXT NOT NULL,
                        `district` TEXT NOT NULL,
                        `officialFullName` TEXT,
                        `addressPointId` TEXT,
                        `latitude` REAL,
                        `longitude` REAL,
                        `sortOrder` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `onDemandCsv` TEXT NOT NULL,
                        `lastSyncedAtEpochMs` INTEGER,
                        `lastSyncError` TEXT,
                        `scheduleHorizonEndIso` TEXT,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `locations_new` (
                        `id`, `name`, `postalCode`, `streetAddress`, `district`,
                        `officialFullName`, `addressPointId`, `latitude`, `longitude`,
                        `sortOrder`, `enabled`, `onDemandCsv`, `lastSyncedAtEpochMs`,
                        `lastSyncError`, `scheduleHorizonEndIso`, `createdAtEpochMs`, `updatedAtEpochMs`
                    )
                    SELECT
                        `id`, `name`, `postalCode`, `streetAddress`, `district`,
                        `officialFullName`, `addressPointId`, `latitude`, `longitude`,
                        `sortOrder`, `enabled`, `onDemandCsv`, `lastSyncedAtEpochMs`,
                        `lastSyncError`, `scheduleHorizonEndIso`, `createdAtEpochMs`, `updatedAtEpochMs`
                    FROM `locations`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `locations`")
                db.execSQL("ALTER TABLE `locations_new` RENAME TO `locations`")
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "modpady.db",
                )
                    .addMigrations(MIGRATION_1_3, MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
