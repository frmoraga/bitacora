package cl.francisco.bitacora.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.ThemeMode
import cl.francisco.bitacora.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton

/** Settings in DataStore Preferences, with the keys and defaults of SPEC §6. */
@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map(::toSettings)

    override suspend fun current(): AppSettings = settings.first()

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs -> write(prefs, transform(toSettings(prefs))) }
    }

    internal companion object Keys {
        val NOTIFY_TIME = stringPreferencesKey("notify_time")
        val OVERDUE_REPEAT_DAYS = intPreferencesKey("overdue_repeat_days")
        val DEFAULT_ADVANCE_DAYS = intPreferencesKey("default_advance_days")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val SECURE_SCREEN = booleanPreferencesKey("secure_screen")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        val LAST_FILES_CLEANUP = longPreferencesKey("last_files_cleanup")

        private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        fun toSettings(prefs: Preferences): AppSettings {
            val defaults = AppSettings()
            return AppSettings(
                notifyTime = prefs[NOTIFY_TIME]?.let(::parseNotifyTime) ?: defaults.notifyTime,
                overdueRepeatDays = prefs[OVERDUE_REPEAT_DAYS]?.coerceAtLeast(0)
                    ?: defaults.overdueRepeatDays,
                defaultAdvanceDays = prefs[DEFAULT_ADVANCE_DAYS]
                    ?.coerceIn(Task.ADVANCE_DAYS_RANGE.first, Task.ADVANCE_DAYS_RANGE.last)
                    ?: defaults.defaultAdvanceDays,
                biometricLock = prefs[BIOMETRIC_LOCK] ?: defaults.biometricLock,
                secureScreen = prefs[SECURE_SCREEN] ?: defaults.secureScreen,
                theme = prefs[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
                    ?: defaults.theme,
                dynamicColor = prefs[DYNAMIC_COLOR] ?: defaults.dynamicColor,
                lastBackupAt = prefs[LAST_BACKUP_AT]?.let(Instant::ofEpochMilli),
                notificationPermissionAsked = prefs[NOTIFICATION_PERMISSION_ASKED] ?: defaults.notificationPermissionAsked,
                lastFilesCleanupOn = prefs[LAST_FILES_CLEANUP]?.let(LocalDate::ofEpochDay),
            )
        }

        fun write(prefs: MutablePreferences, settings: AppSettings) {
            prefs[NOTIFY_TIME] = TIME_FORMAT.format(clampNotifyTime(settings.notifyTime))
            prefs[OVERDUE_REPEAT_DAYS] = settings.overdueRepeatDays.coerceAtLeast(0)
            prefs[DEFAULT_ADVANCE_DAYS] = settings.defaultAdvanceDays
                .coerceIn(Task.ADVANCE_DAYS_RANGE.first, Task.ADVANCE_DAYS_RANGE.last)
            prefs[BIOMETRIC_LOCK] = settings.biometricLock
            prefs[SECURE_SCREEN] = settings.secureScreen
            prefs[THEME] = settings.theme.name
            prefs[DYNAMIC_COLOR] = settings.dynamicColor
            prefs[NOTIFICATION_PERMISSION_ASKED] = settings.notificationPermissionAsked
            val lastBackup = settings.lastBackupAt
            if (lastBackup == null) prefs.remove(LAST_BACKUP_AT) else prefs[LAST_BACKUP_AT] = lastBackup.toEpochMilli()
            val lastCleanup = settings.lastFilesCleanupOn
            if (lastCleanup == null) prefs.remove(LAST_FILES_CLEANUP) else prefs[LAST_FILES_CLEANUP] = lastCleanup.toEpochDay()
        }

        private fun parseNotifyTime(value: String): LocalTime? = try {
            clampNotifyTime(LocalTime.parse(value, TIME_FORMAT))
        } catch (_: DateTimeParseException) {
            null
        }

        /** The daily notice hour must stay between 06:00 and 21:00 (SPEC §6). */
        private fun clampNotifyTime(time: LocalTime): LocalTime = when {
            time.isBefore(AppSettings.EARLIEST_NOTIFY_TIME) -> AppSettings.EARLIEST_NOTIFY_TIME
            time.isAfter(AppSettings.LATEST_NOTIFY_TIME) -> AppSettings.LATEST_NOTIFY_TIME
            else -> time.withSecond(0).withNano(0)
        }
    }
}
