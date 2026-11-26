package cl.francisco.bitacora.core.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.reminders.NoticePublisher
import cl.francisco.bitacora.domain.reminders.PlannedNotice
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.navigation.DeepLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds and posts the reminder notifications of SPEC §8. The notification id is the reminder id,
 * so a new notice replaces the previous one of the same reminder.
 */
@Singleton
class ReminderNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val time: TimeProvider,
) : NoticePublisher {

    private val manager = NotificationManagerCompat.from(context)

    override fun canPublish(): Boolean = manager.areNotificationsEnabled() && hasPermission()

    override fun publishDayNotices(notices: List<PlannedNotice>, today: LocalDate) {
        val resources = context.resources
        notices.forEach { notice ->
            val upcoming = notice.upcoming
            post(upcoming.reminder.id.toInt(), build(upcoming, resources.dayNoticeText(upcoming, notice.type, today), withSnooze = true))
        }
        // With more than one notice they go in a group with a summary.
        if (notices.size > 1) post(SUMMARY_ID, summary(notices.size))
    }

    /** At the exact time: opens the item and offers "Registrar", without "Posponer" (SPEC §8). */
    override fun publishTimedNotice(upcoming: UpcomingReminder, now: Instant) {
        val text = context.resources.timedNoticeText(upcoming, now, time.zone())
        post(upcoming.reminder.id.toInt(), build(upcoming, text, withSnooze = false))
    }

    /** "Probar notificación" (RF-30). Returns false if notifications are blocked. */
    fun publishTest(): Boolean {
        if (!canPublish()) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notice_test_title))
            .setContentText(context.getString(R.string.notice_test_text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        post(TEST_ID, notification)
        return true
    }

    /** Registering, snoozing or completing from the app removes the visible notice (SPEC §8). */
    fun cancel(reminderId: Long) = manager.cancel(reminderId.toInt())

    private fun build(upcoming: UpcomingReminder, text: String, withSnooze: Boolean): Notification {
        val reminder = upcoming.reminder
        val id = reminder.id.toInt()
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.resources.noticeTitle(upcoming))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setGroup(GROUP)
            .setAutoCancel(true)
            .setContentIntent(openDeepLink(DeepLinks.item(upcoming.item.id), id))
            .addAction(
                R.drawable.ic_notification,
                context.getString(R.string.action_record),
                openDeepLink(DeepLinks.newEntry(upcoming.item.id, reminder.taskId), id),
            )
        if (withSnooze) {
            builder.addAction(R.drawable.ic_notification, context.getString(R.string.notice_snooze_week), snooze(reminder.id))
        }
        // Sensitive categories show no details on the lock screen.
        if (upcoming.category.isSensitive) {
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            builder.setPublicVersion(
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText(context.getString(R.string.notice_private))
                    .build(),
            )
        }
        return builder.build()
    }

    private fun summary(count: Int): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.resources.getQuantityString(R.plurals.notice_summary, count, count))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()

    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        manager.notify(id, notification)
    }

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Opens the app on [uri]. The new task replaces the old one so Navigation builds the back
     * stack from the start destination (Upcoming) to the deep link.
     */
    private fun openDeepLink(uri: Uri, requestCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun snooze(reminderId: Long): PendingIntent {
        val intent = Intent(context, SnoozeReceiver::class.java).putExtra(EXTRA_REMINDER_ID, reminderId)
        return PendingIntent.getBroadcast(
            context,
            reminderId.toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CHANNEL_ID = "reminders"
        const val GROUP = "bitacora_reminders"
        const val EXTRA_REMINDER_ID = "reminderId"

        /** Reminder ids start at 1, so these never clash with a reminder's notice. */
        const val SUMMARY_ID = 0
        const val TEST_ID = Int.MAX_VALUE

        /** One channel, "Recordatorios", with default importance (SPEC §8). */
        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notice_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
