package cl.francisco.bitacora.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.CallSuper
import cl.francisco.bitacora.domain.usecase.SnoozeOption
import cl.francisco.bitacora.domain.usecase.SnoozeReminder
import cl.francisco.bitacora.domain.usecase.TimedReminders
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/**
 * Base for receivers with `@AndroidEntryPoint`: Hilt injects in `onReceive`, which Kotlin can only
 * call through `super` when it is not abstract.
 */
abstract class HiltBroadcastReceiver : BroadcastReceiver() {
    @CallSuper
    override fun onReceive(context: Context, intent: Intent) = Unit
}

/** Runs [block] off the main thread, keeping the receiver alive until it ends. */
private fun BroadcastReceiver.runAsync(scope: CoroutineScope, block: suspend () -> Unit) {
    val pending = goAsync()
    scope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

/** "Posponer 1 semana" from a notification: `snoozedUntil = today + 7` (SPEC §8). */
@AndroidEntryPoint
class SnoozeReceiver : HiltBroadcastReceiver() {
    @Inject
    lateinit var snoozeReminder: SnoozeReminder

    @Inject
    lateinit var notifier: ReminderNotifier

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val reminderId = intent.getLongExtra(ReminderNotifier.EXTRA_REMINDER_ID, -1)
        if (reminderId < 0) return
        runAsync(scope) {
            snoozeReminder(reminderId, SnoozeOption.ONE_WEEK)
            // Gone even if the snooze was no longer allowed.
            notifier.cancel(reminderId)
        }
    }
}

/** Fires at the exact notice time of a reminder with a time (SPEC §5.11). */
@AndroidEntryPoint
class TimedReminderReceiver : HiltBroadcastReceiver() {
    @Inject
    lateinit var timed: TimedReminders

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val reminderId = intent.getLongExtra(ReminderNotifier.EXTRA_REMINDER_ID, -1)
        if (reminderId < 0) return
        val noticeAt = intent.getLongExtra(TimedReminderScheduler.EXTRA_NOTICE_AT, -1)
            .takeIf { it >= 0 }
            ?.let(Instant::ofEpochMilli)
        // Does nothing if the reminder is no longer pending or its notice time changed.
        runAsync(scope) { timed.deliver(reminderId, noticeAt) }
    }
}

/**
 * Android drops alarms on reboot: reschedule them on boot, app update, time or zone change and when
 * the exact alarm permission changes. A time or zone change also moves the daily check.
 */
@AndroidEntryPoint
class RescheduleReceiver : HiltBroadcastReceiver() {
    @Inject
    lateinit var timedScheduler: TimedReminderScheduler

    @Inject
    lateinit var dailyScheduler: DailyCheckScheduler

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in HANDLED_ACTIONS) return
        runAsync(scope) {
            timedScheduler.rescheduleAll()
            dailyScheduler.ensureScheduled(replace = action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED)
        }
    }

    private companion object {
        /** AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (API 31), by value. */
        const val ACTION_EXACT_ALARM_PERMISSION_CHANGED = "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            ACTION_EXACT_ALARM_PERMISSION_CHANGED,
        )
    }
}
