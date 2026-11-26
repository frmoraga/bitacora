package cl.francisco.bitacora.core.security

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import cl.francisco.bitacora.domain.model.AppSettings
import cl.francisco.bitacora.testutil.FakeDeviceLock
import cl.francisco.bitacora.testutil.FakeSettingsRepository
import cl.francisco.bitacora.testutil.MainDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** RF-32: on opening the app and when coming back after more than a minute. */
class AppLockTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private var now = 0L
    /** AppLock does not look at the owner: the process lifecycle is the only one it observes. */
    private val owner = object : LifecycleOwner {
        override val lifecycle: Lifecycle get() = throw UnsupportedOperationException()
    }

    private fun lock(enabled: Boolean, settings: FakeSettingsRepository = FakeSettingsRepository(AppSettings(biometricLock = enabled)), device: FakeDeviceLock = FakeDeviceLock()) =
        AppLock(settings, device, CoroutineScope(SupervisorJob()), elapsedMillis = { now })

    @Test
    fun `opens locked when the lock is on, unlocked when off`() {
        assertEquals(LockState.LOCKED, lock(enabled = true).state.value)
        assertEquals(LockState.UNLOCKED, lock(enabled = false).state.value)
    }

    @Test
    fun `without a screen lock on the phone it never locks the user out`() {
        assertEquals(LockState.UNLOCKED, lock(enabled = true, device = FakeDeviceLock(available = false)).state.value)
    }

    @Test
    fun `locks again only after more than a minute in the background`() {
        val appLock = lock(enabled = true)
        appLock.unlock()

        appLock.onStop(owner)
        now += 60_000
        appLock.onStart(owner)
        assertEquals(LockState.UNLOCKED, appLock.state.value)

        appLock.onStop(owner)
        now += 60_001
        appLock.onStart(owner)
        assertEquals(LockState.LOCKED, appLock.state.value)
    }

    @Test
    fun `turning it on keeps the session open, turning it off unlocks`() = runTest {
        val settings = FakeSettingsRepository(AppSettings(biometricLock = false))
        val appLock = lock(enabled = false, settings = settings)

        settings.update { it.copy(biometricLock = true) }
        assertEquals(LockState.UNLOCKED, appLock.state.value)

        appLock.onStop(owner)
        now += 120_000
        appLock.onStart(owner)
        assertEquals(LockState.LOCKED, appLock.state.value)

        settings.update { it.copy(biometricLock = false) }
        assertEquals(LockState.UNLOCKED, appLock.state.value)
    }
}
