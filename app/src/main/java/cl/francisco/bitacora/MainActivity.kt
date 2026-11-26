package cl.francisco.bitacora

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.francisco.bitacora.core.notifications.NotificationPermissionGate
import cl.francisco.bitacora.core.security.AppLock
import cl.francisco.bitacora.core.security.LockState
import cl.francisco.bitacora.core.security.UnlockPrompt
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme
import cl.francisco.bitacora.core.ui.theme.shouldUseDarkTheme
import cl.francisco.bitacora.feature.lock.LockScreen
import cl.francisco.bitacora.navigation.BitacoraNavHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single activity. It extends FragmentActivity because BiometricPrompt requires it. Notification
 * deep links arrive as explicit `bitacora://` intents that the NavHost handles. While the app is
 * locked (RF-32) the lock screen covers the navigation, which stays composed with its state.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    @Inject
    lateinit var permissionGate: NotificationPermissionGate

    @Inject
    lateinit var appLock: AppLock

    @Inject
    lateinit var unlockPrompt: UnlockPrompt

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val lockState by appLock.state.collectAsStateWithLifecycle()
            val darkTheme = shouldUseDarkTheme(uiState.themeMode)

            // "Ocultar en apps recientes" also blocks screenshots (SPEC §12).
            LaunchedEffect(uiState.secureScreen) {
                if (uiState.secureScreen) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            LaunchedEffect(lockState) { if (lockState == LockState.LOCKED) askToUnlock() }

            // The app theme can differ from the system one, so system bar icons follow the app.
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme },
                )
                onDispose {}
            }

            // RF-26: the permission is asked when the first reminder is saved, never on start.
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(permissionGate) {
                permissionGate.requests.collect {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            BitacoraTheme(darkTheme = darkTheme, dynamicColor = uiState.dynamicColor) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val hidden = lockState != LockState.UNLOCKED
                    // Hidden from TalkBack too while locked.
                    Box(modifier = if (hidden) Modifier.clearAndSetSemantics {} else Modifier) { BitacoraNavHost() }
                    when (lockState) {
                        LockState.CHECKING -> Surface(modifier = Modifier.fillMaxSize()) {}
                        LockState.LOCKED -> LockScreen(onUnlock = ::askToUnlock)
                        LockState.UNLOCKED -> Unit
                    }
                }
            }
        }
    }

    private fun askToUnlock() = unlockPrompt.show(this) { appLock.unlock() }

    private companion object {
        // Same scrims androidx.activity uses by default for three-button navigation.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
