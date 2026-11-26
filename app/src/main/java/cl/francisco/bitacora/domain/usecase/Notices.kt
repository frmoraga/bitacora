package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.reminders.DailyCheckSchedule
import cl.francisco.bitacora.domain.reminders.NoticePlanner
import cl.francisco.bitacora.domain.reminders.NoticePublisher
import cl.francisco.bitacora.domain.reminders.TimedNoticeCalculator
import cl.francisco.bitacora.domain.reminders.TimedNoticeDecision
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import cl.francisco.bitacora.domain.schedule.UpcomingAssembler
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

sealed interface DailyCheckResult {
    /** Before the configured time or after 22:00: nothing posted. */
    data object OutsideWindow : DailyCheckResult

    /** Notifications are blocked: nothing posted nor marked, so they come back once allowed. */
    data object NotificationsBlocked : DailyCheckResult

    data class Posted(val count: Int) : DailyCheckResult
}

/**
 * The daily check of SPEC §8: plans today's notices with [NoticePlanner], posts them and stores
 * `lastNotifiedOn = today` in one transaction.
 */
class RunDailyCheck @Inject constructor(
    private val observeUpcoming: ObserveUpcoming,
    private val reminders: ReminderRepository,
    private val transaction: TransactionRunner,
    private val settings: SettingsRepository,
    private val publisher: NoticePublisher,
    private val time: TimeProvider,
) {
    /** [ignoreWindow] is for "Revisar avisos ahora" in debug builds. */
    suspend operator fun invoke(ignoreWindow: Boolean = false): DailyCheckResult {
        val current = settings.current()
        val localTime = time.now().atZone(time.zone()).toLocalTime()
        if (!ignoreWindow && !DailyCheckSchedule.isOpen(localTime, current.notifyTime)) return DailyCheckResult.OutsideWindow
        if (!publisher.canPublish()) return DailyCheckResult.NotificationsBlocked

        val today = time.today()
        val notices = NoticePlanner.plan(today, observeUpcoming.current(), current)
        if (notices.isEmpty()) return DailyCheckResult.Posted(0)
        publisher.publishDayNotices(notices, today)
        transaction.inTransaction {
            notices.forEach { notice ->
                reminders.get(notice.upcoming.reminder.id)?.let { reminders.update(it.copy(lastNotifiedOn = today)) }
            }
        }
        return DailyCheckResult.Posted(notices.size)
    }
}

/** Exact-time notices of reminders with a time (SPEC §5.11). */
class TimedReminders @Inject constructor(
    private val reminders: ReminderRepository,
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val readings: MeterReadingRepository,
    private val publisher: NoticePublisher,
    private val time: TimeProvider,
) {
    /** Whether the reminder needs an alarm now, and when. */
    suspend fun decision(reminderId: Long): TimedNoticeDecision {
        val reminder = reminders.get(reminderId) ?: return TimedNoticeDecision.Cancel
        val item = items.get(reminder.itemId) ?: return TimedNoticeDecision.Cancel
        return TimedNoticeCalculator.decide(reminder, item.archived, time.now(), time.zone())
    }

    /** Pending reminders with a time of items that are not archived. */
    suspend fun timedReminderIds(): List<Long> = reminders.getPending().filter { it.dueTime != null }.map { it.id }

    /**
     * Posts the exact notice when it is still due: pending, not sent yet and, if [expectedNoticeAt]
     * is given (the alarm's), with that same notice time. Stores `timedNotifiedAt`.
     * Returns true if it was posted.
     */
    suspend fun deliver(reminderId: Long, expectedNoticeAt: Instant?): Boolean {
        val reminder = reminders.get(reminderId) ?: return false
        val item = items.get(reminder.itemId) ?: return false
        val zone = time.zone()
        val now = time.now()
        if (expectedNoticeAt != null && TimedNoticeCalculator.noticeAt(reminder, zone) != expectedNoticeAt) return false
        val due = when (val decision = TimedNoticeCalculator.decide(reminder, item.archived, now, zone)) {
            TimedNoticeDecision.NotifyNow -> true
            // An exact alarm may fire a moment early.
            is TimedNoticeDecision.ScheduleAt -> Duration.between(now, decision.at) <= EARLY_TOLERANCE
            TimedNoticeDecision.Cancel -> false
        }
        if (!due || !publisher.canPublish()) return false
        val category = categories.get(item.categoryId) ?: return false
        val upcoming = UpcomingAssembler.build(
            today = time.today(),
            reminder = reminder,
            item = item,
            category = category,
            task = reminder.taskId?.let { tasks.get(it) },
            itemReadings = readings.getByItem(item.id),
        )
        publisher.publishTimedNotice(upcoming, now)
        reminders.update(reminder.copy(timedNotifiedAt = now))
        return true
    }

    private companion object {
        val EARLY_TOLERANCE: Duration = Duration.ofMinutes(1)
    }
}
