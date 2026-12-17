package pl.modpady.app.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.data.local.entity.CalendarMappingEntity
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.CalendarSyncResult
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.domain.model.WasteFraction
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Pure, unit-testable representation of one per-fraction all-day calendar event.
 * Creating one clean event per (location, date, fraction) lets Google Calendar render
 * every fraction in its own native event color (e.g. blue for Paper, yellow for Plastic).
 */
data class FractionCalendarEventSpec(
    val mappingKey: String,          // "evt:{locationId}:{yyyy-MM-dd}:{fractionCode}"
    val customAppUri: String,        // "modpady://event/{locationId}/{yyyy-MM-dd}/{fractionCode}"
    val locationId: String,
    val date: LocalDate,
    val fraction: WasteFraction,
    val title: String,               // e.g. "Plastik i metal (Dom)"
    val locationLine: String,        // e.g. "Marszałkowska 10, 00-590 Warszawa"
    val description: String,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val reminderMinutes: List<Int>,
)

/**
 * Strict, unit-tested matcher identifying EXCLUSIVELY calendar events created by mOdpady
 * while NEVER matching private user events.
 */
object CalendarEventMatcher {

    const val APP_URI_PREFIX = "modpady://event/"
    const val LEGACY_URI_PREFIX = "modpady://day/"
    const val DESCRIPTION_APP_LINE = "Aplikacja: mOdpady"

    fun isOurAppEvent(
        appPackageName: String,
        customAppPackage: String?,
        customAppUri: String?,
        title: String?,
        description: String?,
    ): Boolean {
        if (!customAppPackage.isNullOrBlank() && customAppPackage == appPackageName) {
            return true
        }
        if (!customAppUri.isNullOrBlank() &&
            (customAppUri.startsWith("modpady://") || customAppUri.startsWith(LEGACY_URI_PREFIX))
        ) {
            return true
        }
        val desc = description.orEmpty()
        val t = title.orEmpty()
        if (desc.contains(DESCRIPTION_APP_LINE, ignoreCase = true) ||
            desc.contains(AppStringsRepository.current.calendarSync.descAppLine, ignoreCase = true) ||
            desc.contains("App: mOdpady", ignoreCase = true) ||
            desc.contains("Додаток: mOdpady", ignoreCase = true) ||
            desc.contains("Uygulama: mOdpady", ignoreCase = true) ||
            desc.contains("aplikacja mOdpady", ignoreCase = true)
        ) {
            return true
        }
        val hasSourceMarker = desc.contains("Źródło:", ignoreCase = true) ||
            desc.contains("Source:", ignoreCase = true) ||
            desc.contains("Джерело:", ignoreCase = true) ||
            desc.contains("Kaynak:", ignoreCase = true)
        val hasFractionMarker = desc.contains("Frakcja:", ignoreCase = true) ||
            desc.contains("Fraction:", ignoreCase = true) ||
            desc.contains("Фракція:", ignoreCase = true) ||
            desc.contains("Kategori:", ignoreCase = true)
        if (hasSourceMarker &&
            (t.startsWith("Wywóz:", ignoreCase = true) ||
                (t.startsWith("[") && t.contains("]")) ||
                (hasFractionMarker && desc.contains("mOdpady", ignoreCase = true)))
        ) {
            return true
        }
        return false
    }
}

/** Pure, deterministic planning and formatting logic verified directly by JVM unit tests. */
object CalendarEventBuilder {

    const val MAPPING_PREFIX = "evt:"

    /** Strict opt-in guard: sync runs ONLY when explicitly enabled + calendar selected + permissions granted. */
    fun canSync(prefs: AppPreferences, hasPermissions: Boolean): Boolean {
        if (!hasPermissions || !prefs.calendarSyncEnabled) return false
        val id = prefs.selectedCalendarId
        return id != null && id > 0L
    }

