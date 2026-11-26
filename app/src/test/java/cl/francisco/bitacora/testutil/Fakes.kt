package cl.francisco.bitacora.testutil

import cl.francisco.bitacora.core.notifications.DailyCheckScheduler
import cl.francisco.bitacora.core.notifications.NotificationControls
import cl.francisco.bitacora.core.notifications.NotificationPermissionRequester
import cl.francisco.bitacora.core.time.TimeProvider
import androidx.fragment.app.FragmentActivity
import cl.francisco.bitacora.core.security.DeviceLock
import cl.francisco.bitacora.feature.widget.WidgetPinner
import cl.francisco.bitacora.feature.widget.WidgetUpdates
import cl.francisco.bitacora.core.security.UnlockPrompt
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.reminders.NoticePublisher
import cl.francisco.bitacora.domain.reminders.PlannedNotice
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Parses dates written as in the spec: "10-07-2026". */
fun d(text: String): LocalDate = LocalDate.parse(text, DateTimeFormatter.ofPattern("dd-MM-yyyy"))

/**
 * Fixed "today" at noon whose `now()` ticks one millisecond per call, so createdAt values never
 * tie. [fixedNow] pins the exact instant for time-of-day tests.
 */
class FakeTimeProvider(
    var today: LocalDate = d("19-11-2026"),
    private val zone: ZoneId = ZoneId.of("America/Santiago"),
    var fixedNow: Instant? = null,
) : TimeProvider {
    private var tick = 0L

    override fun now(): Instant = fixedNow ?: today.atTime(12, 0).atZone(zone).toInstant().plusMillis(tick++)

    override fun zone(): ZoneId = zone

    override fun today(): LocalDate = fixedNow?.atZone(zone)?.toLocalDate() ?: today

    /** Pins "now" to [time] of [date] in this provider's zone. */
    fun setNow(date: LocalDate, time: java.time.LocalTime) {
        fixedNow = date.atTime(time).atZone(zone).toInstant()
        today = date
    }
}

class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)

    override val settings: Flow<AppSettings> = state

    override suspend fun current(): AppSettings = state.value

    override suspend fun update(transform: (AppSettings) -> AppSettings) = state.update(transform)
}

class RecordingAttachmentFiles : AttachmentFiles {
    val committed = mutableListOf<String>()
    val rolledBack = mutableListOf<String>()
    val deleted = mutableListOf<String>()
    val discarded = mutableListOf<String>()
    val cleanUps = mutableListOf<Set<String>>()

    override suspend fun commit(fileNames: Collection<String>) {
        committed += fileNames
    }

    override suspend fun rollback(fileNames: Collection<String>) {
        rolledBack += fileNames
    }

    override suspend fun delete(fileNames: Collection<String>) {
        deleted += fileNames
    }

    override suspend fun discardPending(fileNames: Collection<String>) {
        discarded += fileNames
    }

    override suspend fun cleanUp(referenced: Set<String>): Int {
        cleanUps += referenced
        return 0
    }
}

/** Keeps every batch of changed reminder ids, in order. */
class RecordingReminderChangeListener : ReminderChangeListener {
    val batches = mutableListOf<Set<Long>>()

    val all: Set<Long> get() = batches.flatten().toSet()

    override suspend fun onRemindersChanged(reminderIds: Set<Long>) {
        batches += reminderIds
    }
}

class FakeNoticePublisher(var allowed: Boolean = true) : NoticePublisher {
    val dayNotices = mutableListOf<PlannedNotice>()
    val timedNotices = mutableListOf<Pair<UpcomingReminder, Instant>>()

    override fun canPublish(): Boolean = allowed

    override fun publishDayNotices(notices: List<PlannedNotice>, today: LocalDate) {
        dayNotices += notices
    }

    override fun publishTimedNotice(upcoming: UpcomingReminder, now: Instant) {
        timedNotices += upcoming to now
    }
}

class RecordingPermissionRequester : NotificationPermissionRequester {
    var requests = 0

    override suspend fun requestIfNeeded() {
        requests++
    }
}

class FakeNotificationControls(
    var enabled: Boolean = true,
    var runtimePermissionMissing: Boolean = false,
    var exactAlarms: Boolean = true,
) : NotificationControls {
    var testsPosted = 0
    var permissionRequests = 0

    override fun notificationsEnabled(): Boolean = enabled

    override fun needsRuntimePermission(): Boolean = runtimePermissionMissing

    override fun exactAlarmsAllowed(): Boolean = exactAlarms

    override fun postTestNotification(): Boolean {
        if (!enabled) return false
        testsPosted++
        return true
    }

    override fun requestPermission() {
        permissionRequests++
    }
}

class FakeDailyCheckScheduler : DailyCheckScheduler {
    val ensured = mutableListOf<Boolean>()
    var runsNow = 0

    override suspend fun ensureScheduled(replace: Boolean) {
        ensured += replace
    }

    override fun runNow() {
        runsNow++
    }
}

/** Whether the phone has a fingerprint or screen lock. */
class FakeDeviceLock(var available: Boolean = true) : DeviceLock {
    override fun isAvailable(): Boolean = available
}

/** Unlocks at once when [succeeds]; counts how many times it was shown. */
class FakeUnlockPrompt(var succeeds: Boolean = true) : UnlockPrompt {
    var shown = 0

    override fun show(activity: FragmentActivity, onUnlocked: () -> Unit) {
        shown++
        if (succeeds) onUnlocked()
    }
}

/** Counts the widget refreshes. */
class FakeWidgetUpdates : WidgetUpdates {
    var refreshes = 0

    override suspend fun refresh() {
        refreshes++
    }
}

/** A launcher that can (or cannot) place the widget from the app. */
class FakeWidgetPinner(var supported: Boolean = true) : WidgetPinner {
    var requests = 0

    override fun requestPin(): Boolean {
        requests++
        return supported
    }
}
