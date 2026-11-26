package cl.francisco.bitacora.core.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** What screens need to know and do about notifications. An interface so they test without Android. */
interface NotificationControls {
    /** Allowed by the user (and, on Android 13+, the permission granted). */
    fun notificationsEnabled(): Boolean

    /** Android 13+ and the permission not granted yet (asked or not). */
    fun needsRuntimePermission(): Boolean

    /** False when exact alarms were revoked: timed notices may arrive late. */
    fun exactAlarmsAllowed(): Boolean

    /** "Probar notificación". Returns false if notifications are blocked. */
    fun postTestNotification(): Boolean

    /** Asks for the notification permission now, if Android still lets the app ask. */
    fun requestPermission()
}

/** Asks for the notification permission once, the first time a reminder is saved (RF-26). */
interface NotificationPermissionRequester {
    suspend fun requestIfNeeded()
}

/**
 * Holds permission requests until MainActivity, which owns the permission launcher, shows them.
 */
@Singleton
class NotificationPermissionGate @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) : NotificationPermissionRequester {

    private val pending = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Collected by MainActivity, which launches the system dialog. */
    val requests: SharedFlow<Unit> = pending.asSharedFlow()

    fun needsRuntimePermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    override suspend fun requestIfNeeded() {
        if (!needsRuntimePermission() || settings.current().notificationPermissionAsked) return
        settings.update { it.copy(notificationPermissionAsked = true) }
        pending.tryEmit(Unit)
    }

    fun requestNow() {
        if (needsRuntimePermission()) pending.tryEmit(Unit)
    }
}

@Singleton
class AndroidNotificationControls @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val notifier: ReminderNotifier,
    private val timedScheduler: TimedReminderScheduler,
    private val gate: NotificationPermissionGate,
) : NotificationControls {
    override fun notificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() && !gate.needsRuntimePermission()

    override fun needsRuntimePermission(): Boolean = gate.needsRuntimePermission()

    override fun exactAlarmsAllowed(): Boolean = timedScheduler.canScheduleExactAlarms()

    override fun postTestNotification(): Boolean = notifier.publishTest()

    override fun requestPermission() = gate.requestNow()
}

/** After reminders change: drop their visible notice and reschedule their exact alarm (SPEC §8). */
class AndroidReminderChangeListener @Inject constructor(
    private val notifier: ReminderNotifier,
    private val timedScheduler: TimedReminderScheduler,
) : ReminderChangeListener {
    override suspend fun onRemindersChanged(reminderIds: Set<Long>) {
        reminderIds.forEach { id ->
            notifier.cancel(id)
            timedScheduler.reschedule(id)
        }
    }
}
