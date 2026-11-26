package cl.francisco.bitacora.feature.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.schedule.WidgetAssembler
import cl.francisco.bitacora.domain.schedule.WidgetContent
import cl.francisco.bitacora.domain.usecase.ObserveUpcoming
import dagger.Binds
import dagger.Module
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Redraws the placed widgets, if any. The daily check calls it after running (section 9). */
interface WidgetUpdates {
    suspend fun refresh()
}

/** Asks the launcher to place the widget (RF-33). False when it cannot be done from the app. */
interface WidgetPinner {
    fun requestPin(): Boolean
}

/** The data of a widget update: Upcoming read once, with the lock setting. */
class WidgetContentLoader @Inject constructor(
    private val observeUpcoming: ObserveUpcoming,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
) {
    suspend fun load(): WidgetContent =
        WidgetAssembler.build(observeUpcoming.current(), time.today(), settings.current().biometricLock)

    fun today(): LocalDate = time.today()
}

/** Glance creates the widget and its receiver itself: they reach Hilt through this. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun widgetContentLoader(): WidgetContentLoader

    fun timeProvider(): TimeProvider
}

/**
 * Keeps the widget current (section 9): on every change of Upcoming or of the lock while the app's
 * process lives, after the daily check, and a minute after midnight so "hoy" and "mañana" move.
 */
@Singleton
class GlanceWidgetUpdates @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val observeUpcoming: ObserveUpcoming,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
) : WidgetUpdates {

    override suspend fun refresh() {
        if (hasWidgets()) UpcomingWidget().updateAll(context)
    }

    /** Runs as long as the process: changes come in bursts (a save touches several tables). */
    @OptIn(FlowPreview::class)
    suspend fun followChanges() {
        combine(observeUpcoming(), settings.settings.map { it.biometricLock }.distinctUntilChanged()) { _, _ -> }
            .debounce(CHANGE_DEBOUNCE_MILLIS)
            .collect { refresh() }
    }

    /** At app start: the midnight refresh exists only while a widget is placed. */
    suspend fun ensureMidnightRefresh() {
        if (hasWidgets()) WidgetMidnightWorker.schedule(context, time, replace = false) else WidgetMidnightWorker.cancel(context)
    }

    private suspend fun hasWidgets(): Boolean =
        GlanceAppWidgetManager(context).getGlanceIds(UpcomingWidget::class.java).isNotEmpty()

    private companion object {
        const val CHANGE_DEBOUNCE_MILLIS = 500L
    }
}

/** A minute after midnight: redraws the widget and schedules the next night. */
@HiltWorker
class WidgetMidnightWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val widgets: WidgetUpdates,
    private val time: TimeProvider,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        widgets.refresh()
        schedule(applicationContext, time, replace = true)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "widget-midnight"

        fun schedule(context: Context, time: TimeProvider, replace: Boolean) {
            val request = OneTimeWorkRequestBuilder<WidgetMidnightWorker>()
                .setInitialDelay(WidgetAssembler.delayUntilNextRefresh(time.now(), time.zone()))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}

/** The widget provider. The first placed widget starts the midnight refresh; the last one stops it. */
class UpcomingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = UpcomingWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val time = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).timeProvider()
        WidgetMidnightWorker.schedule(context, time, replace = false)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetMidnightWorker.cancel(context)
    }
}

/** `requestPinAppWidget` (Android 8+), when the launcher supports it. */
class AndroidWidgetPinner @Inject constructor(@param:ApplicationContext private val context: Context) : WidgetPinner {
    override fun requestPin(): Boolean {
        val manager = context.getSystemService(AppWidgetManager::class.java) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(ComponentName(context, UpcomingWidgetReceiver::class.java), null, null)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WidgetModule {
    @Binds
    abstract fun bindWidgetUpdates(impl: GlanceWidgetUpdates): WidgetUpdates

    @Binds
    abstract fun bindWidgetPinner(impl: AndroidWidgetPinner): WidgetPinner
}
