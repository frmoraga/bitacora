package cl.francisco.bitacora.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** User settings stored in DataStore (SPEC §6). Defaults match the spec. */
data class AppSettings(
    val notifyTime: LocalTime = DEFAULT_NOTIFY_TIME,
    /** Days between repeated overdue notices; 0 means do not repeat. */
    val overdueRepeatDays: Int = 7,
    val defaultAdvanceDays: Int = 7,
    val biometricLock: Boolean = false,
    val secureScreen: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val lastBackupAt: Instant? = null,
    /** The notification permission is asked only once, on the first saved reminder (RF-26). */
    val notificationPermissionAsked: Boolean = false,
    /** Orphan attachment files are cleaned up at most once a day (SPEC §10). */
    val lastFilesCleanupOn: LocalDate? = null,
) {
    companion object {
        val DEFAULT_NOTIFY_TIME: LocalTime = LocalTime.of(9, 0)
        val EARLIEST_NOTIFY_TIME: LocalTime = LocalTime.of(6, 0)
        val LATEST_NOTIFY_TIME: LocalTime = LocalTime.of(21, 0)
    }
}
