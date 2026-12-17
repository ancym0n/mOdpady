package pl.modpady.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import pl.modpady.app.data.local.entity.CalendarMappingEntity
import pl.modpady.app.data.local.entity.LocationEntity
import pl.modpady.app.data.local.entity.PickupEventEntity
import pl.modpady.app.data.local.entity.ScheduleChangeEntity
import pl.modpady.app.data.local.entity.SyncLogEntity

@Dao
interface LocationDao {
    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, createdAtEpochMs ASC")
    fun observeAll(): Flow<List<LocationEntity>>

    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, createdAtEpochMs ASC")
    suspend fun getAll(): List<LocationEntity>

    @Query("SELECT * FROM locations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocationEntity?

    @Query("SELECT COUNT(*) FROM locations")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM locations")
    suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocationEntity)

    @Update
    suspend fun update(entity: LocationEntity)

    @Query("DELETE FROM locations WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PickupEventDao {
    @Query(
        """
        SELECT * FROM pickup_events
        WHERE status = 'active' AND pickupDateIso >= :fromDateIso
        ORDER BY pickupDateIso ASC, fractionCode ASC
        """
    )
    fun observeActiveFrom(fromDateIso: String): Flow<List<PickupEventEntity>>

    @Query(
        """
        SELECT * FROM pickup_events
        WHERE status = 'active' AND pickupDateIso >= :fromDateIso
        ORDER BY pickupDateIso ASC, fractionCode ASC
        """
    )
    suspend fun getActiveFrom(fromDateIso: String): List<PickupEventEntity>

    @Query(
        """
        SELECT * FROM pickup_events
        WHERE locationId = :locationId AND status = 'active'
          AND pickupDateIso >= :startIso AND pickupDateIso <= :endIso
        ORDER BY pickupDateIso ASC
        """
    )
    suspend fun getActiveInHorizon(
        locationId: String,
        startIso: String,
        endIso: String,
    ): List<PickupEventEntity>

    @Query("SELECT logicalKey FROM pickup_events WHERE locationId = :locationId")
    suspend fun getAllLogicalKeysForLocation(locationId: String): List<String>

    @Query(
        """
        SELECT * FROM pickup_events
        WHERE (calendarSyncDirty = 1 OR status = 'cancelled')
          AND pickupDateIso >= :fromDateIso
        ORDER BY pickupDateIso ASC
        """
    )
    suspend fun getDirtyOrCancelledFrom(fromDateIso: String): List<PickupEventEntity>

    @Query("SELECT COUNT(*) FROM pickup_events WHERE status = 'active'")
    suspend fun countActive(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<PickupEventEntity>)

    @Query(
        """
        UPDATE pickup_events
        SET pickupDateIso = :newDateIso, status = 'active', calendarSyncDirty = 1, updatedAtEpochMs = :nowMs
        WHERE id = :id
        """
    )
    suspend fun movePickupDate(id: String, newDateIso: String, nowMs: Long)

    @Query(
        """
        UPDATE pickup_events
        SET status = 'cancelled', calendarSyncDirty = 1, updatedAtEpochMs = :nowMs
        WHERE id = :id
        """
    )
    suspend fun markCancelled(id: String, nowMs: Long)

    @Query("UPDATE pickup_events SET calendarSyncDirty = 0, updatedAtEpochMs = :nowMs WHERE id = :id")
    suspend fun clearDirty(id: String, nowMs: Long)

    @Query("UPDATE pickup_events SET calendarSyncDirty = 1 WHERE status = 'active' AND pickupDateIso >= :fromDateIso")
    suspend fun markAllFutureDirty(fromDateIso: String)

    @Query("UPDATE pickup_events SET calendarSyncDirty = 1 WHERE locationId = :locationId AND status = 'active'")
    suspend fun markLocationDirty(locationId: String)

    @Query("DELETE FROM pickup_events WHERE status = 'cancelled' AND calendarSyncDirty = 0")
    suspend fun purgeSyncedCancelled()
}

@Dao
interface ScheduleChangeDao {
    @Query("SELECT * FROM schedule_changes ORDER BY detectedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 30): Flow<List<ScheduleChangeEntity>>

    @Query(
        """
        SELECT * FROM schedule_changes
        WHERE dismissed = 0 AND changeType IN ('moved', 'cancelled', 'month_added', 'added')
        ORDER BY detectedAtEpochMs DESC
        LIMIT 10
        """
    )
    fun observeUndismissedBannerChanges(): Flow<List<ScheduleChangeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(changes: List<ScheduleChangeEntity>)

    @Query("UPDATE schedule_changes SET dismissed = 1 WHERE dismissed = 0")
    suspend fun dismissAllBannerChanges()
}

@Dao
interface SyncLogDao {
    @Query("SELECT * FROM sync_logs ORDER BY startedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<SyncLogEntity>>

    @Query("SELECT * FROM sync_logs ORDER BY startedAtEpochMs DESC LIMIT 1")
    fun observeLatest(): Flow<SyncLogEntity?>

    @Query("SELECT * FROM sync_logs ORDER BY startedAtEpochMs DESC LIMIT 1")
    suspend fun getLatest(): SyncLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: SyncLogEntity)
}

@Dao
interface CalendarMappingDao {
    @Query("SELECT * FROM calendar_mappings WHERE pickupLogicalKey = :logicalKey AND calendarId = :calendarId LIMIT 1")
    suspend fun getMapping(logicalKey: String, calendarId: Long): CalendarMappingEntity?

    @Query("SELECT * FROM calendar_mappings WHERE pickupLogicalKey = :logicalKey")
    suspend fun getMappingsForPickup(logicalKey: String): List<CalendarMappingEntity>

    @Query("SELECT * FROM calendar_mappings WHERE locationId = :locationId")
    suspend fun getMappingsForLocation(locationId: String): List<CalendarMappingEntity>

    @Query("SELECT * FROM calendar_mappings")
    suspend fun getAll(): List<CalendarMappingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: CalendarMappingEntity)

    @Query("DELETE FROM calendar_mappings WHERE pickupLogicalKey = :logicalKey AND calendarId = :calendarId")
    suspend fun deleteMapping(logicalKey: String, calendarId: Long)

    @Query("DELETE FROM calendar_mappings WHERE locationId = :locationId")
    suspend fun deleteForLocation(locationId: String)

    @Query("DELETE FROM calendar_mappings WHERE calendarId = :calendarId")
    suspend fun deleteForCalendar(calendarId: Long)

    @Query("DELETE FROM calendar_mappings")
    suspend fun deleteAll()
}