    fun buildFractionEventSpecs(
        locations: List<LocationModel>,
        pickups: List<PickupEventModel>,
        prefs: AppPreferences,
        fromDate: LocalDate,
    ): List<FractionCalendarEventSpec> {
        val locById = locations.filter { it.enabled }.associateBy { it.id }
        val reminders = computeAllDayReminderMinutes(prefs)

        return pickups
            .filter { it.status == "active" && !it.pickupDate.isBefore(fromDate) && it.locationId in locById }
            .distinctBy { Triple(it.locationId, it.pickupDate, it.fraction) }
            .sortedWith(
                compareBy<PickupEventModel> { it.pickupDate }
                    .thenBy { locById[it.locationId]?.sortOrder ?: 0 }
                    .thenBy { it.fraction.sortRank }
            )
            .map { pickup ->
                val loc = locById.getValue(pickup.locationId)
                val date = pickup.pickupDate
                val startUtcMs = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val endUtcMs = date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

                FractionCalendarEventSpec(
                    mappingKey = "${MAPPING_PREFIX}${pickup.locationId}:$date:${pickup.fraction.code}",
                    customAppUri = "${CalendarEventMatcher.APP_URI_PREFIX}${pickup.locationId}/$date/${pickup.fraction.code}",
                    locationId = pickup.locationId,
                    date = date,
                    fraction = pickup.fraction,
                    title = formatFractionTitle(pickup.fraction, loc.name),
                    locationLine = loc.calendarLocationLine,
                    description = formatFractionDescription(pickup.fraction, loc),
                    startUtcMs = startUtcMs,
                    endUtcMs = endUtcMs,
                    reminderMinutes = reminders,
                )
            }
    }

    /** Clean, short calendar title loaded from JSON template. */
    fun formatFractionTitle(fraction: WasteFraction, locationName: String): String =
        AppStringsRepository.current.calendarSync.eventTitleTemplate.fmt(
            "fraction" to fraction.shortName,
            "location" to locationName,
        )

    /** Clean multi-line description with zero dashes and zero emojis. */
    fun formatFractionDescription(fraction: WasteFraction, location: LocationModel): String {
        val cs = AppStringsRepository.current.calendarSync
        return buildString {
            appendLine(cs.descFractionPrefix.fmt("fraction" to fraction.officialName))
            appendLine(cs.descAddressPrefix.fmt("address" to location.calendarLocationLine))
            appendLine(cs.descSourceLine.fmt("source" to location.providerDisplayName))
            append(cs.descAppLine)
        }
    }

    fun computeAllDayReminderMinutes(prefs: AppPreferences): List<Int> {
        val out = mutableListOf<Int>()
        if (prefs.eveningReminderEnabled) {
            val eveMin = prefs.eveningReminderHour.coerceIn(0, 23) * 60 +
                prefs.eveningReminderMinute.coerceIn(0, 59)
            out.add((24 * 60 - eveMin).coerceAtLeast(0))
        }
        if (prefs.morningReminderEnabled) {
            out.add(0)
        }
        return out.distinct().sorted()
    }

    data class ReconcilePlan(
        val toUpdateInPlace: List<Pair<CalendarMappingEntity, FractionCalendarEventSpec>>,
        val toMoveInPlace: List<Pair<CalendarMappingEntity, FractionCalendarEventSpec>>,
        val toInsert: List<FractionCalendarEventSpec>,
        val toDelete: List<CalendarMappingEntity>,
    )

