package cl.francisco.bitacora.core.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import cl.francisco.bitacora.R
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** Whether the phone can confirm it is its owner: a fingerprint or the screen lock (SPEC §12). */
interface DeviceLock {
    fun isAvailable(): Boolean
}

/** Asks for the fingerprint or the phone's screen lock to open the app. */
interface UnlockPrompt {
    /** [onUnlocked] runs only on success; cancelling keeps the app locked. */
    fun show(activity: FragmentActivity, onUnlocked: () -> Unit)
}

/**
 * BIOMETRIC_STRONG or the screen lock on Android 11+, BIOMETRIC_WEAK or the screen lock on 8 to
 * 10, where strong biometrics cannot be combined with the device credential (SPEC §12).
 */
internal val UNLOCK_AUTHENTICATORS: Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

class AndroidDeviceLock @Inject constructor(@param:ApplicationContext private val context: Context) : DeviceLock {
    override fun isAvailable(): Boolean =
        BiometricManager.from(context).canAuthenticate(UNLOCK_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
}

class BiometricUnlockPrompt @Inject constructor() : UnlockPrompt {
    override fun show(activity: FragmentActivity, onUnlocked: () -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_prompt_title))
            .setSubtitle(activity.getString(R.string.lock_prompt_subtitle))
            // With the device credential allowed there is no negative button: the system offers it.
            .setAllowedAuthenticators(UNLOCK_AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    abstract fun bindDeviceLock(impl: AndroidDeviceLock): DeviceLock

    @Binds
    abstract fun bindUnlockPrompt(impl: BiometricUnlockPrompt): UnlockPrompt
}
