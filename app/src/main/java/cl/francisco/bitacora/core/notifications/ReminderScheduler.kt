package cl.francisco.bitacora.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.reminders.DailyCheckSchedule
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.usecase.RunDailyCheck
import cl.francisco.bitacora.feature.widget.WidgetUpdates
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Schedules the daily check. An interface so screens can be tested without WorkManager. */
interface DailyCheckScheduler {
    /** KEEP when the app opens; [replace] when the notice time changes in Settings (SPEC §8). */
    suspend fun ensureScheduled(replace: Boolean)

    /** "Revisar avisos ahora" (debug builds): runs right away, ignoring the time window. */
    fun runNow()
}

@Singleton
class ReminderScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
) : DailyCheckScheduler {

    override suspend fun ensureScheduled(replace: Boolean) {
        // Recomputed on every run in the current zone, so daylight saving changes are covered.
        val delay = DailyCheckSchedule.delayUntilNext(time.now().atZone(time.zone()), settings.current().notifyTime)
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        val policy = if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    override fun runNow() {
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInputData(workDataOf(DailyReminderWorker.KEY_IGNORE_WINDOW to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RUN_NOW_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val WORK_NAME = "daily-reminders"
        const val RUN_NOW_NAME = "daily-reminders-now"
    }
}

/**
 * The daily check (SPEC §8): outside its window it posts nothing; then it schedules itself again
 * for the next occurrence of the notice time. WorkManager keeps it across reboots.
 */
@HiltWorker
class DailyReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runDailyCheck: RunDailyCheck,
    private val scheduler: DailyCheckScheduler,
    private val widgets: WidgetUpdates,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ignoreWindow = inputData.getBoolean(KEY_IGNORE_WINDOW, false)
        val outcome = runCatching { runDailyCheck(ignoreWindow) }
        // The widget follows each daily check too (section 9).
        runCatching { widgets.refresh() }
        // A manual run does not move the daily schedule.
        if (!ignoreWindow) scheduler.ensureScheduled(replace = true)
        return if (outcome.isSuccess) Result.success() else Result.failure()
    }

    companion object {
        const val KEY_IGNORE_WINDOW = "ignoreWindow"
    }
}
