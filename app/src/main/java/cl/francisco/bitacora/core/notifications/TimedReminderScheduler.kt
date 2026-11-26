package cl.francisco.bitacora.core.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import cl.francisco.bitacora.domain.reminders.TimedNoticeDecision
import cl.francisco.bitacora.domain.usecase.TimedReminders
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exact alarms for reminders with a time (SPEC §8, "Alarmas exactas"). Each alarm carries its
 * notice time, so the receiver can tell a stale alarm from a current one.
 */
@Singleton
class TimedReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val timed: TimedReminders,
) {
    private val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)

    /** False when exact alarms were revoked (Android 12): alarms may then arrive late. */
    fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    suspend fun reschedule(reminderId: Long) {
        when (val decision = timed.decision(reminderId)) {
            is TimedNoticeDecision.ScheduleAt -> schedule(reminderId, decision.at)
            TimedNoticeDecision.NotifyNow -> {
                cancel(reminderId)
                timed.deliver(reminderId, expectedNoticeAt = null)
            }
            TimedNoticeDecision.Cancel -> cancel(reminderId)
        }
    }

    /** After a reboot, a time or zone change, an import or when the app opens. */
    suspend fun rescheduleAll() {
        timed.timedReminderIds().forEach { reschedule(it) }
    }

    fun cancel(reminderId: Long) {
        val existing = alarmIntent(reminderId, noticeAt = null, flags = PendingIntent.FLAG_NO_CREATE) ?: return
        alarmManager.cancel(existing)
        existing.cancel()
    }

    private fun schedule(reminderId: Long, at: Instant) {
        val intent = alarmIntent(reminderId, at, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val millis = at.toEpochMilli()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        } else {
            // Exact alarms revoked: the notice may arrive a little late.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        }
    }

    private fun alarmIntent(reminderId: Long, noticeAt: Instant?, flags: Int): PendingIntent? {
        val intent = Intent(context, TimedReminderReceiver::class.java)
            .setAction(ACTION_TIMED_NOTICE)
            .putExtra(ReminderNotifier.EXTRA_REMINDER_ID, reminderId)
        noticeAt?.let { intent.putExtra(EXTRA_NOTICE_AT, it.toEpochMilli()) }
        return PendingIntent.getBroadcast(context, reminderId.toInt(), intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        const val ACTION_TIMED_NOTICE = "cl.francisco.bitacora.TIMED_NOTICE"
        const val EXTRA_NOTICE_AT = "noticeAt"
    }
}
