package pl.modpady.app.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.modpady.app.BuildConfig
import pl.modpady.app.MOdpadyApp
import pl.modpady.app.calendar.IcsExporter
import pl.modpady.app.data.backup.BackupManager
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.data.remote.AppUpdateInfo
import pl.modpady.app.data.remote.DownloadedUpdateResult
import pl.modpady.app.data.remote.GitHubUpdateChecker
import pl.modpady.app.data.repository.SyncProgressState
import pl.modpady.app.domain.model.AddressSuggestion
import pl.modpady.app.domain.model.CitySearchResult
import pl.modpady.app.domain.model.DeviceCalendarInfo
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.PickupEventModel
import pl.modpady.app.domain.model.PolishDateFormatter
import pl.modpady.app.domain.model.ResolvedLocationDraft
import pl.modpady.app.domain.model.ScheduleChangeModel
import pl.modpady.app.domain.model.SupportedCity
import pl.modpady.app.domain.model.SyncLogModel
import pl.modpady.app.domain.model.SyncSummary
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import pl.modpady.app.notifications.NotificationHelper
import pl.modpady.app.pdf.GeneratedPdfResult
import pl.modpady.app.pdf.PdfExportOptions
import pl.modpady.app.pdf.SchedulePdfGenerator
import pl.modpady.app.worker.SyncWorkScheduler
import java.time.LocalDate

