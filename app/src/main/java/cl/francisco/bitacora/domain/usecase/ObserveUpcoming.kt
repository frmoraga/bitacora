package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.schedule.UpcomingAssembler
import cl.francisco.bitacora.domain.schedule.UpcomingReminder
import cl.francisco.bitacora.domain.schedule.UpcomingSection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Pending reminders of items that are not archived, sorted by effective date (RF-13).
 * Re-emits whenever any of the underlying tables changes.
 */
class ObserveUpcoming @Inject constructor(
    private val reminders: ReminderRepository,
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val readings: MeterReadingRepository,
    private val time: TimeProvider,
) {
    operator fun invoke(): Flow<List<UpcomingReminder>> = combine(
        reminders.observePending(),
        items.observeAll(includeArchived = false),
        categories.observeAll(),
        tasks.observeAll(),
        readings.observeAll(),
    ) { pending, activeItems, allCategories, allTasks, allReadings ->
        UpcomingAssembler.assemble(time.today(), pending, activeItems, allCategories, allTasks, allReadings)
    }

    /** Grouped into Overdue, Today, Next 7 days, Next 30 days, Later and No estimate. */
    fun sections(): Flow<List<UpcomingSection>> =
        invoke().map { UpcomingAssembler.group(time.today(), it) }

    /** The same list, read once (for the daily check in the background). */
    suspend fun current(): List<UpcomingReminder> = UpcomingAssembler.assemble(
        today = time.today(),
        reminders = reminders.getPending(),
        items = items.getAll(),
        categories = categories.getAll(),
        tasks = tasks.getAll(),
        readings = readings.getAll(),
    )
}
