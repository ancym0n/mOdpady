package pl.modpady.app.data.repository

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.modpady.app.calendar.CalendarSyncManager
import pl.modpady.app.data.backup.AppBackupPayload
import pl.modpady.app.data.backup.BackupRestoreResult
import pl.modpady.app.data.local.AppDatabase
import pl.modpady.app.data.local.entity.LocationEntity
import pl.modpady.app.data.local.entity.PickupEventEntity
import pl.modpady.app.data.local.entity.ScheduleChangeEntity
import pl.modpady.app.data.local.entity.SyncLogEntity
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.data.preferences.UserPreferencesRepository
import pl.modpady.app.data.remote.BydgoszczProNaturaClient
import pl.modpady.app.data.remote.EcoHarmonogramClient
import pl.modpady.app.data.remote.GliwiceXlsxClient
import pl.modpady.app.data.remote.GoogleAddressResolver
import pl.modpady.app.data.remote.LublinKomEkoClient
import pl.modpady.app.data.remote.PiasecznoClient
import pl.modpady.app.data.remote.SmiecioPlanClient
import pl.modpady.app.data.remote.SosnowiecRemondisClient
import pl.modpady.app.data.remote.TorunMpoClient
import pl.modpady.app.data.remote.Warszawa19115Client
import pl.modpady.app.data.remote.Warszawa19115Exception
import pl.modpady.app.data.remote.WroclawEkosystemClient
import pl.modpady.app.domain.diff.DiffEngine
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CalendarSyncResult
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.SyncLogModel
import pl.modpady.app.domain.model.SyncSummary
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import pl.modpady.app.notifications.NotificationHelper
import pl.modpady.app.notifications.ReminderScheduler
import pl.modpady.app.widget.WasteWidgetUpdater
import java.time.LocalDate
import java.util.UUID

@Immutable
data class SyncProgressState(
    val isSyncing: Boolean = false,
    val statusText: String = "",
    val progressFraction: Float = 0f,
)

class WasteRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val prefsRepo: UserPreferencesRepository,
    val client: Warszawa19115Client,
    val addressResolver: GoogleAddressResolver,
    val calendarSyncManager: CalendarSyncManager,
    val wroclawClient: WroclawEkosystemClient = WroclawEkosystemClient(),
    val ecoClient: EcoHarmonogramClient = EcoHarmonogramClient(),
    val smiecioPlanClient: SmiecioPlanClient = SmiecioPlanClient(),
    val bydgoszczClient: BydgoszczProNaturaClient = BydgoszczProNaturaClient(),
    val torunClient: TorunMpoClient = TorunMpoClient(),
    val sosnowiecClient: SosnowiecRemondisClient = SosnowiecRemondisClient(),
    val lublinClient: LublinKomEkoClient = LublinKomEkoClient(),
    val gliwiceClient: GliwiceXlsxClient = GliwiceXlsxClient(),
    val piasecznoClient: PiasecznoClient = PiasecznoClient(),
) {
    private val syncMutex = Mutex()
    private val _syncProgress = MutableStateFlow(SyncProgressState())
    val syncProgress: StateFlow<SyncProgressState> = _syncProgress.asStateFlow()

    val preferencesFlow: Flow<AppPreferences> = prefsRepo.preferencesFlow

    val locationsFlow: Flow<List<LocationModel>> =
        db.locationDao().observeAll().map { list -> list.map { it.toModel() } }

    fun observeUpcomingPickups(): Flow<List<PickupEventModel>> {
        val fromIso = LocalDate.now(POLAND_ZONE).minusDays(31).toString()
        return db.pickupEventDao().observeActiveFrom(fromIso).map { list -> list.map { it.toModel() } }
    }

    val recentChangesFlow: Flow<List<ScheduleChangeModel>> =
        db.scheduleChangeDao().observeRecent(30).map { list -> list.map { it.toModel() } }

    val undismissedBannerChangesFlow: Flow<List<ScheduleChangeModel>> =
        db.scheduleChangeDao().observeUndismissedBannerChanges().map { list -> list.map { it.toModel() } }

    val syncLogsFlow: Flow<List<SyncLogModel>> =
        db.syncLogDao().observeRecent(15).map { list -> list.map { it.toModel() } }

    /** Migrates stored preferences safely; starts clean with zero pre-seeded personal addresses. */
    suspend fun ensureDefaultsSeeded() {
        runCatching { java.io.File(context.filesDir, "location_photos").deleteRecursively() }
        prefsRepo.migrateIfNeeded()
        val prefs = prefsRepo.current()
        if (!prefs.defaultsSeeded) {
            prefsRepo.update { it.copy(defaultsSeeded = true, selectedLocationFilter = "all") }
        }
    }

    suspend fun preloadCityCatalog(): Boolean =
        addressResolver.preloadCityCatalog()

    suspend fun searchSupportedCities(query: String): CitySearchResult =
        addressResolver.searchSupportedCities(query)

    suspend fun prepareCity(city: SupportedCity) =
        addressResolver.prepareCityForAddressSearch(city)

    suspend fun searchAddressesInCity(city: SupportedCity, streetQuery: String): List<AddressSuggestion> =
        runCatching { addressResolver.searchAddressesInCity(city, streetQuery) }.getOrDefault(emptyList())

    suspend fun inferCityForLocation(location: LocationModel): SupportedCity? =
        addressResolver.inferCityForLocation(location)

    suspend fun resolveTypedAddressInCity(
        city: SupportedCity,
        street: String,
        postalCode: String,
    ): ResolvedLocationDraft = addressResolver.resolveTypedAddressInCity(city, street, postalCode)

    suspend fun searchAddresses(query: String): List<AddressSuggestion> =
        runCatching { addressResolver.searchSuggestions(query) }.getOrDefault(emptyList())

    suspend fun resolveAddressSuggestion(suggestion: AddressSuggestion): ResolvedLocationDraft =
        addressResolver.resolveSuggestion(suggestion)

    suspend fun resolveTypedAddress(
        street: String,
        postalCode: String,
        district: String,
    ): ResolvedLocationDraft = addressResolver.resolveTypedAddress(street, postalCode, district)

    suspend fun geocodeAddress(street: String, postalCode: String, district: String): Pair<Double, Double> =
        client.geocodeAddress(street, postalCode, district)

    suspend fun addLocation(
        name: String,
        streetAddress: String,
        postalCode: String,
        district: String,
        officialFullName: String?,
        addressPointId: String?,
        latitude: Double?,
        longitude: Double?,
    ): LocationModel {
        val autoResolved = if (addressPointId.isNullOrBlank() || latitude == null || longitude == null || postalCode.isBlank()) {
            runCatching { addressResolver.resolveTypedAddress(streetAddress, postalCode, district) }.getOrNull()
        } else null

        val finalStreet = autoResolved?.streetAddress?.ifBlank { streetAddress.trim() } ?: streetAddress.trim()
        val finalPostal = postalCode.trim().ifBlank { autoResolved?.postalCode.orEmpty() }
        val finalDistrict = district.trim().ifBlank { autoResolved?.district.orEmpty() }
        val finalPointId = addressPointId?.takeIf { it.isNotBlank() } ?: autoResolved?.addressPointId
        val finalOfficial = officialFullName?.takeIf { it.isNotBlank() } ?: autoResolved?.officialFullName
        val cleanName = name.trim().ifEmpty {
            autoResolved?.suggestedName ?: GoogleAddressResolver.suggestShortLocationName(finalStreet)
        }
        val coords = when {
            latitude != null && longitude != null -> latitude to longitude
            autoResolved != null -> autoResolved.latitude to autoResolved.longitude
            else -> client.geocodeAddress(finalStreet, finalPostal, finalDistrict)
        }
        val now = System.currentTimeMillis()
        val id = "loc-${UUID.randomUUID().toString().take(8)}"
        val order = db.locationDao().maxSortOrder() + 1
        val entity = LocationEntity(
            id = id,
            name = cleanName,
            postalCode = finalPostal,
            streetAddress = finalStreet,
            district = finalDistrict,
            officialFullName = finalOfficial,
            addressPointId = finalPointId,
            latitude = coords.first,
            longitude = coords.second,
            sortOrder = order,
            enabled = true,
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        db.locationDao().upsert(entity)
        return entity.toModel()
    }

    suspend fun updateLocation(
        id: String,
        name: String,
        streetAddress: String,
        postalCode: String,
        district: String,
        officialFullName: String?,
        addressPointId: String?,
        latitude: Double?,
        longitude: Double?,
    ) {
        val existing = db.locationDao().getById(id) ?: return
        val addressChanged = existing.streetAddress != streetAddress.trim() ||
            existing.postalCode != postalCode.trim() ||
            (addressPointId != null && addressPointId != existing.addressPointId)

        val autoResolved = if (addressChanged && (addressPointId.isNullOrBlank() || postalCode.isBlank())) {
            runCatching { addressResolver.resolveTypedAddress(streetAddress, postalCode, district) }.getOrNull()
        } else null

        val finalStreet = autoResolved?.streetAddress?.ifBlank { streetAddress.trim() } ?: streetAddress.trim()
        val finalPostal = postalCode.trim().ifBlank { autoResolved?.postalCode.orEmpty() }
        val finalDistrict = district.trim().ifBlank { autoResolved?.district.orEmpty() }
        val resolvedCoords = when {
            latitude != null && longitude != null -> latitude to longitude
            autoResolved != null -> autoResolved.latitude to autoResolved.longitude
            addressChanged -> client.geocodeAddress(finalStreet, finalPostal, finalDistrict)
            existing.latitude != null && existing.longitude != null -> existing.latitude to existing.longitude
            else -> client.geocodeAddress(finalStreet, finalPostal, finalDistrict)
        }

        val updated = existing.copy(
            name = name.trim().ifEmpty { existing.name },
            streetAddress = finalStreet,
            postalCode = finalPostal,
            district = finalDistrict,
            officialFullName = officialFullName ?: autoResolved?.officialFullName ?: if (addressChanged) null else existing.officialFullName,
            addressPointId = addressPointId ?: autoResolved?.addressPointId ?: if (addressChanged) null else existing.addressPointId,
            latitude = resolvedCoords.first,
            longitude = resolvedCoords.second,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.locationDao().update(updated)
        db.pickupEventDao().markLocationDirty(id)
        WasteWidgetUpdater.requestUpdate(context)
    }

    suspend fun deleteLocation(id: String) {
        calendarSyncManager.removeEventsForLocation(id)
        db.locationDao().deleteById(id)
        val remaining = db.locationDao().getAll()
        val prefs = prefsRepo.current()
        if (prefs.selectedLocationFilter == id) {
            prefsRepo.update { it.copy(selectedLocationFilter = "all") }
        }
        if (prefs.widgetLocationId == id) {
            val next = remaining.firstOrNull()?.id ?: "all"
            prefsRepo.update { it.copy(widgetLocationId = next) }
        }
        ReminderScheduler.rescheduleNextReminders(context)
        WasteWidgetUpdater.requestUpdate(context)
    }

    suspend fun restoreFromBackup(payload: AppBackupPayload): BackupRestoreResult {
        val existing = db.locationDao().getAll()
        val existingKeys = existing.map {
            "${it.streetAddress.trim().lowercase()}|${it.addressPointId.orEmpty()}"
        }.toMutableSet()
        var nextOrder = db.locationDao().maxSortOrder() + 1
        var added = 0
        var skipped = 0
        val now = System.currentTimeMillis()

        for (item in payload.locations.sortedBy { it.sortOrder }) {
            val key = "${item.streetAddress.trim().lowercase()}|${item.addressPointId.orEmpty()}"
            if (!existingKeys.add(key)) {
                skipped++
                continue
            }
            val entity = LocationEntity(
                id = "loc-${UUID.randomUUID().toString().take(8)}",
                name = item.name.trim().ifEmpty { AppStringsRepository.current.app.fallbackAddressName },
                postalCode = item.postalCode.trim(),
                streetAddress = item.streetAddress.trim(),
                district = item.district.trim(),
                officialFullName = item.officialFullName,
                addressPointId = item.addressPointId,
                latitude = item.latitude,
                longitude = item.longitude,
                sortOrder = nextOrder++,
                enabled = true,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            db.locationDao().upsert(entity)
            added++
        }

        val bp = payload.preferences
        val restoredLang = bp.appLanguage.takeIf { it in setOf("system", "pl", "en", "uk", "tr") }
        prefsRepo.update { cur ->
            cur.copy(
                onboardingCompleted = true,
                syncIntervalHours = bp.syncIntervalHours.coerceIn(6, 72),
                eveningReminderEnabled = bp.eveningReminderEnabled,
                eveningReminderHour = bp.eveningReminderHour.coerceIn(0, 23),
                eveningReminderMinute = bp.eveningReminderMinute.coerceIn(0, 59),
                morningReminderEnabled = bp.morningReminderEnabled,
                morningReminderHour = bp.morningReminderHour.coerceIn(0, 23),
                morningReminderMinute = bp.morningReminderMinute.coerceIn(0, 59),
                changeAlertsEnabled = bp.changeAlertsEnabled,
                textScaleMode = bp.textScaleMode.takeIf { it in setOf("normal", "large", "extra_large") } ?: cur.textScaleMode,
                appLanguage = restoredLang ?: cur.appLanguage,
            )
        }
        AppStringsRepository.applyLanguage(context, prefsRepo.current().appLanguage)
        NotificationHelper.ensureChannels(context)
        WasteWidgetUpdater.requestUpdate(context)
        return BackupRestoreResult(
            addedLocations = added,
            skippedDuplicates = skipped,
            totalInBackup = payload.locations.size,
        )
    }

    suspend fun dismissBannerChanges() {
        db.scheduleChangeDao().dismissAllBannerChanges()
    }

    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        val before = prefsRepo.current()
        prefsRepo.update(transform)
        val after = prefsRepo.current()

        if (before.eveningReminderEnabled != after.eveningReminderEnabled ||
            before.eveningReminderHour != after.eveningReminderHour ||
            before.eveningReminderMinute != after.eveningReminderMinute ||
            before.morningReminderEnabled != after.morningReminderEnabled ||
            before.morningReminderHour != after.morningReminderHour ||
            before.morningReminderMinute != after.morningReminderMinute
        ) {
            ReminderScheduler.rescheduleNextReminders(context)
        }

        if (before.widgetLocationId != after.widgetLocationId) {
            WasteWidgetUpdater.requestUpdate(context)
        }

        if (before.appLanguage != after.appLanguage) {
            AppStringsRepository.applyLanguage(context, after.appLanguage)
            NotificationHelper.ensureChannels(context)
            WasteWidgetUpdater.requestUpdate(context)
        }
    }

    suspend fun listWritableCalendars(): List<DeviceCalendarInfo> =
        calendarSyncManager.listWritableCalendars()

    /**
     * Explicitly selects a user-chosen calendar and synchronizes pickups to it.
     * When [moveFromPrevious] is true and a different calendar was previously connected,
     * removes our app's events from the old calendar first (zero leftovers).
     */
    suspend fun selectCalendarManually(
        calendar: DeviceCalendarInfo,
        moveFromPrevious: Boolean,
        runSyncImmediately: Boolean = true,
    ): CalendarSyncResult {
        val prevCalId = prefsRepo.current().selectedCalendarId
        if (moveFromPrevious && prevCalId != null && prevCalId > 0L && prevCalId != calendar.id) {
            calendarSyncManager.purgeEventsFromCalendar(prevCalId)
        }
        prefsRepo.update {
            it.copy(
                calendarSyncEnabled = true,
                calendarBannerDismissed = true,
                selectedCalendarId = calendar.id,
                selectedCalendarName = calendar.displayName,
                selectedCalendarAccount = calendar.accountName.ifBlank { calendar.displayName },
            )
        }
        return if (runSyncImmediately) syncCalendarNow() else CalendarSyncResult()
    }

    /** Disconnects calendar sync without touching existing calendar entries. */
    suspend fun disconnectCalendar() {
        prefsRepo.update {
            it.copy(
                calendarSyncEnabled = false,
                selectedCalendarId = null,
                selectedCalendarName = "",
                selectedCalendarAccount = "",
                lastCalendarSyncedCount = 0,
            )
        }
    }

    /** Two-layer purge of ALL events created by this app across all writable device calendars. */
    suspend fun purgeAllAppCalendarEvents(disableSyncAfter: Boolean): Int {
        val deletedCount = calendarSyncManager.purgeAllAppEvents()
        prefsRepo.update { cur ->
            if (disableSyncAfter) {
                cur.copy(
                    calendarSyncEnabled = false,
                    selectedCalendarId = null,
                    selectedCalendarName = "",
                    selectedCalendarAccount = "",
                    lastCalendarSyncedCount = 0,
                    lastCalendarSyncEpochMs = 0L,
                )
            } else {
                cur.copy(lastCalendarSyncedCount = 0)
            }
        }
        return deletedCount
    }

    suspend fun syncCalendarNow(): CalendarSyncResult {
        val prefs = prefsRepo.current()
        if (!prefs.calendarSyncEnabled || prefs.selectedCalendarId == null) {
            return CalendarSyncResult()
        }
        val result = calendarSyncManager.syncAll(prefs)
        if (calendarSyncManager.hasCalendarPermissions()) {
            prefsRepo.update {
                it.copy(
                    lastCalendarSyncedCount = result.totalActiveEvents,
                    lastCalendarSyncEpochMs = System.currentTimeMillis(),
                )
            }
        }
        return result
    }

    /**
     * Full idempotent sync across all enabled locations from Warszawa 19115,
     * ALWAYS followed by automatic Google Calendar / Outlook sync when connected.
     */
    suspend fun syncAll(
        trigger: String = "manual",
        showSystemNotifications: Boolean = true,
    ): SyncSummary = syncMutex.withLock {
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        ensureDefaultsSeeded()
        val prefs = prefsRepo.current()
        val startedMs = System.currentTimeMillis()
        val locations = db.locationDao().getAll().filter { it.enabled }

        _syncProgress.value = SyncProgressState(
            isSyncing = true,
            statusText = strings.syncAndErrors.statusChecking,
            progressFraction = 0.1f,
        )
        if (showSystemNotifications && prefs.syncNotificationsEnabled) {
            NotificationHelper.showSyncInProgress(
                context = context,
                detail = strings.notifications.syncStartDetail,
                progressPercent = 10,
            )
        }

        var syncedCount = 0
        var failedCount = 0
        val syncedNames = mutableListOf<String>()
        val allChanges = mutableListOf<ScheduleChangeModel>()
        val errors = mutableListOf<String>()
        val total = locations.size.coerceAtLeast(1)

        try {
        for ((idx, locEntity) in locations.withIndex()) {
            val loc = locEntity.toModel()
            val progress = 0.15f + (idx.toFloat() / total.toFloat()) * 0.65f
            val pct = (progress * 100f).toInt().coerceIn(15, 85)
            _syncProgress.value = SyncProgressState(
                isSyncing = true,
                statusText = strings.syncAndErrors.statusDownloading.fmt("name" to loc.name),
                progressFraction = progress,
            )
            if (showSystemNotifications && prefs.syncNotificationsEnabled) {
                NotificationHelper.showSyncInProgress(
                    context = context,
                    detail = strings.notifications.syncDownloadingDetail.fmt(
                        "name" to loc.name,
                        "percent" to pct,
                    ),
                    progressPercent = pct,
                )
            }

            try {
                var lat = locEntity.latitude
                var lon = locEntity.longitude
                var streetResolved = locEntity.streetAddress
                var postalResolved = locEntity.postalCode
                var districtResolved = locEntity.district
                var apid = locEntity.addressPointId?.takeIf { it.isNotBlank() }
                var officialName = locEntity.officialFullName

                if (apid == null) {
                    val healed = runCatching {
                        addressResolver.resolveTypedAddress(loc.streetAddress, loc.postalCode, loc.district)
                    }.getOrNull()
                    if (healed != null && !healed.addressPointId.isNullOrBlank()) {
                        apid = healed.addressPointId
                        officialName = healed.officialFullName ?: officialName
                        if (healed.streetAddress.isNotBlank()) streetResolved = healed.streetAddress
                        if (healed.postalCode.isNotBlank()) postalResolved = healed.postalCode
                        if (healed.district.isNotBlank()) districtResolved = healed.district
                        lat = healed.latitude
                        lon = healed.longitude
                    } else {
                        val resolved = client.resolveAddress(loc.streetAddress, loc.postalCode)
                        apid = resolved.addressPointId
                        officialName = resolved.fullName
                        if (resolved.postalCode.isNotBlank() && postalResolved.isBlank()) {
                            postalResolved = resolved.postalCode
                        }
                        if (resolved.district.isNotBlank() && districtResolved.equals("Warszawa", ignoreCase = true)) {
                            districtResolved = resolved.district
                        }
                    }
                }
                if (lat == null || lon == null) {
                    val geo = client.geocodeAddress(streetResolved, postalResolved, districtResolved)
                    lat = geo.first
                    lon = geo.second
                }

                val fetched = when {
                    WroclawEkosystemClient.isWroclawPointId(apid) ->
                        wroclawClient.fetchSchedule(apid)
                    EcoHarmonogramClient.isEcoPointId(apid) ->
                        ecoClient.fetchSchedule(apid, fallbackStreetName = streetResolved)
                    SmiecioPlanClient.isSmiecioPlanPointId(apid) ->
                        smiecioPlanClient.fetchSchedule(apid.orEmpty())
                    BydgoszczProNaturaClient.isBydgoszczPointId(apid) ->
                        bydgoszczClient.fetchSchedule(apid.orEmpty())
                    TorunMpoClient.isTorunPointId(apid) ->
                        torunClient.fetchSchedule(apid.orEmpty())
                    SosnowiecRemondisClient.isSosnowiecPointId(apid) ->
                        sosnowiecClient.fetchSchedule(apid.orEmpty())
                    LublinKomEkoClient.isLublinPointId(apid) ->
                        lublinClient.fetchSchedule(apid.orEmpty())
                    GliwiceXlsxClient.isGliwicePointId(apid) ->
                        gliwiceClient.fetchSchedule(apid.orEmpty())
                    PiasecznoClient.isPiasecznoPointId(apid) ->
                        piasecznoClient.fetchSchedule(apid.orEmpty())
                    else ->
                        client.fetchSchedule(apid, includeNonHousing = false)
                }
                val nowMs = System.currentTimeMillis()
                val isInitial = locEntity.lastSyncedAtEpochMs == null

                val existingInHorizon = db.pickupEventDao()
                    .getActiveInHorizon(loc.id, fetched.horizonStart.toString(), fetched.horizonEnd.toString())
                    .map { it.toModel() }
                val allKeys = db.pickupEventDao().getAllLogicalKeysForLocation(loc.id).toSet()

                val diffPlan = DiffEngine.computeDiff(
                    locationId = loc.id,
                    locationName = loc.name,
                    existingInHorizon = existingInHorizon,
                    existingLogicalKeys = allKeys,
                    fetchedPickups = fetched.pickups,
                    horizonStart = fetched.horizonStart,
                    horizonEnd = fetched.horizonEnd,
                    isInitialSync = isInitial,
                    nowEpochMs = nowMs,
                )

                db.withTransaction {
                    for (moved in diffPlan.moved) {
                        db.pickupEventDao().movePickupDate(
                            id = moved.existing.id,
                            newDateIso = moved.newDate.toString(),
                            nowMs = nowMs,
                        )
                    }
                    for (cancelled in diffPlan.cancelled) {
                        db.pickupEventDao().markCancelled(cancelled.id, nowMs)
                    }
                    if (diffPlan.added.isNotEmpty()) {
                        val toInsert = diffPlan.added.map { a ->
                            PickupEventEntity(
                                id = "pk-${UUID.randomUUID()}",
                                locationId = loc.id,
                                logicalKey = a.logicalKey,
                                fractionCode = a.fraction.code,
                                pickupDateIso = a.pickupDate.toString(),
                                buildingPart = a.buildingPart,
                                status = "active",
                                calendarSyncDirty = true,
                                createdAtEpochMs = nowMs,
                                updatedAtEpochMs = nowMs,
                            )
                        }
                        db.pickupEventDao().insertAll(toInsert)
                    }
                    if (diffPlan.changes.isNotEmpty()) {
                        db.scheduleChangeDao().insertAll(
                            diffPlan.changes.map { ch ->
                                ScheduleChangeEntity(
                                    id = ch.id,
                                    locationId = ch.locationId,
                                    locationName = ch.locationName,
                                    changeType = ch.changeType,
                                    fractionCode = ch.fraction?.code,
                                    oldDateIso = ch.oldDate?.toString(),
                                    newDateIso = ch.newDate?.toString(),
                                    summary = ch.summary,
                                    detectedAtEpochMs = ch.detectedAtEpochMs,
                                    dismissed = ch.dismissed,
                                )
                            }
                        )
                    }
                    db.locationDao().update(
                        locEntity.copy(
                            streetAddress = streetResolved,
                            postalCode = postalResolved,
                            district = districtResolved,
                            addressPointId = apid,
                            officialFullName = fetched.officialFullName ?: officialName,
                            latitude = lat,
                            longitude = lon,
                            onDemandCsv = fetched.onDemandFractions.joinToString(",") { it.code },
                            lastSyncedAtEpochMs = nowMs,
                            lastSyncError = null,
                            scheduleHorizonEndIso = fetched.horizonEnd.toString(),
                            updatedAtEpochMs = nowMs,
                        )
                    )
                }

                syncedCount++
                syncedNames.add(loc.name)
                allChanges.addAll(diffPlan.changes)
            } catch (e: Warszawa19115Exception) {
                failedCount++
                errors.add("${loc.name}: ${e.userMessage}")
                db.locationDao().update(
                    locEntity.copy(
                        lastSyncError = e.userMessage,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            } catch (_: Exception) {
                failedCount++
                val friendly = strings.syncAndErrors.errorFetchGeneric.fmt("name" to loc.name)
                errors.add(friendly)
                db.locationDao().update(
                    locEntity.copy(
                        lastSyncError = friendly,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            }
        }

        // Always synchronize with connected Google Calendar / Outlook automatically
        _syncProgress.value = SyncProgressState(
            isSyncing = true,
            statusText = strings.syncAndErrors.statusCalendarSync,
            progressFraction = 0.88f,
        )
        if (showSystemNotifications && prefs.syncNotificationsEnabled) {
            NotificationHelper.showSyncInProgress(
                context = context,
                detail = strings.notifications.syncUpdatingDetail,
                progressPercent = 90,
            )
        }
        val calResult = runCatching { syncCalendarNow() }.getOrDefault(CalendarSyncResult())

        runCatching { ReminderScheduler.rescheduleNextReminders(context) }
        runCatching { WasteWidgetUpdater.requestUpdate(context) }

        val finishedMs = System.currentTimeMillis()
        val realChanges = allChanges.filter { it.changeType != "initial" }
        val status = when {
            errors.isEmpty() -> "success"
            syncedCount > 0 -> "partial"
            else -> "error"
        }
        val summaryText = when {
            errors.isNotEmpty() && syncedCount == 0 -> errors.first()
            realChanges.isNotEmpty() -> strings.syncAndErrors.logDetectedChanges.fmt("count" to realChanges.size)
            errors.isNotEmpty() -> errors.first()
            else -> strings.syncAndErrors.logUpToDate.fmt("names" to syncedNames.joinToString(", "))
        }

        db.syncLogDao().insert(
            SyncLogEntity(
                id = "sync-${UUID.randomUUID()}",
                trigger = trigger,
                status = status,
                startedAtEpochMs = startedMs,
                finishedAtEpochMs = finishedMs,
                locationsSynced = syncedCount,
                changesDetected = realChanges.size,
                calendarEventsSynced = calResult.totalMutations,
                message = summaryText,
            )
        )

        val summary = SyncSummary(
            status = status,
            locationsSynced = syncedCount,
            locationsFailed = failedCount,
            syncedLocationNames = syncedNames,
            changes = allChanges,
            calendarResult = calResult,
            errors = errors,
        )

        if (showSystemNotifications && prefs.changeAlertsEnabled && realChanges.isNotEmpty()) {
            NotificationHelper.showScheduleChangesAlert(context, realChanges)
        }

        summary
        } finally {
            NotificationHelper.cancelSyncNotification(context)
            _syncProgress.value = SyncProgressState(isSyncing = false, statusText = "", progressFraction = 1f)
        }
    }
}
