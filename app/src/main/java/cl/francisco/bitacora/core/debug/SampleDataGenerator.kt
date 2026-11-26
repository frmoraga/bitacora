package cl.francisco.bitacora.core.debug

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import cl.francisco.bitacora.domain.usecase.RecalculateAutoReminders
import javax.inject.Inject
import kotlin.random.Random

/**
 * Debug builds only (Settings, SPEC §14): many entries to check that the lists stay smooth. The
 * names are test data, not UI text. Always the same data for the same count.
 */
class SampleDataGenerator @Inject constructor(
    private val transaction: TransactionRunner,
    private val categories: CategoryRepository,
    private val items: ItemRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    /** Creates [count] entries over the last three years in a set of test items. Returns how many. */
    suspend operator fun invoke(count: Int = DEFAULT_COUNT): Int {
        val today = time.today()
        val random = Random(SEED)
        val allCategories = categories.getAll()
        if (allCategories.isEmpty()) return 0
        val touched = transaction.inTransaction {
            val taskIds = ITEMS.flatMapIndexed { index, name ->
                val category = allCategories[index % allCategories.size]
                val itemId = items.insert(Item(categoryId = category.id, name = "$name (prueba)"))
                TASKS.mapIndexed { taskIndex, taskName ->
                    val recurrence = Recurrence(TimeInterval(3 * (taskIndex + 1), IntervalUnit.MONTHS))
                    itemId to tasks.insert(Task(itemId = itemId, name = taskName, recurrence = recurrence, advanceDays = 7))
                }
            }
            repeat(count) { number ->
                val (itemId, taskId) = taskIds[random.nextInt(taskIds.size)]
                entries.insert(
                    Entry(
                        itemId = itemId,
                        taskId = taskId,
                        date = today.minusDays(random.nextLong(DAYS_BACK)),
                        description = "Registro de prueba ${number + 1}",
                        place = PLACES[random.nextInt(PLACES.size)],
                        costClp = if (random.nextInt(3) == 0) random.nextLong(5_000, 200_000) else null,
                    ),
                )
            }
            recalculate.forAll()
        }
        changes.onRemindersChanged(touched)
        return count
    }

    companion object {
        const val DEFAULT_COUNT = 2_000
        private const val SEED = 19
        private const val DAYS_BACK = 3L * 365
        private val ITEMS = listOf(
            "Auto", "Moto", "Filtro de ducha", "Calefont", "Dentista",
            "Médico general", "Oftalmólogo", "Perro", "Notebook", "Bicicleta",
        )
        private val TASKS = listOf("Mantención", "Revisión", "Limpieza")
        private val PLACES = listOf("Taller del barrio", "Clínica Dávila", "Ferretería", "Veterinaria", "En casa")
    }
}