@Immutable
data class MainUiState(
    val isLoaded: Boolean = false,
    val locations: List<LocationModel> = emptyList(),
    val pickups: List<PickupEventModel> = emptyList(),
    val bannerChanges: List<ScheduleChangeModel> = emptyList(),
    val recentChanges: List<ScheduleChangeModel> = emptyList(),
    val syncLogs: List<SyncLogModel> = emptyList(),
    val latestSyncLog: SyncLogModel? = null,
    val preferences: AppPreferences = AppPreferences(),
    val syncProgress: SyncProgressState = SyncProgressState(),
    val deviceCalendars: List<DeviceCalendarInfo> = emptyList(),
    val hasCalendarPermission: Boolean = false,
    val isCalendarBusy: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val isCheckingUpdate: Boolean = false,
    val updateDownloadProgress: Int? = null,
    val downloadedUpdate: DownloadedUpdateResult? = null,
    val isBackupBusy: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MOdpadyApp
    private val repo = app.repository
    private val sb get() = AppStringsRepository.current.snackbar

    private val _deviceCalendars = MutableStateFlow<List<DeviceCalendarInfo>>(emptyList())
    private val _hasCalendarPermission = MutableStateFlow(repo.calendarSyncManager.hasCalendarPermissions())
    private val _isCalendarBusy = MutableStateFlow(false)
    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    private val _isCheckingUpdate = MutableStateFlow(false)
    private val _updateDownloadProgress = MutableStateFlow<Int?>(null)
    private val _downloadedUpdate = MutableStateFlow<DownloadedUpdateResult?>(null)
    private val _isBackupBusy = MutableStateFlow(false)

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages = _snackbarMessages.asSharedFlow()

    private val _lastOnboardingSync = MutableStateFlow<SyncSummary?>(null)
    val lastOnboardingSync: StateFlow<SyncSummary?> = _lastOnboardingSync.asStateFlow()

    private val updateMetaFlow = combine(
        _availableUpdate,
        _isCheckingUpdate,
        _updateDownloadProgress,
        _downloadedUpdate,
        _isBackupBusy,
    ) { upd, checking, progress, downloaded, backupBusy ->
        UpdateMetaBundle(upd, checking, progress, downloaded, backupBusy)
    }

    val uiState: StateFlow<MainUiState> = combine(
        combine(
            repo.locationsFlow,
            repo.observeUpcomingPickups(),
            repo.undismissedBannerChangesFlow,
            repo.recentChangesFlow,
            repo.syncLogsFlow,
        ) { locs, pickups, banner, changes, logs ->
            DataBundle(locs, pickups, banner, changes, logs)
        },
        combine(
            repo.preferencesFlow,
            repo.syncProgress,
            _deviceCalendars,
            _hasCalendarPermission,
            _isCalendarBusy,
        ) { prefs, syncProg, calendars, hasCalPerm, calBusy ->
            UiMetaBundle(prefs, syncProg, calendars, hasCalPerm, calBusy)
        },
        updateMetaFlow,
    ) { bundle, meta, updMeta ->
        MainUiState(
            isLoaded = true,
            locations = bundle.locations,
            pickups = bundle.pickups,
            bannerChanges = bundle.bannerChanges,
            recentChanges = bundle.recentChanges,
            syncLogs = bundle.syncLogs,
            latestSyncLog = bundle.syncLogs.firstOrNull(),
            preferences = meta.prefs,
            syncProgress = meta.syncProg,
            deviceCalendars = meta.calendars,
            hasCalendarPermission = meta.hasCalPerm,
            isCalendarBusy = meta.calBusy,
            availableUpdate = updMeta.availableUpdate,
            isCheckingUpdate = updMeta.isCheckingUpdate,
            updateDownloadProgress = updMeta.updateDownloadProgress,
            downloadedUpdate = updMeta.downloadedUpdate,
            isBackupBusy = updMeta.isBackupBusy,
        )
    }.distinctUntilChanged().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(),
    )

    private data class UpdateMetaBundle(
        val availableUpdate: AppUpdateInfo?,
        val isCheckingUpdate: Boolean,
        val updateDownloadProgress: Int?,
        val downloadedUpdate: DownloadedUpdateResult?,
        val isBackupBusy: Boolean,
    )

    private data class DataBundle(
        val locations: List<LocationModel>,
        val pickups: List<PickupEventModel>,
        val bannerChanges: List<ScheduleChangeModel>,
        val recentChanges: List<ScheduleChangeModel>,
        val syncLogs: List<SyncLogModel>,
    )

    private data class UiMetaBundle(
        val prefs: AppPreferences,
        val syncProg: SyncProgressState,
        val calendars: List<DeviceCalendarInfo>,
        val hasCalPerm: Boolean,
        val calBusy: Boolean,
    )

    init {
        viewModelScope.launch {
            repo.ensureDefaultsSeeded()
            refreshDeviceCalendars()
        }
        viewModelScope.launch {
            repo.preloadCityCatalog()
        }
        checkForAppUpdate(silent = true)
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val found = GitHubUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
                _availableUpdate.value = found
                if (found != null) {
                    _downloadedUpdate.value = null
                    if (!silent) {
                        _snackbarMessages.tryEmit(sb.updateAvailable.fmt("version" to found.versionName))
                    }
                } else if (!silent) {
                    _snackbarMessages.tryEmit(sb.updateUpToDate.fmt("version" to BuildConfig.VERSION_NAME))
                }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun downloadAvailableUpdate() {
        val update = _availableUpdate.value ?: return
        if (_updateDownloadProgress.value != null) return
        viewModelScope.launch {
            _updateDownloadProgress.value = 0
            val result = GitHubUpdateChecker.downloadUpdateApk(
                context = app,
                update = update,
                onProgress = { pct -> _updateDownloadProgress.value = pct },
            )
            _updateDownloadProgress.value = null
            if (result != null) {
                _downloadedUpdate.value = result
                _snackbarMessages.tryEmit(sb.updateDownloaded.fmt("file" to result.displayName))
            } else {
                _snackbarMessages.tryEmit(sb.updateDownloadFailed)
            }
        }
    }

    fun dismissUpdateBanner() {
        _availableUpdate.value = null
        _downloadedUpdate.value = null
    }

    fun exportBackupToDownloads(onNeedSafPicker: (String) -> Unit) {
        if (_isBackupBusy.value) return
        viewModelScope.launch {
            val state = uiState.value
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                onNeedSafPicker(BackupManager.defaultBackupFileName())
                return@launch
            }
            _isBackupBusy.value = true
            try {
                val res = BackupManager.exportToDownloads(app, state.locations, state.preferences)
                if (res != null) {
                    repo.updatePreferences {
                        it.copy(
                            lastBackupEpochMs = res.exportedAtEpochMs,
                            lastBackupFileName = res.fileName,
                        )
                    }
                    _snackbarMessages.tryEmit(
                        sb.backupSavedInFolder.fmt(
                            "folder" to res.folderLabel,
                            "file" to res.fileName,
                        )
                    )
                } else {
                    onNeedSafPicker(BackupManager.defaultBackupFileName())
                }
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun exportBackupToUri(uri: Uri) {
        if (_isBackupBusy.value) return
        viewModelScope.launch {
            val state = uiState.value
            _isBackupBusy.value = true
            try {
                val res = BackupManager.exportToUri(app, uri, state.locations, state.preferences)
                if (res != null) {
                    repo.updatePreferences {
                        it.copy(
                            lastBackupEpochMs = res.exportedAtEpochMs,
                            lastBackupFileName = res.fileName,
                        )
                    }
                    _snackbarMessages.tryEmit(sb.backupSavedCount.fmt("count" to res.locationCount))
                } else {
                    _snackbarMessages.tryEmit(sb.backupSaveFailed)
                }
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        if (_isBackupBusy.value) return
        viewModelScope.launch {
            _isBackupBusy.value = true
            try {
                val payload = BackupManager.readFromUri(app, uri)
                if (payload == null) {
                    _snackbarMessages.tryEmit(sb.backupInvalidFile)
                    return@launch
                }
                val result = repo.restoreFromBackup(payload)
                _snackbarMessages.tryEmit(
                    if (result.addedLocations > 0) {
                        sb.backupRestoredAddresses.fmt("count" to result.addedLocations)
                    } else {
                        sb.backupRestoredSettingsOnly
                    }
                )
                repo.syncAll(trigger = "manual", showSystemNotifications = true)
            } finally {
                _isBackupBusy.value = false
            }
        }
    }

    fun selectLocationFilter(filterId: String) {
        viewModelScope.launch {
            repo.updatePreferences { it.copy(selectedLocationFilter = filterId) }
        }
    }

    fun syncNow(trigger: String = "manual", showSystemNotifications: Boolean = true) {
        viewModelScope.launch {
            val summary = repo.syncAll(
                trigger = trigger,
                showSystemNotifications = showSystemNotifications,
            )
            if (trigger == "onboarding") {
                _lastOnboardingSync.value = summary
            }
            val realChanges = summary.changes.count { it.changeType != "initial" }
            val msg = when {
                summary.errors.isNotEmpty() && summary.locationsSynced == 0 ->
                    summary.errors.first()
                realChanges > 0 ->
                    sb.scheduleUpdatedWithChanges.fmt("count" to realChanges)
                summary.calendarResult.added > 0 ->
                    summary.calendarResult.toPolishFeedback()
                summary.locationsSynced > 0 ->
                    sb.scheduleUpToDate
                else -> sb.noActiveLocations
            }
            _snackbarMessages.tryEmit(msg)
        }
    }

    suspend fun preloadCityCatalog(): Boolean =
        repo.preloadCityCatalog()

    suspend fun searchSupportedCities(query: String): CitySearchResult =
        repo.searchSupportedCities(query)

    suspend fun prepareCity(city: SupportedCity) =
        repo.prepareCity(city)

    suspend fun searchAddressesInCity(city: SupportedCity, streetQuery: String): List<AddressSuggestion> =
        repo.searchAddressesInCity(city, streetQuery)

    suspend fun inferCityForLocation(location: LocationModel): SupportedCity? =
        repo.inferCityForLocation(location)

    suspend fun resolveTypedAddressInCity(
        city: SupportedCity,
        street: String,
        postalCode: String,
    ): ResolvedLocationDraft = repo.resolveTypedAddressInCity(city, street, postalCode)

    suspend fun searchAddresses(query: String): List<AddressSuggestion> =
        repo.searchAddresses(query)

    suspend fun resolveAddressSuggestion(suggestion: AddressSuggestion): ResolvedLocationDraft =
        repo.resolveAddressSuggestion(suggestion)

    suspend fun resolveTypedAddress(
        street: String,
        postalCode: String,
        district: String,
    ): ResolvedLocationDraft = repo.resolveTypedAddress(street, postalCode, district)

    suspend fun geocodeAddress(street: String, postalCode: String, district: String): Pair<Double, Double> =
        repo.geocodeAddress(street, postalCode, district)

    fun addLocation(
        name: String,
        streetAddress: String,
        postalCode: String,
        district: String,
        officialFullName: String?,
        addressPointId: String?,
        latitude: Double?,
        longitude: Double?,
    ) {
        viewModelScope.launch {
            val created = repo.addLocation(
                name = name,
                streetAddress = streetAddress,
                postalCode = postalCode,
                district = district,
                officialFullName = officialFullName,
                addressPointId = addressPointId,
                latitude = latitude,
                longitude = longitude,
            )
            _snackbarMessages.tryEmit(sb.locationAdded.fmt("name" to created.name))
            repo.syncAll(trigger = "manual", showSystemNotifications = false)
        }
    }

    fun updateLocation(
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
        viewModelScope.launch {
            repo.updateLocation(
                id = id,
                name = name,
                streetAddress = streetAddress,
                postalCode = postalCode,
                district = district,
                officialFullName = officialFullName,
                addressPointId = addressPointId,
                latitude = latitude,
                longitude = longitude,
            )
            _snackbarMessages.tryEmit(sb.locationSaved.fmt("name" to name))
            repo.syncAll(trigger = "manual", showSystemNotifications = false)
        }
    }

    fun deleteLocation(id: String, name: String) {
        viewModelScope.launch {
            repo.deleteLocation(id)
            _snackbarMessages.tryEmit(sb.locationDeleted.fmt("name" to name))
        }
    }

    fun dismissBannerChanges() {
        viewModelScope.launch { repo.dismissBannerChanges() }
    }

    fun dismissCalendarPrompt() {
        viewModelScope.launch {
            repo.updatePreferences { it.copy(calendarBannerDismissed = true) }
        }
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch {
            val before = uiState.value.preferences
            repo.updatePreferences(transform)
            val after = app.preferencesRepository.current()
            if (before.syncIntervalHours != after.syncIntervalHours) {
                SyncWorkScheduler.schedulePeriodicSync(app, after.syncIntervalHours)
            }
            if (after.calendarSyncEnabled && after.selectedCalendarId != null && (
                    before.eveningReminderEnabled != after.eveningReminderEnabled ||
                        before.eveningReminderHour != after.eveningReminderHour ||
                        before.morningReminderEnabled != after.morningReminderEnabled
                    )
            ) {
                repo.syncCalendarNow()
            }
        }
    }

    /** Loads writable calendars ONLY and NEVER auto-selects any account. */
    fun refreshDeviceCalendars() {
        viewModelScope.launch {
            val granted = repo.calendarSyncManager.hasCalendarPermissions()
            _hasCalendarPermission.value = granted
            _deviceCalendars.value = if (granted) repo.listWritableCalendars() else emptyList()
        }
    }

    /** Saves user's explicit calendar choice (or null if user left none selected) before Step 3 sync. */
    fun confirmOnboardingCalendarSelection(calendar: DeviceCalendarInfo?) {
        viewModelScope.launch {
            if (calendar != null) {
                repo.selectCalendarManually(
                    calendar = calendar,
                    moveFromPrevious = false,
                    runSyncImmediately = false,
                )
            } else {
                repo.disconnectCalendar()
            }
        }
    }

    fun selectCalendarManually(calendar: DeviceCalendarInfo, moveFromPrevious: Boolean) {
        viewModelScope.launch {
            _isCalendarBusy.value = true
            try {
                val result = repo.selectCalendarManually(
                    calendar = calendar,
                    moveFromPrevious = moveFromPrevious,
                    runSyncImmediately = true,
                )
                _snackbarMessages.tryEmit(result.toPolishFeedback())
            } finally {
                _isCalendarBusy.value = false
            }
        }
    }

    fun disconnectCalendar() {
        viewModelScope.launch {
            repo.disconnectCalendar()
            _snackbarMessages.tryEmit(sb.calendarDisconnected)
        }
    }

    fun forceCalendarResync() {
        viewModelScope.launch {
            val prefs = app.preferencesRepository.current()
            if (!repo.calendarSyncManager.hasCalendarPermissions()) {
                _snackbarMessages.tryEmit(sb.calendarPermissionRequired)
                return@launch
            }
            if (!prefs.calendarSyncEnabled || prefs.selectedCalendarId == null) {
                _snackbarMessages.tryEmit(sb.calendarSelectAccountFirst)
                return@launch
            }
            _isCalendarBusy.value = true
            try {
                val result = repo.syncCalendarNow()
                _snackbarMessages.tryEmit(result.toPolishFeedback())
            } finally {
                _isCalendarBusy.value = false
            }
        }
    }

    fun purgeAllAppCalendarEvents(disableSyncAfter: Boolean) {
        viewModelScope.launch {
            if (!repo.calendarSyncManager.hasCalendarPermissions()) {
                _snackbarMessages.tryEmit(sb.calendarPurgePermissionRequired)
                return@launch
            }
            _isCalendarBusy.value = true
            try {
                val deleted = repo.purgeAllAppCalendarEvents(disableSyncAfter)
                _snackbarMessages.tryEmit(
                    PolishDateFormatter.formatDeletedCalendarEntriesFeedback(deleted)
                )
            } finally {
                _isCalendarBusy.value = false
            }
        }
    }

    fun buildIcsShareIntent(): Intent? {
        val state = uiState.value
        val today = LocalDate.now(POLAND_ZONE)
        val futurePickups = state.pickups.filter { !it.pickupDate.isBefore(today) }
        if (futurePickups.isEmpty()) {
            _snackbarMessages.tryEmit(sb.icsNoEventsToExport)
            return null
        }
        return IcsExporter.createShareIntent(
            context = app,
            locations = state.locations,
            pickups = futurePickups,
            prefs = state.preferences,
        )
    }

    suspend fun generateSchedulePdf(options: PdfExportOptions): GeneratedPdfResult? {
        val state = uiState.value
        return runCatching {
            SchedulePdfGenerator.generatePdf(
                context = app,
                locations = state.locations,
                pickups = state.pickups,
                options = options,
            )
        }.onFailure {
            _snackbarMessages.tryEmit(sb.pdfCreateFailed)
        }.getOrNull()
    }

    fun showMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    fun sendTestNotification() {
        val ok = NotificationHelper.showTestNotification(app)
        _snackbarMessages.tryEmit(
            if (ok) sb.testNotificationSent else sb.enableNotificationsInSystem
        )
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            repo.updatePreferences { it.copy(onboardingCompleted = true, selectedLocationFilter = "all") }
        }
    }
}
