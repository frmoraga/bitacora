package cl.francisco.bitacora.feature

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.francisco.bitacora.MainActivity
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.notifications.ReminderNotifier
import cl.francisco.bitacora.core.notifications.SnoozeReceiver
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.usecase.EntryDraft
import cl.francisco.bitacora.domain.usecase.ItemDraft
import cl.francisco.bitacora.domain.usecase.SaveEntry
import cl.francisco.bitacora.domain.usecase.SaveEntryResult
import cl.francisco.bitacora.domain.usecase.SaveItem
import cl.francisco.bitacora.domain.usecase.SaveItemResult
import cl.francisco.bitacora.domain.usecase.SaveTask
import cl.francisco.bitacora.domain.usecase.TaskDraft
import cl.francisco.bitacora.navigation.DeepLinks
import cl.francisco.bitacora.testutil.d
import cl.francisco.bitacora.testutil.textField
import cl.francisco.bitacora.testutil.waitForNode
import cl.francisco.bitacora.testutil.waitForText
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import javax.inject.Inject

/** Notification taps and actions on the real app (SPEC §8). Today is 19-11-2026. */
@HiltAndroidTest
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h914dp")
@RunWith(AndroidJUnit4::class)
class NotificationFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var categories: CategoryRepository

    @Inject
    lateinit var reminders: ReminderRepository

    @Inject
    lateinit var saveItem: SaveItem

    @Inject
    lateinit var saveTask: SaveTask

    @Inject
    lateinit var saveEntry: SaveEntry

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var itemId = 0L
    private var taskId = 0L

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            val home = requireNotNull(categories.findByName("Hogar")).id
            itemId = (saveItem(ItemDraft(categoryId = home, name = "Filtro de ducha")) as SaveItemResult.Saved).itemId
            saveTask(TaskDraft(itemId = itemId, name = "Cambio de filtro", recurrence = Recurrence(TimeInterval(6, IntervalUnit.MONTHS))))
            // Due 10-11-2026: overdue.
            taskId = (saveEntry(EntryDraft(itemId = itemId, taskName = "Cambio de filtro", date = d("10-05-2026"))) as SaveEntryResult.Saved).taskId
        }
    }

    /** What a notification tap sends: an explicit intent in a new task. */
    private fun launch(uri: android.net.Uri): ActivityScenario<MainActivity> = ActivityScenario.launch(
        Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )

    @Test
    fun `tapping a notice opens its item`() {
        launch(DeepLinks.item(itemId)).use {
            compose.waitForText("Cada 6 meses", substring = true)
            // Item detail: the name is in the top bar and in the header.
            compose.onAllNodesWithText("Filtro de ducha").assertCountEquals(2)
        }
    }

    @Test
    fun `Registrar opens the entry form with the task`() {
        launch(DeepLinks.newEntry(itemId, taskId)).use {
            compose.waitForNode(textField(context.getString(R.string.entry_field_task)))
            compose.onNodeWithText("Cambio de filtro").assertExists()
        }
    }

    @Test
    fun `snooze one week from the notice`() {
        val reminderId = runBlocking { reminders.getPending().single().id }
        context.sendBroadcast(
            Intent(context, SnoozeReceiver::class.java).putExtra(ReminderNotifier.EXTRA_REMINDER_ID, reminderId),
        )
        shadowOf(Looper.getMainLooper()).idle()

        // The receiver finishes on a background coroutine.
        val deadline = System.currentTimeMillis() + 10_000
        var snoozed = runBlocking { reminders.get(reminderId)?.snoozedUntil }
        while (snoozed == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
            snoozed = runBlocking { reminders.get(reminderId)?.snoozedUntil }
        }
        assertEquals(d("26-11-2026"), snoozed)
    }
}