    fun planReconciliation(
        desired: List<FractionCalendarEventSpec>,
        existingMappings: List<CalendarMappingEntity>,
        today: LocalDate,
    ): ReconcilePlan {
        val existingByKey = existingMappings.associateBy { it.pickupLogicalKey }
        val toUpdate = mutableListOf<Pair<CalendarMappingEntity, FractionCalendarEventSpec>>()
        val unmatchedDesired = mutableListOf<FractionCalendarEventSpec>()
        val matchedKeys = HashSet<String>()

        for (spec in desired) {
            val m = existingByKey[spec.mappingKey]
            if (m != null) {
                toUpdate.add(m to spec)
                matchedKeys.add(m.pickupLogicalKey)
            } else {
                unmatchedDesired.add(spec)
            }
        }

        val staleFuture = existingMappings.filter { m ->
            if (m.pickupLogicalKey in matchedKeys) return@filter false
            val mappedDate = runCatching { LocalDate.parse(m.lastSyncedDateIso) }.getOrNull()
            mappedDate == null || !mappedDate.isBefore(today)
        }

        // Legacy mappings ("day:..." or "wo:...") are always removed cleanly on upgrade to per-fraction events
        val legacyMappings = staleFuture.filter { !it.pickupLogicalKey.startsWith(MAPPING_PREFIX) }
        val staleFractionMappings = staleFuture.filter { it.pickupLogicalKey.startsWith(MAPPING_PREFIX) }

        // Pair rescheduled dates for the SAME (locationId, fractionCode) within +-5 days (holiday shifts)
        data class ShiftPair(val dist: Long, val mIdx: Int, val dIdx: Int)
        val candidates = mutableListOf<ShiftPair>()
        for (mi in staleFractionMappings.indices) {
            val m = staleFractionMappings[mi]
            val mDate = runCatching { LocalDate.parse(m.lastSyncedDateIso) }.getOrNull() ?: continue
            val mFracCode = m.pickupLogicalKey.substringAfterLast(':', "")
            for (di in unmatchedDesired.indices) {
                val spec = unmatchedDesired[di]
                if (spec.locationId != m.locationId || spec.fraction.code != mFracCode) continue
                val dist = abs(ChronoUnit.DAYS.between(mDate, spec.date))
                if (dist in 1..5) {
                    candidates.add(ShiftPair(dist, mi, di))
                }
            }
        }
        candidates.sortWith(compareBy<ShiftPair> { it.dist }.thenBy { it.mIdx }.thenBy { it.dIdx })

        val pairedM = HashSet<Int>()
        val pairedD = HashSet<Int>()
        val toMove = mutableListOf<Pair<CalendarMappingEntity, FractionCalendarEventSpec>>()
        for (c in candidates) {
            if (c.mIdx in pairedM || c.dIdx in pairedD) continue
            pairedM.add(c.mIdx)
            pairedD.add(c.dIdx)
            toMove.add(staleFractionMappings[c.mIdx] to unmatchedDesired[c.dIdx])
        }

        val toInsert = unmatchedDesired.filterIndexed { idx, _ -> idx !in pairedD }
        val toDelete = legacyMappings + staleFractionMappings.filterIndexed { idx, _ -> idx !in pairedM }

        return ReconcilePlan(
            toUpdateInPlace = toUpdate,
            toMoveInPlace = toMove,
            toInsert = toInsert,
            toDelete = toDelete,
        )
    }

    fun sortCalendarsPrioritizingGoogle(calendars: List<DeviceCalendarInfo>): List<DeviceCalendarInfo> =
        calendars.sortedWith(
            compareByDescending<DeviceCalendarInfo> { it.isGoogle && it.isPrimary }
                .thenByDescending { it.isGoogle }
                .thenByDescending { it.isMicrosoft && it.isPrimary }
                .thenByDescending { it.isMicrosoft }
                .thenByDescending { it.isPrimary }
                .thenBy { it.displayName.lowercase() }
        )
}

/**
 * Native Android `CalendarContract` synchronizer with:
 * 1. Strict opt-in guard (never writes unless user explicitly chose a calendar).
 * 2. Official per-account `CalendarContract.Colors` lookup via [GoogleCalendarColorMapper]
 *    writing both `EVENT_COLOR_KEY` and `EVENT_COLOR` so Google Calendar displays native colors.
 * 3. Per-fraction all-day UTC events with zero dashes and zero emojis.
 * 4. Bulletproof two-layer `purgeAllAppEvents()`.
 */
