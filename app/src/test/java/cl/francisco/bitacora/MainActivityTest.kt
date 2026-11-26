package cl.francisco.bitacora

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.testutil.waitForText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Smoke test with the real Hilt application and modules: the activity starts, Hilt builds the
 * graph (ViewModels, Room on disk, DataStore) and the Upcoming tab is shown.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = BitacoraApp::class)
class MainActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `the app opens on the Upcoming tab`() {
        val activity = compose.activity
        compose.waitForText(activity.getString(R.string.upcoming_empty_title))
        compose.onNodeWithText(activity.getString(R.string.tab_items)).assertIsDisplayed()
        compose.onNodeWithText(activity.getString(R.string.tab_history)).assertIsDisplayed()
    }
}
