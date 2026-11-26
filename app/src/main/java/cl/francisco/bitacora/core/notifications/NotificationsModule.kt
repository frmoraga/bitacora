package cl.francisco.bitacora.core.notifications

import cl.francisco.bitacora.domain.reminders.NoticePublisher
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Scope that outlives screens: receivers and the app's own start-up work run here. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object ApplicationScopeModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationsModule {
    @Binds
    abstract fun bindNoticePublisher(impl: ReminderNotifier): NoticePublisher

    @Binds
    abstract fun bindReminderChangeListener(impl: AndroidReminderChangeListener): ReminderChangeListener

    @Binds
    abstract fun bindDailyCheckScheduler(impl: ReminderScheduler): DailyCheckScheduler

    @Binds
    abstract fun bindNotificationControls(impl: AndroidNotificationControls): NotificationControls

    @Binds
    abstract fun bindPermissionRequester(impl: NotificationPermissionGate): NotificationPermissionRequester
}
