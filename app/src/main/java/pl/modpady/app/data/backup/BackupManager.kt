package pl.modpady.app.data.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import pl.modpady.app.data.preferences.AppPreferences
import pl.modpady.app.domain.model.LocationModel
import pl.modpady.app.domain.model.POLAND_ZONE
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.notifications.NotificationHelper
import java.time.LocalDate

@Serializable
data class BackupLocationItem(
    val name: String,
    val streetAddress: String,
    val postalCode: String = "",
    val district: String = "",
    val officialFullName: String? = null,
    val addressPointId: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val sortOrder: Int = 0,
)

@Serializable
data class BackupPreferencesItem(
    val syncIntervalHours: Int = 6,
    val eveningReminderEnabled: Boolean = true,
    val eveningReminderHour: Int = 19,
    val eveningReminderMinute: Int = 0,
    val morningReminderEnabled: Boolean = false,
    val morningReminderHour: Int = 7,
    val morningReminderMinute: Int = 0,
    val changeAlertsEnabled: Boolean = true,
    val textScaleMode: String = "normal",
    val appLanguage: String = "system",
)

@Serializable
data class AppBackupPayload(
    val schemaVersion: Int = 1,
    val appName: String = "mOdpady",
    val exportedAtEpochMs: Long,
    val locations: List<BackupLocationItem>,
    val preferences: BackupPreferencesItem,
)

data class BackupExportResult(
    val fileName: String,
    val folderLabel: String,
    val locationCount: Int,
    val exportedAtEpochMs: Long,
)

data class BackupRestoreResult(
    val addedLocations: Int,
    val skippedDuplicates: Int,
    val totalInBackup: Int,
)

/**
 * Local-only JSON backup and restore for saved addresses and preferences.
 * Zero cloud uploads; saves directly to device Downloads (Pobrane) on Android 10+
 * with a transient loading-bar notification that clears itself automatically.
 */
object BackupManager {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun defaultBackupFileName(today: LocalDate = LocalDate.now(POLAND_ZONE)): String =
        "${AppStringsRepository.current.settings.backupFilePrefix}-$today.json"

    fun encodeBackupJson(
        locations: List<LocationModel>,
        prefs: AppPreferences,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val payload = AppBackupPayload(
            schemaVersion = 1,
            exportedAtEpochMs = nowMs,
            locations = locations
                .filter { it.enabled }
                .sortedBy { it.sortOrder }
                .map { loc ->
                    BackupLocationItem(
                        name = loc.name,
                        streetAddress = loc.streetAddress,
                        postalCode = loc.postalCode,
                        district = loc.district,
                        officialFullName = loc.officialFullName,
                        addressPointId = loc.addressPointId,
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        sortOrder = loc.sortOrder,
                    )
                },
            preferences = BackupPreferencesItem(
                syncIntervalHours = prefs.syncIntervalHours,
                eveningReminderEnabled = prefs.eveningReminderEnabled,
                eveningReminderHour = prefs.eveningReminderHour,
                eveningReminderMinute = prefs.eveningReminderMinute,
                morningReminderEnabled = prefs.morningReminderEnabled,
                morningReminderHour = prefs.morningReminderHour,
                morningReminderMinute = prefs.morningReminderMinute,
                changeAlertsEnabled = prefs.changeAlertsEnabled,
                textScaleMode = prefs.textScaleMode,
                appLanguage = prefs.appLanguage,
            ),
        )
        return json.encodeToString(payload)
    }

    fun decodeBackupJson(rawJson: String): AppBackupPayload? =
        runCatching {
            val parsed = json.decodeFromString<AppBackupPayload>(rawJson.trimStart('\uFEFF').trim())
            if (parsed.schemaVersion <= 0) null else parsed
        }.getOrNull()

    suspend fun exportToDownloads(
        context: Context,
        locations: List<LocationModel>,
        prefs: AppPreferences,
    ): BackupExportResult? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        val nowMs = System.currentTimeMillis()
        val suggestedName = defaultBackupFileName()
        NotificationHelper.showTransferProgress(
            context = context,
            title = strings.notifications.backupSavingTitle,
            detail = suggestedName,
            progressPercent = 40,
        )
        try {
            val content = encodeBackupJson(locations, prefs, nowMs)
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, suggestedName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null
            try {
                val out = resolver.openOutputStream(uri) ?: throw IllegalStateException("No stream")
                out.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                    null,
                    null,
                )
                val resolvedName = resolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                    ?.takeIf { it.isNotBlank() } ?: suggestedName

                BackupExportResult(
                    fileName = resolvedName,
                    folderLabel = strings.common.downloadsFolder,
                    locationCount = locations.count { it.enabled },
                    exportedAtEpochMs = nowMs,
                )
            } catch (_: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    suspend fun exportToUri(
        context: Context,
        targetUri: Uri,
        locations: List<LocationModel>,
        prefs: AppPreferences,
    ): BackupExportResult? = withContext(Dispatchers.IO) {
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        val nowMs = System.currentTimeMillis()
        val name = defaultBackupFileName()
        NotificationHelper.showTransferProgress(
            context = context,
            title = strings.notifications.backupSavingTitle,
            detail = name,
            progressPercent = 50,
        )
        try {
            val content = encodeBackupJson(locations, prefs, nowMs)
            val out = context.contentResolver.openOutputStream(targetUri) ?: return@withContext null
            out.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            BackupExportResult(
                fileName = name,
                folderLabel = strings.common.phoneStorage,
                locationCount = locations.count { it.enabled },
                exportedAtEpochMs = nowMs,
            )
        } catch (_: Exception) {
            null
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    suspend fun readFromUri(context: Context, uri: Uri): AppBackupPayload? = withContext(Dispatchers.IO) {
        AppStringsRepository.ensureInitialized(context)
        val strings = AppStringsRepository.current
        NotificationHelper.showTransferProgress(
            context = context,
            title = strings.notifications.backupLoadingTitle,
            detail = strings.notifications.backupLoadingDetail,
            progressPercent = 50,
        )
        try {
            val raw = context.contentResolver.openInputStream(uri)?.use {
                it.bufferedReader(Charsets.UTF_8).readText()
            } ?: return@withContext null
            decodeBackupJson(raw)
        } catch (_: Exception) {
            null
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }
}
