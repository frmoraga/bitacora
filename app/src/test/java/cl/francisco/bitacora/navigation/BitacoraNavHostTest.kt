package cl.francisco.bitacora.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The app opens on Upcoming with the three tabs (phase 0), now with Hilt ViewModels. */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class BitacoraNavHostTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = compose.activity.getString(id)

    @Test
    fun `opens on Upcoming and switches between the three tabs`() {
        compose.waitForText(text(R.string.upcoming_empty_title))

        compose.onNodeWithText(text(R.string.tab_items)).performClick()
        compose.waitForText(text(R.string.items_empty_title))

        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        compose.waitForText(text(R.string.history_empty_title))
        compose.onNodeWithText(text(R.string.history_empty_title)).assertIsDisplayed()
    }

    @Test
    fun `the gear opens Settings without the bottom bar and back returns`() {
        compose.onNodeWithContentDescription(text(R.string.action_settings)).performClick()
        compose.waitForText(text(R.string.settings_test_notification))
        compose.onNodeWithText(text(R.string.tab_items)).assertDoesNotExist()

        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()
        compose.waitForText(text(R.string.upcoming_empty_title))
    }
}
