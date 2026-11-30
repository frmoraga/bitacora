package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemDetail
import cl.francisco.bitacora.domain.model.ItemSection
import cl.francisco.bitacora.domain.model.ItemSpending
import cl.francisco.bitacora.domain.model.ItemSummary
import cl.francisco.bitacora.domain.model.LastActivity
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TaskSummary
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.schedule.DueDateCalculator
import cl.francisco.bitacora.domain.schedule.MeterSummary
import cl.francisco.bitacora.domain.schedule.UpcomingAssembler
import cl.francisco.bitacora.domain.text.TextNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import javax.inject.Inject

/** Raw data of the item list; [ObserveItemList.sections] filters and groups it. */
data class ItemListData(
    val items: List<Item>,
    val categories: List<Category>,
    val lastActivities: Map<Long, LastActivity>,
)

/** The item list grouped by category (RF-04), archived items included for the filter. */
class ObserveItemList @Inject constructor(
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val entries: EntryRepository,
) {
    operator fun invoke(): Flow<ItemListData> = combine(
        items.observeAll(includeArchived = true),
        categories.observeAll(),
        entries.observeLastPerItem(),
    ) { allItems, allCategories, last ->
        ItemListData(allItems, allCategories, last.associateBy { it.itemId })
    }

    companion object {
        /** The filter chips: categories with items in view, plus the chosen one (SPEC §16). */
        fun chipCategories(data: ItemListData, showArchived: Boolean, selected: Long?): List<Category> {
            val used = data.items.filter { showArchived || !it.archived }.mapTo(HashSet()) { it.categoryId }
            return data.categories.filter { it.id in used || it.id == selected }
        }

        /**
         * Sections in category order, items by name. [query] matches the item name ignoring case
         * and accents; [categoryId] null means every category.
         */
        fun sections(
            data: ItemListData,
            query: String,
            categoryId: Long?,
            showArchived: Boolean,
        ): List<ItemSection> {
            val needle = TextNormalizer.normalize(query)
            val byCategory = data.items
                .asSequence()
                .filter { showArchived || !it.archived }
                .filter { categoryId == null || it.categoryId == categoryId }
                .filter { needle.isEmpty() || TextNormalizer.normalize(it.name).contains(needle) }
                .groupBy { it.categoryId }
            return data.categories.mapNotNull { category ->
                val items = byCategory[category.id] ?: return@mapNotNull null
                ItemSection(
                    category = category,
                    items = items
                        .sortedBy { TextNormalizer.normalize(it.name) }
                        .map { ItemSummary(it, category, data.lastActivities[it.id]) },
                )
            }
        }
    }
}

/** An item with its tasks, reminders and history (section 9, "Detalle de elemento"). Null once deleted. */
class ObserveItemDetail @Inject constructor(
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val reminders: ReminderRepository,
    private val readings: MeterReadingRepository,
    private val time: TimeProvider,
) {
    private data class Base(val item: Item?, val categories: List<Category>, val tasks: List<Task>, val entries: List<Entry>)

    operator fun invoke(itemId: Long): Flow<ItemDetail?> = combine(
        combine(
            items.observe(itemId),
            categories.observeAll(),
            tasks.observeByItem(itemId),
            entries.observeByItem(itemId),
        ) { item, allCategories, itemTasks, itemEntries -> Base(item, allCategories, itemTasks, itemEntries) },
        reminders.observePendingByItem(itemId),
        readings.observeByItem(itemId),
    ) { base, pending, itemReadings ->
        val item = base.item
        val category = item?.let { base.categories.firstOrNull { it.id == item.categoryId } }
        if (item == null || category == null) {
            null
        } else {
            build(time.today(), item, category, base.tasks, base.entries, pending, itemReadings)
        }
    }

    companion object {
        /** Tasks done most recently first, then never done ones by name. */
        fun build(
            today: LocalDate,
            item: Item,
            category: Category,
            tasks: List<Task>,
            entries: List<Entry>,
            pendingReminders: List<Reminder> = emptyList(),
            readings: List<MeterReading> = emptyList(),
        ): ItemDetail {
            val entriesByTask = entries.groupBy { it.taskId }
            val tasksById = tasks.associateBy { it.id }
            val views = pendingReminders.map { reminder ->
                UpcomingAssembler.build(today, reminder, item, category, reminder.taskId?.let(tasksById::get), readings)
            }
            val autoByTask = views.filter { it.reminder.source == ReminderSource.AUTO }.associateBy { it.reminder.taskId }
            val summaries = tasks
                .map { task ->
                    val taskEntries = entriesByTask[task.id].orEmpty()
                    TaskSummary(task, taskEntries.size, DueDateCalculator.lastEntry(taskEntries), autoByTask[task.id])
                }
                .sortedWith(
                    compareByDescending<TaskSummary> { it.lastEntry?.date }
                        .thenBy { TextNormalizer.normalize(it.task.name) },
                )
            val manual = UpcomingAssembler.sorted(views.filter { it.reminder.source == ReminderSource.MANUAL })
            // Archived items do not remind, so an old reading does not matter there.
            val byMeterPending = !item.archived && views.any { it.repeatsByMeter }
            val meter = item.meterUnit?.let { unit -> MeterSummary.of(unit, readings, byMeterPending, today) }
            return ItemDetail(item, category, summaries, entries, manual, meter, spendingOf(entries, today))
        }

        /** RF-23: this calendar year and in total; null when nothing cost anything. */
        fun spendingOf(entries: List<Entry>, today: LocalDate): ItemSpending? {
            val costs = entries.filter { (it.costClp ?: 0) > 0 }
            if (costs.isEmpty()) return null
            return ItemSpending(
                thisYear = costs.filter { it.date.year == today.year }.sumOf { it.costClp ?: 0 },
                total = costs.sumOf { it.costClp ?: 0 },
            )
        }
    }
}