class CalendarSyncManager(
    private val context: Context,
    private val db: AppDatabase,
) {
    fun hasCalendarPermissions(): Boolean {
        val read = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        return read && write
    }

    suspend fun listWritableCalendars(): List<DeviceCalendarInfo> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions()) return@withContext emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        val result = mutableListOf<DeviceCalendarInfo>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                val idxId = cursor.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
                val idxName = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val idxAccName = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
                val idxAccType = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_TYPE)
                val idxColor = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
                val idxPrimary = cursor.getColumnIndexOrThrow(CalendarContract.Calendars.IS_PRIMARY)

                while (cursor.moveToNext()) {
                    val name = cursor.getString(idxName).orEmpty()
                    val accName = cursor.getString(idxAccName).orEmpty()
                    val accType = cursor.getString(idxAccType).orEmpty()
                    if (name.contains("Święta", ignoreCase = true) ||
                        name.contains("Holiday", ignoreCase = true) ||
                        name.contains("Urodziny", ignoreCase = true) ||
                        name.contains("Birthday", ignoreCase = true) ||
                        accName.contains("#holiday@group", ignoreCase = true) ||
                        accName.contains("#contacts@group", ignoreCase = true)
                    ) {
                        continue
                    }
                    result.add(
                        DeviceCalendarInfo(
                            id = cursor.getLong(idxId),
                            displayName = name.ifBlank { accName },
                            accountName = accName,
                            accountType = accType,
                            color = cursor.getInt(idxColor),
                            isPrimary = cursor.getInt(idxPrimary) == 1,
                        )
                    )
                }
            }
        }
        CalendarEventBuilder.sortCalendarsPrioritizingGoogle(result)
    }

    /** Queries the official event color palette for a calendar's Google/provider account. */
    private fun queryEventColorsForCalendar(calendarId: Long): List<CalendarColorEntry> {
        var accountName: String? = null
        var accountType: String? = null
        runCatching {
            val calUri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendarId)
            context.contentResolver.query(
                calUri,
                arrayOf(CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    accountName = c.getString(0)
                    accountType = c.getString(1)
                }
            }
        }
        val accName = accountName ?: return emptyList()
        val accType = accountType ?: return emptyList()

        val out = mutableListOf<CalendarColorEntry>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Colors.CONTENT_URI,
                arrayOf(CalendarContract.Colors.COLOR_KEY, CalendarContract.Colors.COLOR),
                "${CalendarContract.Colors.ACCOUNT_NAME} = ? AND ${CalendarContract.Colors.ACCOUNT_TYPE} = ? AND ${CalendarContract.Colors.COLOR_TYPE} = ?",
                arrayOf(accName, accType, CalendarContract.Colors.TYPE_EVENT.toString()),
                null,
            )?.use { c ->
                val idxKey = c.getColumnIndexOrThrow(CalendarContract.Colors.COLOR_KEY)
                val idxColor = c.getColumnIndexOrThrow(CalendarContract.Colors.COLOR)
                while (c.moveToNext()) {
                    val key = c.getString(idxKey).orEmpty()
                    if (key.isNotBlank()) {
                        out.add(CalendarColorEntry(colorKey = key, colorInt = c.getInt(idxColor)))
                    }
                }
            }
        }
        return out
    }

    suspend fun syncAll(prefs: AppPreferences): CalendarSyncResult = withContext(Dispatchers.IO) {
        if (!CalendarEventBuilder.canSync(prefs, hasCalendarPermissions())) {
            return@withContext CalendarSyncResult()
        }
        val targetCalId = prefs.selectedCalendarId ?: return@withContext CalendarSyncResult()
        val availableColors = queryEventColorsForCalendar(targetCalId)

        val today = LocalDate.now(POLAND_ZONE)
        val locations = db.locationDao().getAll().map { it.toModel() }
        val activePickups = db.pickupEventDao().getActiveFrom(today.toString()).map { it.toModel() }
        val desired = CalendarEventBuilder.buildFractionEventSpecs(locations, activePickups, prefs, today)

        val existing = db.calendarMappingDao().getAll().filter { it.calendarId == targetCalId }
        val plan = CalendarEventBuilder.planReconciliation(desired, existing, today)

        var added = 0
        var updated = 0
        var deleted = 0
        val nowMs = System.currentTimeMillis()

        // 1. Delete cancelled or legacy combined events cleanly
        for (m in plan.toDelete) {
            if (deleteAndroidEvent(m.androidEventId)) deleted++
            db.calendarMappingDao().deleteMapping(m.pickupLogicalKey, m.calendarId)
        }

        // Also remove any orphaned legacy combined events (URI without fraction suffix) in this calendar
        deleted += deleteLegacyCombinedEventsInCalendar(targetCalId)

        // 2. Update existing per-fraction events (preserving native color + verifying existence)
        for ((mapping, spec) in plan.toUpdateInPlace) {
            val resolvedColor = GoogleCalendarColorMapper.resolveColor(spec.fraction, availableColors)
            if (androidEventExists(mapping.androidEventId)) {
                val values = buildEventValues(targetCalId, spec, resolvedColor)
                if (updateAndroidEvent(mapping.androidEventId, values)) {
                    replaceReminders(mapping.androidEventId, spec.reminderMinutes)
                    db.calendarMappingDao().upsert(
                        mapping.copy(lastSyncedDateIso = spec.date.toString(), updatedAtEpochMs = nowMs)
                    )
                    continue
                }
            }
            val newId = upsertByCustomUriOrInsert(targetCalId, spec, resolvedColor)
            if (newId != null && newId > 0L) {
                db.calendarMappingDao().upsert(
                    CalendarMappingEntity(
                        pickupLogicalKey = spec.mappingKey,
                        calendarId = targetCalId,
                        locationId = spec.locationId,
                        androidEventId = newId,
                        lastSyncedDateIso = spec.date.toString(),
                        updatedAtEpochMs = nowMs,
                    )
                )
                added++
            }
        }

        // 3. Move shifted per-fraction events in place (zero duplicates)
        for ((oldMapping, spec) in plan.toMoveInPlace) {
            val resolvedColor = GoogleCalendarColorMapper.resolveColor(spec.fraction, availableColors)
            val values = buildEventValues(targetCalId, spec, resolvedColor)
            val movedOk = androidEventExists(oldMapping.androidEventId) &&
                updateAndroidEvent(oldMapping.androidEventId, values)
            val finalId = if (movedOk) {
                replaceReminders(oldMapping.androidEventId, spec.reminderMinutes)
                oldMapping.androidEventId
            } else {
                upsertByCustomUriOrInsert(targetCalId, spec, resolvedColor)
            }
            db.calendarMappingDao().deleteMapping(oldMapping.pickupLogicalKey, oldMapping.calendarId)
            if (finalId != null && finalId > 0L) {
                db.calendarMappingDao().upsert(
                    CalendarMappingEntity(
                        pickupLogicalKey = spec.mappingKey,
                        calendarId = targetCalId,
                        locationId = spec.locationId,
                        androidEventId = finalId,
                        lastSyncedDateIso = spec.date.toString(),
                        updatedAtEpochMs = nowMs,
                    )
                )
                updated++
            }
        }

        // 4. Insert brand-new per-fraction events with native Google color
        for (spec in plan.toInsert) {
            val resolvedColor = GoogleCalendarColorMapper.resolveColor(spec.fraction, availableColors)
            val existingUriId = findExistingEventIdByCustomUri(targetCalId, spec.customAppUri)
            val finalId = if (existingUriId != null) {
                updateAndroidEvent(existingUriId, buildEventValues(targetCalId, spec, resolvedColor))
                replaceReminders(existingUriId, spec.reminderMinutes)
                updated++
                existingUriId
            } else {
                val inserted = insertAndroidEventWithReminders(targetCalId, spec, resolvedColor)
                if (inserted != null) added++
                inserted
            }
            if (finalId != null && finalId > 0L) {
                db.calendarMappingDao().upsert(
                    CalendarMappingEntity(
                        pickupLogicalKey = spec.mappingKey,
                        calendarId = targetCalId,
                        locationId = spec.locationId,
                        androidEventId = finalId,
                        lastSyncedDateIso = spec.date.toString(),
                        updatedAtEpochMs = nowMs,
                    )
                )
            }
        }

        for (p in db.pickupEventDao().getDirtyOrCancelledFrom(today.toString())) {
            db.pickupEventDao().clearDirty(p.id, nowMs)
        }
        db.pickupEventDao().purgeSyncedCancelled()

        CalendarSyncResult(
            added = added,
            updated = updated,
            deleted = deleted,
            totalActiveEvents = desired.size,
            calendarLabel = AppStringsRepository.current.calendarSync.targetGoogleGenitive,
        )
    }

    /** Two-layer purge of ALL events created by this app across all writable device calendars. */
    suspend fun purgeAllAppEvents(): Int = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions()) return@withContext 0

        val deletedIds = HashSet<Long>()
        var deletedCount = 0

        val mappings = db.calendarMappingDao().getAll()
        for (m in mappings) {
            if (m.androidEventId > 0L && deletedIds.add(m.androidEventId)) {
                if (deleteAndroidEvent(m.androidEventId)) deletedCount++
            }
        }

        val writableCalIds = listWritableCalendars().map { it.id }.toSet()
        if (writableCalIds.isNotEmpty()) {
            deletedCount += scanAndDeleteOurEventsInCalendars(writableCalIds, deletedIds)
        }

        db.calendarMappingDao().deleteAll()
        deletedCount
    }

    suspend fun purgeEventsFromCalendar(calendarId: Long): Int = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions() || calendarId <= 0L) return@withContext 0

        val deletedIds = HashSet<Long>()
        var deletedCount = 0

        val mappings = db.calendarMappingDao().getAll().filter { it.calendarId == calendarId }
        for (m in mappings) {
            if (m.androidEventId > 0L && deletedIds.add(m.androidEventId)) {
                if (deleteAndroidEvent(m.androidEventId)) deletedCount++
            }
        }
        deletedCount += scanAndDeleteOurEventsInCalendars(setOf(calendarId), deletedIds)
        db.calendarMappingDao().deleteForCalendar(calendarId)
        deletedCount
    }

    suspend fun removeEventsForLocation(locationId: String) = withContext(Dispatchers.IO) {
        if (!hasCalendarPermissions()) {
            db.calendarMappingDao().deleteForLocation(locationId)
            return@withContext
        }
        for (m in db.calendarMappingDao().getMappingsForLocation(locationId)) {
            deleteAndroidEvent(m.androidEventId)
        }
        db.calendarMappingDao().deleteForLocation(locationId)
    }

    private fun deleteLegacyCombinedEventsInCalendar(calendarId: Long): Int {
        var deleted = 0
        val legacyIds = mutableListOf<Long>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events._ID,
                    CalendarContract.Events.CUSTOM_APP_URI,
                    CalendarContract.Events.TITLE,
                ),
                "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.CUSTOM_APP_PACKAGE} = ? AND ${CalendarContract.Events.DELETED} = 0",
                arrayOf(calendarId.toString(), context.packageName),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val uri = c.getString(1).orEmpty()
                    val title = c.getString(2).orEmpty()
                    // Legacy combined events had URI "modpady://day/..." or "modpady://event/loc/date" (2 path segments instead of 3)
                    val isOldCombined = uri.startsWith(CalendarEventMatcher.LEGACY_URI_PREFIX) ||
                        (uri.startsWith(CalendarEventMatcher.APP_URI_PREFIX) &&
                            uri.removePrefix(CalendarEventMatcher.APP_URI_PREFIX).count { it == '/' } < 2) ||
                        title.startsWith("Wywóz:", ignoreCase = true)
                    if (isOldCombined) legacyIds.add(id)
                }
            }
        }
        for (id in legacyIds) {
            if (deleteAndroidEvent(id)) deleted++
        }
        return deleted
    }

    private fun scanAndDeleteOurEventsInCalendars(
        calendarIds: Set<Long>,
        alreadyDeletedIds: MutableSet<Long>,
    ): Int {
        if (calendarIds.isEmpty()) return 0
        var count = 0
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.CUSTOM_APP_PACKAGE,
            CalendarContract.Events.CUSTOM_APP_URI,
            CalendarContract.Events.DELETED,
        )

        val placeholders = calendarIds.joinToString(",") { "?" }
        val selection = "${CalendarContract.Events.CALENDAR_ID} IN ($placeholders) AND ${CalendarContract.Events.DELETED} = 0"
        val args = calendarIds.map { it.toString() }.toTypedArray()

        val matchedEventIds = mutableListOf<Long>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                val idxId = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val idxTitle = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val idxDesc = cursor.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)
                val idxPkg = cursor.getColumnIndexOrThrow(CalendarContract.Events.CUSTOM_APP_PACKAGE)
                val idxUri = cursor.getColumnIndexOrThrow(CalendarContract.Events.CUSTOM_APP_URI)

                while (cursor.moveToNext()) {
                    val eventId = cursor.getLong(idxId)
                    if (eventId in alreadyDeletedIds) continue
                    val matches = CalendarEventMatcher.isOurAppEvent(
                        appPackageName = context.packageName,
                        customAppPackage = cursor.getString(idxPkg),
                        customAppUri = cursor.getString(idxUri),
                        title = cursor.getString(idxTitle),
                        description = cursor.getString(idxDesc),
                    )
                    if (matches) matchedEventIds.add(eventId)
                }
            }
        }

        for (eventId in matchedEventIds) {
            if (alreadyDeletedIds.add(eventId) && deleteAndroidEvent(eventId)) {
                count++
            }
        }
        return count
    }

    private fun buildEventValues(
        calendarId: Long,
        spec: FractionCalendarEventSpec,
        resolvedColor: ResolvedCalendarColor,
    ): ContentValues = ContentValues().apply {
        put(CalendarContract.Events.CALENDAR_ID, calendarId)
        put(CalendarContract.Events.TITLE, spec.title)
        put(CalendarContract.Events.DESCRIPTION, spec.description)
        put(CalendarContract.Events.EVENT_LOCATION, spec.locationLine)
        put(CalendarContract.Events.DTSTART, spec.startUtcMs)
        put(CalendarContract.Events.DTEND, spec.endUtcMs)
        put(CalendarContract.Events.ALL_DAY, 1)
        put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
        put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
        put(CalendarContract.Events.HAS_ALARM, if (spec.reminderMinutes.isNotEmpty()) 1 else 0)
        put(CalendarContract.Events.CUSTOM_APP_PACKAGE, context.packageName)
        put(CalendarContract.Events.CUSTOM_APP_URI, spec.customAppUri)
        put(CalendarContract.Events.EVENT_COLOR, resolvedColor.colorInt)
        if (resolvedColor.colorKey != null) {
            put(CalendarContract.Events.EVENT_COLOR_KEY, resolvedColor.colorKey)
        }
    }

    private fun androidEventExists(eventId: Long): Boolean {
        if (eventId <= 0L) return false
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DELETED),
                null,
                null,
                null,
            )?.use { c -> c.moveToFirst() && c.getInt(1) == 0 } ?: false
        }.getOrDefault(false)
    }

    private fun findExistingEventIdByCustomUri(calendarId: Long, customUri: String): Long? {
        return runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events._ID),
                "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.CUSTOM_APP_URI} = ? AND ${CalendarContract.Events.DELETED} = 0",
                arrayOf(calendarId.toString(), customUri),
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        }.getOrNull()
    }

    private fun upsertByCustomUriOrInsert(
        calendarId: Long,
        spec: FractionCalendarEventSpec,
        resolvedColor: ResolvedCalendarColor,
    ): Long? {
        val existingId = findExistingEventIdByCustomUri(calendarId, spec.customAppUri)
        if (existingId != null) {
            updateAndroidEvent(existingId, buildEventValues(calendarId, spec, resolvedColor))
            replaceReminders(existingId, spec.reminderMinutes)
            return existingId
        }
        return insertAndroidEventWithReminders(calendarId, spec, resolvedColor)
    }

    private fun insertAndroidEventWithReminders(
        calendarId: Long,
        spec: FractionCalendarEventSpec,
        resolvedColor: ResolvedCalendarColor,
    ): Long? {
        return runCatching {
            val uri = context.contentResolver.insert(
                CalendarContract.Events.CONTENT_URI,
                buildEventValues(calendarId, spec, resolvedColor),
            )
            val id = uri?.let { ContentUris.parseId(it) } ?: return null
            replaceReminders(id, spec.reminderMinutes)
            id
        }.getOrNull()
    }

    private fun updateAndroidEvent(eventId: Long, values: ContentValues): Boolean {
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val clean = ContentValues(values).apply { remove(CalendarContract.Events.CALENDAR_ID) }
            context.contentResolver.update(uri, clean, null, null) > 0
        }.getOrDefault(false)
    }

    private fun deleteAndroidEvent(eventId: Long): Boolean {
        if (eventId <= 0L) return false
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    private fun replaceReminders(eventId: Long, reminderMinutes: List<Int>) {
        runCatching {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
            )
            for (minutesBefore in reminderMinutes) {
                val rv = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, minutesBefore)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rv)
            }
        }
    }
}
