package cl.francisco.bitacora.core.security

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import cl.francisco.bitacora.core.notifications.ApplicationScope
import cl.francisco.bitacora.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class LockState {
    /** The setting is not read yet: nothing is shown. */
    CHECKING,
    LOCKED,
    UNLOCKED,
}

/**
 * Optional lock (RF-32, SPEC §12): when the app opens and when it comes back after more than a
 * minute in the background. It observes the whole process (ProcessLifecycleOwner), so moving
 * between activities or rotating does not count as leaving.
 *
 * Without a screen lock on the phone there is nothing to unlock with: the app then stays open
 * instead of locking the user out.
 */
@Singleton
class AppLock(
    settings: SettingsRepository,
    private val deviceLock: DeviceLock,
    scope: CoroutineScope,
    private val elapsedMillis: () -> Long,
) : DefaultLifecycleObserver {

    @Inject
    constructor(settings: SettingsRepository, deviceLock: DeviceLock, @ApplicationScope scope: CoroutineScope) :
        this(settings, deviceLock, scope, SystemClock::elapsedRealtime)

    private val mutableState = MutableStateFlow(LockState.CHECKING)
    val state: StateFlow<LockState> = mutableState.asStateFlow()

    @Volatile
    private var enabled: Boolean? = null
    private var backgroundSince: Long? = null

    init {
        // Main.immediate: when the setting is already at hand the state is known before the
        // first frame, so the content never flashes before the lock.
        scope.launch(Dispatchers.Main.immediate) {
            settings.settings.map { it.biometricLock }.distinctUntilChanged().collect { lockOn ->
                val firstRead = enabled == null
                enabled = lockOn
                when {
                    // Opening the app.
                    firstRead -> mutableState.value = if (shouldLock()) LockState.LOCKED else LockState.UNLOCKED
                    // Turned off in Settings. Turning it on keeps the current session open.
                    !lockOn -> mutableState.value = LockState.UNLOCKED
                }
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        backgroundSince = elapsedMillis()
    }

    override fun onStart(owner: LifecycleOwner) {
        val since = backgroundSince ?: return
        backgroundSince = null
        if (elapsedMillis() - since > RELOCK_AFTER_MILLIS && shouldLock()) mutableState.value = LockState.LOCKED
    }

    fun unlock() {
        mutableState.value = LockState.UNLOCKED
    }

    private fun shouldLock(): Boolean = enabled == true && deviceLock.isAvailable()

    companion object {
        const val RELOCK_AFTER_MILLIS = 60_000L
    }
}
