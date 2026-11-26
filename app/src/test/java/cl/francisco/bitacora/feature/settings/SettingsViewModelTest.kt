package cl.francisco.bitacora.feature.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.domain.model.ThemeMode
import cl.francisco.bitacora.testutil.FakeDailyCheckScheduler
import cl.francisco.bitacora.testutil.FakeDeviceLock
import cl.francisco.bitacora.testutil.FakeTimeProvider
import cl.francisco.bitacora.testutil.FakeWidgetPinner
import cl.francisco.bitacora.testutil.FakeNotificationControls
import cl.francisco.bitacora.testutil.FakeSettingsRepository
import cl.francisco.bitacora.testutil.MainDispatcherRule
import cl.francisco.bitacora.testutil.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SettingsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val app by lazy { TestApp() }
    private val settings = FakeSettingsRepository()
    private val daily = FakeDailyCheckScheduler()
    private val controls = FakeNotificationControls()
    private val deviceLock = FakeDeviceLock()
    private val pinner = FakeWidgetPinner()

    // Created inside each test, once MainDispatcherRule has set the main dispatcher.
    private val viewModel by lazy { SettingsViewModel(settings, daily, controls, deviceLock, app.sampleData, pinner, FakeTimeProvider()) }

    @After
    fun tearDown() = app.close()

    @Test
    fun `changing the notice time keeps it between 06 00 and 21 00 and moves the daily check`() = runTest {
        viewModel.onNotifyTimeChange(LocalTime.of(5, 0))
        assertEquals(LocalTime.of(6, 0), settings.current().notifyTime)
        viewModel.onNotifyTimeChange(LocalTime.of(20, 15))
        assertEquals(LocalTime.of(20, 15), viewModel.uiState.first { it.settings.notifyTime == LocalTime.of(20, 15) }.settings.notifyTime)
        assertEquals(listOf(true, true), daily.ensured)
    }

    @Test
    fun `overdue repetition and default advance notice are saved`() = runTest {
        viewModel.onOverdueRepeatDaysChange(0)
        viewModel.onDefaultAdvanceDaysChange(30)
        assertEquals(0, settings.current().overdueRepeatDays)
        assertEquals(30, settings.current().defaultAdvanceDays)
    }

    @Test
    fun `the test notification is sent, or the permission is asked when blocked`() = runTest {
        viewModel.onTestNotification()
        assertEquals(TestNotificationResult.SENT, viewModel.uiState.first { it.testResult != null }.testResult)
        assertEquals(1, controls.testsPosted)
        viewModel.onTestResultShown()

        controls.enabled = false
        viewModel.onTestNotification()
        val state = viewModel.uiState.first { it.testResult != null }
        assertEquals(TestNotificationResult.BLOCKED, state.testResult)
        assertFalse(state.notificationsEnabled)
        assertEquals(1, controls.permissionRequests)
    }

    @Test
    fun `the lock needs a screen lock on the phone to turn on, and can always turn off`() = runTest {
        viewModel.onBiometricLockChange(true)
        assertTrue(settings.current().biometricLock)
        assertTrue(viewModel.uiState.first { !it.loading }.lockAvailable)

        deviceLock.available = false
        viewModel.onBiometricLockChange(false)
        assertFalse(settings.current().biometricLock)
        viewModel.onBiometricLockChange(true)
        assertFalse(settings.current().biometricLock)
        assertFalse(viewModel.uiState.first { !it.lockAvailable }.lockAvailable)
    }

    @Test
    fun `theme and dynamic color are saved`() = runTest {
        viewModel.onThemeChange(ThemeMode.DARK)
        viewModel.onDynamicColorChange(false)
        assertEquals(ThemeMode.DARK, settings.current().theme)
        assertFalse(settings.current().dynamicColor)
    }

    @Test
    fun `the debug generator creates 2000 entries`() = runTest {
        viewModel.onGenerateSample()
        assertEquals(2_000, viewModel.uiState.first { it.sampleGenerated != null }.sampleGenerated)
        assertEquals(2_000, app.count("entries"))
        assertEquals(10, app.count("items"))
        viewModel.onSampleShown()
        assertEquals(null, viewModel.uiState.first { it.sampleGenerated == null }.sampleGenerated)
    }

    @Test
    fun `adding the widget asks the launcher, or explains how when it cannot`() = runTest {
        viewModel.onAddWidget()
        assertEquals(1, pinner.requests)
        assertFalse(viewModel.uiState.first { !it.loading }.widgetUnsupported)

        pinner.supported = false
        viewModel.onAddWidget()
        assertTrue(viewModel.uiState.first { it.widgetUnsupported }.widgetUnsupported)
        viewModel.onWidgetMessageShown()
        assertFalse(viewModel.uiState.first { !it.widgetUnsupported }.widgetUnsupported)
    }

    @Test
    fun `hiding in recents is saved`() = runTest {
        viewModel.onSecureScreenChange(true)
        assertTrue(settings.current().secureScreen)
        viewModel.onSecureScreenChange(false)
        assertFalse(settings.current().secureScreen)
    }

    @Test
    fun `access is read again on resume and the debug check runs now`() = runTest {
        controls.exactAlarms = false
        viewModel.refreshAccess()
        assertFalse(viewModel.uiState.first { !it.loading && !it.exactAlarmsAllowed }.exactAlarmsAllowed)
        viewModel.onRunCheckNow()
        assertEquals(1, daily.runsNow)
    }
}
