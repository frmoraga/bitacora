package cl.francisco.bitacora.feature

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.model.ThemeMode
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.testutil.textField
import cl.francisco.bitacora.testutil.waitForNode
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
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Appearance and categories from Settings (RF-30, RF-31). */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class SettingsFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var categories: CategoryRepository

    @Before
    fun setUp() = hilt.inject()

    private fun text(id: Int) = compose.activity.getString(id)

    private fun listRow(name: String) = hasText(name) and !hasSetTextAction()

    private fun openSettings() {
        compose.onNodeWithContentDescription(text(R.string.action_settings)).performClick()
        compose.waitForText(text(R.string.settings_test_notification))
    }

    @Test
    fun `the theme is chosen in Settings`() {
        openSettings()
        compose.onNodeWithText(text(R.string.theme_dark)).performScrollTo().performClick()
        compose.waitUntil(5_000) { runBlocking { settings.current().theme == ThemeMode.DARK } }
    }

    @Test
    fun `a category is created, renamed and marked sensitive from Settings`() {
        openSettings()
        compose.onNodeWithText(text(R.string.settings_categories_row)).performScrollTo().performClick()
        compose.waitForText("Documentos y trámites")

        compose.onNodeWithText(text(R.string.categories_new)).performClick()
        compose.waitForNode(textField(text(R.string.category_name)))
        compose.onNode(textField(text(R.string.category_name))).performTextInput("Jardín")
        // The emoji with one tap, from the suggested ones.
        compose.onNodeWithText("🔧").performClick()
        compose.onNodeWithText(text(R.string.category_sensitive)).performClick()
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        // The name typed in the form matches too: wait for the row of the list.
        compose.waitForNode(listRow("Jardín"))

        compose.onNode(listRow("Jardín")).performClick()
        compose.waitForNode(textField(text(R.string.category_name)))
        compose.onNode(textField(text(R.string.category_name))).performTextClearance()
        compose.onNode(textField(text(R.string.category_name))).performTextInput("Patio")
        compose.onNodeWithText(text(R.string.action_save)).performClick()
        compose.waitForNode(listRow("Patio"))

        runBlocking {
            val patio = requireNotNull(categories.findByName("patio"))
            assertTrue(patio.isSensitive)
            assertEquals("🔧", patio.emoji)
            assertEquals(12, categories.getAll().size)
        }
    }

    /** Phase 11 is done when a missing suggested category comes back from Categories. */
    @Test
    fun `a missing suggested category is added from Categories`() {
        runBlocking { categories.delete(requireNotNull(categories.findByName("Jardín y plantas")).id) }
        openSettings()
        compose.onNodeWithText(text(R.string.settings_categories_row)).performScrollTo().performClick()
        compose.waitForText("Documentos y trámites")

        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.categories_suggested)))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Jardín y plantas"))
        compose.onNodeWithText("Jardín y plantas").performClick()
        compose.waitUntil(5_000) { runBlocking { categories.findByName("jardin y plantas") != null } }
        // No suggestions left: the section goes away.
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text(R.string.categories_suggested)).fetchSemanticsNodes().isEmpty() }
        runBlocking { assertEquals("🌱", categories.findByName("jardin y plantas")?.emoji) }
    }
}
