package cl.francisco.bitacora

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import cl.francisco.bitacora.core.notifications.ApplicationScope
import cl.francisco.bitacora.core.notifications.DailyCheckScheduler
import cl.francisco.bitacora.core.notifications.ReminderNotifier
import cl.francisco.bitacora.core.notifications.TimedReminderScheduler
import cl.francisco.bitacora.core.security.AppLock
import cl.francisco.bitacora.domain.usecase.CleanUpAttachmentFiles
import cl.francisco.bitacora.feature.widget.GlanceWidgetUpdates
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point: Hilt, WorkManager with Hilt workers (the default initializer is removed
 * in the manifest), the notification channel and, on every start, the daily check and the exact
 * alarms (SPEC §8) and, at most once a day, the cleanup of attachment files (SPEC §10). The app
 * lock observes the process lifecycle from here (RF-32), and the widget follows the data (RF-33).
 */
@HiltAndroidApp
class BitacoraApp :
    Application(),
    Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var dailyScheduler: DailyCheckScheduler

    @Inject
    lateinit var timedScheduler: TimedReminderScheduler

    @Inject
    lateinit var cleanUpAttachmentFiles: CleanUpAttachmentFiles

    @Inject
    lateinit var appLock: AppLock

    @Inject
    lateinit var widgets: GlanceWidgetUpdates

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        ReminderNotifier.createChannel(this)
        // The lock follows the whole process to and from the background (RF-32).
        ProcessLifecycleOwner.get().lifecycle.addObserver(appLock)
        scope.launch {
            dailyScheduler.ensureScheduled(replace = false)
            timedScheduler.rescheduleAll()
            cleanUpAttachmentFiles()
            widgets.ensureMidnightRefresh()
        }
        // A placed widget follows every change while the process lives (RF-33).
        scope.launch { widgets.followChanges() }
    }
}
