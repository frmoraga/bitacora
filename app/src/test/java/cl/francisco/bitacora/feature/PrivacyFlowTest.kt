package cl.francisco.bitacora.feature

import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.testutil.FakeTimeProvider
import cl.francisco.bitacora.testutil.FakeUnlockPrompt
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Lock, "Ocultar en apps recientes" and the backup notice on the real app (SPEC §12, RF-29, RF-32). */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class PrivacyFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var unlockPrompt: FakeUnlockPrompt

    @Inject
    lateinit var items: ItemRepository

    @Inject
    lateinit var time: FakeTimeProvider

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

    @Test
    fun `with the lock on the app opens locked and unlocks with the prompt`() {
        runBlocking { settings.update { it.copy(biometricLock = true) } }
        unlockPrompt.succeeds = false
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText(text(R.string.lock_title))
            // The prompt opened by itself and was cancelled: the app stays locked.
            assertEquals(1, unlockPrompt.shown)
            compose.onNodeWithText(text(R.string.tab_items)).assertDoesNotExist()

            unlockPrompt.succeeds = true
            compose.onNodeWithText(text(R.string.action_unlock)).performClick()
            compose.waitForText(text(R.string.tab_items))
            compose.onNodeWithText(text(R.string.lock_title)).assertDoesNotExist()
        }
    }

    @Test
    fun `hiding in recents sets FLAG_SECURE on the window`() {
        runBlocking { settings.update { it.copy(secureScreen = true) } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText(text(R.string.tab_upcoming))
            scenario.onActivity { activity ->
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            }
        }
    }

    @Test
    fun `the backup notice of Upcoming opens the export picker`() {
        runBlocking {
            items.insert(Item(categoryId = 1, name = "Filtro de ducha"))
            time.today = d("25-12-2026")
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForText(text(R.string.upcoming_backup_never))
            compose.onNodeWithText(text(R.string.backup_export_action)).performClick()
            compose.waitForText(text(R.string.backup_export_warning))
            scenario.onActivity { activity ->
                val request = shadowOf(activity).nextStartedActivityForResult.intent
                assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.action)
                assertEquals("bitacora-2026-12-25.zip", request.getStringExtra(Intent.EXTRA_TITLE))
            }
        }
    }
}
