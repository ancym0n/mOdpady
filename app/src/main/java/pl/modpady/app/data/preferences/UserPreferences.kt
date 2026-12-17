package pl.modpady.app.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "modpady_prefs")

@Immutable
data class AppPreferences(
    val prefSchemaVersion: Int = 3,
    val onboardingCompleted: Boolean = false,
    val defaultsSeeded: Boolean = false,
    val selectedLocationFilter: String = "all",
    val syncIntervalHours: Int = 24,
    val monthBoundaryExtraSync: Boolean = true,

    // Notifications
    val syncNotificationsEnabled: Boolean = true,
    val notifySyncNoChanges: Boolean = false,
    val changeAlertsEnabled: Boolean = true,
    val eveningReminderEnabled: Boolean = true,
    val eveningReminderHour: Int = 19,
    val eveningReminderMinute: Int = 0,
    val morningReminderEnabled: Boolean = false,
    val morningReminderHour: Int = 7,
    val morningReminderMinute: Int = 0,

    // Calendar Provider: STRICTLY OPT-IN (default disabled, zero auto-selection)
    val calendarSyncEnabled: Boolean = false,
    val calendarBannerDismissed: Boolean = false,
    val calendarMode: String = "single",
    val selectedCalendarId: Long? = null,
    val selectedCalendarName: String = "",
    val selectedCalendarAccount: String = "",
    val perLocationCalendars: Map<String, Long> = emptyMap(),
    val lastCalendarSyncedCount: Int = 0,
    val lastCalendarSyncEpochMs: Long = 0L,

    // Home screen widget, typography scale, language & visible local backup metadata
    val widgetLocationId: String = "all",
    val textScaleMode: String = "normal", // "normal" | "large" | "extra_large"
    val appLanguage: String = "system",   // "system" | "pl" | "en" | "uk" | "tr"
    val lastBackupEpochMs: Long = 0L,
    val lastBackupFileName: String = "",
)

class UserPreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val PREF_SCHEMA_VERSION = intPreferencesKey("pref_schema_version")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEFAULTS_SEEDED = booleanPreferencesKey("defaults_seeded")
        val SELECTED_LOCATION_FILTER = stringPreferencesKey("selected_location_filter")
        val SYNC_INTERVAL_HOURS = intPreferencesKey("sync_interval_hours")
        val MONTH_BOUNDARY_EXTRA_SYNC = booleanPreferencesKey("month_boundary_extra_sync")

        val SYNC_NOTIFICATIONS_ENABLED = booleanPreferencesKey("sync_notifications_enabled")
        val NOTIFY_SYNC_NO_CHANGES = booleanPreferencesKey("notify_sync_no_changes")
        val CHANGE_ALERTS_ENABLED = booleanPreferencesKey("change_alerts_enabled")
        val EVENING_REMINDER_ENABLED = booleanPreferencesKey("evening_reminder_enabled")
        val EVENING_REMINDER_HOUR = intPreferencesKey("evening_reminder_hour")
        val EVENING_REMINDER_MINUTE = intPreferencesKey("evening_reminder_minute")
        val MORNING_REMINDER_ENABLED = booleanPreferencesKey("morning_reminder_enabled")
        val MORNING_REMINDER_HOUR = intPreferencesKey("morning_reminder_hour")
        val MORNING_REMINDER_MINUTE = intPreferencesKey("morning_reminder_minute")

        val CALENDAR_SYNC_ENABLED = booleanPreferencesKey("calendar_sync_enabled")
        val CALENDAR_BANNER_DISMISSED = booleanPreferencesKey("calendar_banner_dismissed")
        val CALENDAR_MODE = stringPreferencesKey("calendar_mode")
        val SELECTED_CALENDAR_ID = longPreferencesKey("selected_calendar_id")
        val SELECTED_CALENDAR_NAME = stringPreferencesKey("selected_calendar_name")
        val SELECTED_CALENDAR_ACCOUNT = stringPreferencesKey("selected_calendar_account")
        val PER_LOCATION_CALENDARS_JSON = stringPreferencesKey("per_location_calendars_json")
        val LAST_CALENDAR_SYNCED_COUNT = intPreferencesKey("last_calendar_synced_count")
        val LAST_CALENDAR_SYNC_EPOCH_MS = longPreferencesKey("last_calendar_sync_epoch_ms")

        val WIDGET_LOCATION_ID = stringPreferencesKey("widget_location_id")
        val TEXT_SCALE_MODE = stringPreferencesKey("text_scale_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val LAST_BACKUP_EPOCH_MS = longPreferencesKey("last_backup_epoch_ms")
        val LAST_BACKUP_FILE_NAME = stringPreferencesKey("last_backup_file_name")
    }

    val preferencesFlow: Flow<AppPreferences> = context.dataStore.data.map { p ->
        val schemaVer = p[Keys.PREF_SCHEMA_VERSION] ?: 1
        val perLocMap = runCatching {
            val raw = p[Keys.PER_LOCATION_CALENDARS_JSON].orEmpty()
            if (raw.isBlank()) emptyMap()
            else json.decodeFromString<Map<String, Long>>(raw)
        }.getOrDefault(emptyMap())

        val filter = if (schemaVer < 2) "all" else (p[Keys.SELECTED_LOCATION_FILTER] ?: "all")
        val storedCalId = p[Keys.SELECTED_CALENDAR_ID]?.takeIf { it > 0L }

        AppPreferences(
            prefSchemaVersion = schemaVer,
            onboardingCompleted = p[Keys.ONBOARDING_COMPLETED] ?: false,
            defaultsSeeded = p[Keys.DEFAULTS_SEEDED] ?: false,
            selectedLocationFilter = filter,
            syncIntervalHours = p[Keys.SYNC_INTERVAL_HOURS] ?: 24,
            monthBoundaryExtraSync = p[Keys.MONTH_BOUNDARY_EXTRA_SYNC] ?: true,
            syncNotificationsEnabled = p[Keys.SYNC_NOTIFICATIONS_ENABLED] ?: true,
            notifySyncNoChanges = p[Keys.NOTIFY_SYNC_NO_CHANGES] ?: false,
            changeAlertsEnabled = p[Keys.CHANGE_ALERTS_ENABLED] ?: true,
            eveningReminderEnabled = p[Keys.EVENING_REMINDER_ENABLED] ?: true,
            eveningReminderHour = p[Keys.EVENING_REMINDER_HOUR] ?: 19,
            eveningReminderMinute = p[Keys.EVENING_REMINDER_MINUTE] ?: 0,
            morningReminderEnabled = p[Keys.MORNING_REMINDER_ENABLED] ?: false,
            morningReminderHour = p[Keys.MORNING_REMINDER_HOUR] ?: 7,
            morningReminderMinute = p[Keys.MORNING_REMINDER_MINUTE] ?: 0,
            calendarSyncEnabled = (p[Keys.CALENDAR_SYNC_ENABLED] ?: false) && storedCalId != null,
            calendarBannerDismissed = p[Keys.CALENDAR_BANNER_DISMISSED] ?: false,
            calendarMode = p[Keys.CALENDAR_MODE] ?: "single",
            selectedCalendarId = storedCalId,
            selectedCalendarName = p[Keys.SELECTED_CALENDAR_NAME] ?: "",
            selectedCalendarAccount = p[Keys.SELECTED_CALENDAR_ACCOUNT] ?: "",
            perLocationCalendars = perLocMap,
            lastCalendarSyncedCount = p[Keys.LAST_CALENDAR_SYNCED_COUNT] ?: 0,
            lastCalendarSyncEpochMs = p[Keys.LAST_CALENDAR_SYNC_EPOCH_MS] ?: 0L,
            widgetLocationId = p[Keys.WIDGET_LOCATION_ID] ?: "all",
            textScaleMode = p[Keys.TEXT_SCALE_MODE] ?: "normal",
            appLanguage = p[Keys.APP_LANGUAGE] ?: "system",
            lastBackupEpochMs = p[Keys.LAST_BACKUP_EPOCH_MS] ?: 0L,
            lastBackupFileName = p[Keys.LAST_BACKUP_FILE_NAME] ?: "",
        )
    }

    suspend fun current(): AppPreferences = preferencesFlow.first()

    suspend fun migrateIfNeeded() {
        val cur = current()
        if (cur.prefSchemaVersion < 3) {
            update {
                it.copy(
                    prefSchemaVersion = 3,
                    selectedLocationFilter = if (cur.prefSchemaVersion < 2) "all" else it.selectedLocationFilter,
                )
            }
        }
    }

    suspend fun update(transform: (AppPreferences) -> AppPreferences) {
        val updated = transform(current()).copy(prefSchemaVersion = 3)
        context.dataStore.edit { p ->
            p[Keys.PREF_SCHEMA_VERSION] = 3
            p[Keys.ONBOARDING_COMPLETED] = updated.onboardingCompleted
            p[Keys.DEFAULTS_SEEDED] = updated.defaultsSeeded
            p[Keys.SELECTED_LOCATION_FILTER] = updated.selectedLocationFilter
            p[Keys.SYNC_INTERVAL_HOURS] = updated.syncIntervalHours
            p[Keys.MONTH_BOUNDARY_EXTRA_SYNC] = updated.monthBoundaryExtraSync

            p[Keys.SYNC_NOTIFICATIONS_ENABLED] = updated.syncNotificationsEnabled
            p[Keys.NOTIFY_SYNC_NO_CHANGES] = updated.notifySyncNoChanges
            p[Keys.CHANGE_ALERTS_ENABLED] = updated.changeAlertsEnabled
            p[Keys.EVENING_REMINDER_ENABLED] = updated.eveningReminderEnabled
            p[Keys.EVENING_REMINDER_HOUR] = updated.eveningReminderHour
            p[Keys.EVENING_REMINDER_MINUTE] = updated.eveningReminderMinute
            p[Keys.MORNING_REMINDER_ENABLED] = updated.morningReminderEnabled
            p[Keys.MORNING_REMINDER_HOUR] = updated.morningReminderHour
            p[Keys.MORNING_REMINDER_MINUTE] = updated.morningReminderMinute

            val calId = updated.selectedCalendarId?.takeIf { it > 0L }
            p[Keys.CALENDAR_SYNC_ENABLED] = updated.calendarSyncEnabled && calId != null
            p[Keys.CALENDAR_BANNER_DISMISSED] = updated.calendarBannerDismissed
            p[Keys.CALENDAR_MODE] = updated.calendarMode
            if (calId != null) {
                p[Keys.SELECTED_CALENDAR_ID] = calId
            } else {
                p.remove(Keys.SELECTED_CALENDAR_ID)
            }
            p[Keys.SELECTED_CALENDAR_NAME] = updated.selectedCalendarName
            p[Keys.SELECTED_CALENDAR_ACCOUNT] = updated.selectedCalendarAccount
            p[Keys.PER_LOCATION_CALENDARS_JSON] = json.encodeToString(updated.perLocationCalendars)
            p[Keys.LAST_CALENDAR_SYNCED_COUNT] = updated.lastCalendarSyncedCount
            p[Keys.LAST_CALENDAR_SYNC_EPOCH_MS] = updated.lastCalendarSyncEpochMs
            p[Keys.WIDGET_LOCATION_ID] = updated.widgetLocationId
            p[Keys.TEXT_SCALE_MODE] = updated.textScaleMode
            p[Keys.APP_LANGUAGE] = updated.appLanguage
            p[Keys.LAST_BACKUP_EPOCH_MS] = updated.lastBackupEpochMs
            p[Keys.LAST_BACKUP_FILE_NAME] = updated.lastBackupFileName
        }
    }
}
