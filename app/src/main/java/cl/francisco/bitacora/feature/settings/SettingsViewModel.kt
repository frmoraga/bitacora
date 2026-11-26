package cl.francisco.bitacora.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cl.francisco.bitacora.core.debug.SampleDataGenerator
import cl.francisco.bitacora.core.notifications.DailyCheckScheduler
import cl.francisco.bitacora.core.notifications.NotificationControls
import cl.francisco.bitacora.core.security.DeviceLock
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.ThemeMode
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.feature.widget.WidgetPinner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject

/** Feedback of "Probar notificación". */
enum class TestNotificationResult { SENT, BLOCKED }

data class SettingsUiState(
    val loading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val notificationsEnabled: Boolean = true,
    val exactAlarmsAllowed: Boolean = true,
    /** The phone has a fingerprint or a screen lock to open the app with (SPEC §12). */
    val lockAvailable: Boolean = true,
    val testResult: TestNotificationResult? = null,
    /** Debug only: how many test entries were just generated. */
    val sampleGenerated: Int? = null,
    val generatingSample: Boolean = false,
    /** The launcher cannot place the widget from the app: say how to do it by hand. */
    val widgetUnsupported: Boolean = false,
    val today: LocalDate = LocalDate.MIN,
    val zone: ZoneId = ZoneId.systemDefault(),
)

/** Settings (RF-30): notices, privacy, appearance, the widget and the way to categories and the backup. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val dailyCheck: DailyCheckScheduler,
    private val controls: NotificationControls,
    private val deviceLock: DeviceLock,
    private val generateSample: SampleDataGenerator,
    private val widgetPinner: WidgetPinner,
    private val time: TimeProvider,
) : ViewModel() {

    private data class Access(val notificationsEnabled: Boolean, val exactAlarmsAllowed: Boolean, val lockAvailable: Boolean)

    private val access = MutableStateFlow(readAccess())
    private val testResult = MutableStateFlow<TestNotificationResult?>(null)
    private val sample = MutableStateFlow(SampleStatus())
    private val widgetUnsupported = MutableStateFlow(false)

    private data class SampleStatus(val generating: Boolean = false, val generated: Int? = null)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settings,
        access,
        testResult,
        sample,
        widgetUnsupported,
    ) { current, acc, test, sampleStatus, noPin ->
        SettingsUiState(
            loading = false,
            settings = current,
            notificationsEnabled = acc.notificationsEnabled,
            exactAlarmsAllowed = acc.exactAlarmsAllowed,
            lockAvailable = acc.lockAvailable,
            testResult = test,
            sampleGenerated = sampleStatus.generated,
            generatingSample = sampleStatus.generating,
            widgetUnsupported = noPin,
            today = time.today(),
            zone = time.zone(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    /** The user may have changed permissions in the system settings: read them again on resume. */
    fun refreshAccess() {
        access.value = readAccess()
    }

    /** Between 06:00 and 21:00 (SPEC §6). Moves the daily check right away (REPLACE, SPEC §8). */
    fun onNotifyTimeChange(time: LocalTime) {
        val clamped = when {
            time.isBefore(AppSettings.EARLIEST_NOTIFY_TIME) -> AppSettings.EARLIEST_NOTIFY_TIME
            time.isAfter(AppSettings.LATEST_NOTIFY_TIME) -> AppSettings.LATEST_NOTIFY_TIME
            else -> time
        }
        viewModelScope.launch {
            settingsRepository.update { it.copy(notifyTime = clamped) }
            dailyCheck.ensureScheduled(replace = true)
        }
    }

    fun onOverdueRepeatDaysChange(days: Int) {
        viewModelScope.launch { settingsRepository.update { it.copy(overdueRepeatDays = days.coerceAtLeast(0)) } }
    }

    fun onDefaultAdvanceDaysChange(days: Int) {
        val valid = days.coerceIn(Task.ADVANCE_DAYS_RANGE.first, Task.ADVANCE_DAYS_RANGE.last)
        viewModelScope.launch { settingsRepository.update { it.copy(defaultAdvanceDays = valid) } }
    }

    /** Sends the test notice, or asks for the permission when notifications are blocked. */
    fun onTestNotification() {
        if (controls.postTestNotification()) {
            testResult.value = TestNotificationResult.SENT
        } else {
            controls.requestPermission()
            testResult.value = TestNotificationResult.BLOCKED
        }
        refreshAccess()
    }

    fun onTestResultShown() = testResult.update { null }

    /** Without a screen lock on the phone it cannot be turned on (SPEC §12); it can always go off. */
    fun onBiometricLockChange(enabled: Boolean) {
        if (enabled && !deviceLock.isAvailable()) {
            refreshAccess()
            return
        }
        viewModelScope.launch { settingsRepository.update { it.copy(biometricLock = enabled) } }
    }

    /** "Ocultar en apps recientes": FLAG_SECURE, which also blocks screenshots (SPEC §12). */
    fun onSecureScreenChange(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(secureScreen = enabled) } }
    }

    fun onThemeChange(theme: ThemeMode) {
        viewModelScope.launch { settingsRepository.update { it.copy(theme = theme) } }
    }

    /** Only has an effect on Android 12+, where the system offers the wallpaper colors. */
    fun onDynamicColorChange(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(dynamicColor = enabled) } }
    }

    /** "Agregar widget a la pantalla de inicio" (RF-33): the launcher shows its own confirmation. */
    fun onAddWidget() {
        if (!widgetPinner.requestPin()) widgetUnsupported.value = true
    }

    fun onWidgetMessageShown() {
        widgetUnsupported.value = false
    }

    /** Debug builds only: 2.000 entries to check that the lists stay smooth (SPEC §14). */
    fun onGenerateSample() {
        if (sample.value.generating) return
        sample.value = SampleStatus(generating = true)
        viewModelScope.launch {
            val count = generateSample()
            sample.value = SampleStatus(generated = count)
        }
    }

    fun onSampleShown() = sample.update { it.copy(generated = null) }

    /** "Revisar avisos ahora", debug builds only (SPEC §8). */
    fun onRunCheckNow() = dailyCheck.runNow()

    private fun readAccess() = Access(controls.notificationsEnabled(), controls.exactAlarmsAllowed(), deviceLock.isAvailable())
}
