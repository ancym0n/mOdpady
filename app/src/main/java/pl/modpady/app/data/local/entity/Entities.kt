package pl.modpady.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.SyncLogModel
import pl.modpady.app.domain.model.WasteFraction
import java.time.LocalDate

@Entity(tableName = "locations")
data class LocationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val postalCode: String,
    val streetAddress: String,
    val district: String,
    val officialFullName: String? = null,
    val addressPointId: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val sortOrder: Int = 0,
    val enabled: Boolean = true,
    val onDemandCsv: String = "",
    val lastSyncedAtEpochMs: Long? = null,
    val lastSyncError: String? = null,
    val scheduleHorizonEndIso: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    fun toModel(): LocationModel = LocationModel(
        id = id,
        name = name,
        postalCode = postalCode,
        streetAddress = streetAddress,
        district = district,
        officialFullName = officialFullName,
        addressPointId = addressPointId,
        latitude = latitude,
        longitude = longitude,
        sortOrder = sortOrder,
        enabled = enabled,
        onDemandFractions = onDemandCsv.split(',')
            .filter { it.isNotBlank() }
            .mapNotNull { WasteFraction.fromCode(it) },
        lastSyncedAtEpochMs = lastSyncedAtEpochMs,
        lastSyncError = lastSyncError,
        scheduleHorizonEnd = scheduleHorizonEndIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )
}

@Entity(
    tableName = "pickup_events",
    foreignKeys = [
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["id"],
            childColumns = ["locationId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["logicalKey"], unique = true),
        Index(value = ["locationId", "pickupDateIso"]),
        Index(value = ["status", "calendarSyncDirty"]),
    ],
)
data class PickupEventEntity(
    @PrimaryKey val id: String,
    val locationId: String,
    val logicalKey: String,
    val fractionCode: String,
    val pickupDateIso: String, // YYYY-MM-DD
    val buildingPart: String = "Z",
    val status: String = "active", // "active" | "cancelled"
    val calendarSyncDirty: Boolean = true,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    fun toModel(): PickupEventModel = PickupEventModel(
        id = id,
        locationId = locationId,
        logicalKey = logicalKey,
        fraction = WasteFraction.fromCode(fractionCode) ?: WasteFraction.ZM,
        pickupDate = LocalDate.parse(pickupDateIso),
        buildingPart = buildingPart,
        status = status,
        calendarSyncDirty = calendarSyncDirty,
    )
}

@Entity(
    tableName = "schedule_changes",
    foreignKeys = [
        ForeignKey(
            entity = LocationEntity::class,
            parentColumns = ["id"],
            childColumns = ["locationId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["locationId"]), Index(value = ["detectedAtEpochMs"])],
)
data class ScheduleChangeEntity(
    @PrimaryKey val id: String,
    val locationId: String,
    val locationName: String,
    val changeType: String, // "added" | "moved" | "cancelled" | "month_added"
    val fractionCode: String?,
    val oldDateIso: String?,
    val newDateIso: String?,
    val summary: String,
    val detectedAtEpochMs: Long,
    val dismissed: Boolean = false,
) {
    fun toModel(): ScheduleChangeModel = ScheduleChangeModel(
        id = id,
        locationId = locationId,
        locationName = locationName,
        changeType = changeType,
        fraction = fractionCode?.let { WasteFraction.fromCode(it) },
        oldDate = oldDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        newDate = newDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        summary = summary,
        detectedAtEpochMs = detectedAtEpochMs,
        dismissed = dismissed,
    )
}

@Entity(
    tableName = "sync_logs",
    indices = [Index(value = ["startedAtEpochMs"])],
)
data class SyncLogEntity(
    @PrimaryKey val id: String,
    val trigger: String, // "manual" | "periodic" | "onboarding"
    val status: String,  // "success" | "partial" | "error"
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    val locationsSynced: Int,
    val changesDetected: Int,
    val calendarEventsSynced: Int,
    val message: String,
) {
    fun toModel(): SyncLogModel = SyncLogModel(
        id = id,
        trigger = trigger,
        status = status,
        startedAtEpochMs = startedAtEpochMs,
        finishedAtEpochMs = finishedAtEpochMs,
        locationsSynced = locationsSynced,
        changesDetected = changesDetected,
        calendarEventsSynced = calendarEventsSynced,
        message = message,
    )
}

@Entity(
    tableName = "calendar_mappings",
    primaryKeys = ["pickupLogicalKey", "calendarId"],
    indices = [Index(value = ["calendarId"]), Index(value = ["locationId"])],
)
data class CalendarMappingEntity(
    val pickupLogicalKey: String,
    val calendarId: Long,
    val locationId: String,
    val androidEventId: Long,
    val lastSyncedDateIso: String,
    val updatedAtEpochMs: Long,
)
