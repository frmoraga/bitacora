package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Category
import cl.francisco.bitacora.domain.model.CategorySuggestion
import cl.francisco.bitacora.domain.model.Entry
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.MeterReading
import cl.francisco.bitacora.domain.model.Reminder
import cl.francisco.bitacora.domain.model.ReminderSource
import cl.francisco.bitacora.domain.model.ReminderState
import cl.francisco.bitacora.domain.model.StartingQuestion
import cl.francisco.bitacora.domain.model.Task
import cl.francisco.bitacora.domain.model.TemplateTask
import cl.francisco.bitacora.domain.model.TimeInterval
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.CategoryRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import cl.francisco.bitacora.domain.repository.TaskRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import java.time.LocalDate
import javax.inject.Inject

/** One answer of "Punto de partida": when it was last done (or when it expires) and at what meter. */
data class StartingPointAnswer(
    val taskName: String,
    val date: LocalDate? = null,
    val meter: Long? = null,
)

/** What "Punto de partida" submits (RF-02). Every answer is optional. */
data class StartingPointDraft(
    val template: ItemTemplate,
    val name: String,
    val categoryId: Long?,
    /** With no [categoryId]: the template's category, which the user does not have yet, is created. */
    val newCategory: CategorySuggestion? = null,
    val answers: List<StartingPointAnswer> = emptyList(),
    /** The meter today, for templates with one: the first reading of the projection. */
    val currentMeter: Long? = null,
    /** "Registro inicial": the detail of the entries the answers create. */
    val initialEntryDetail: String,
)

enum class StartingPointError {
    NAME_REQUIRED,
    NAME_TOO_LONG,
    CATEGORY_REQUIRED,

    /** A "last time" in the future. */
    FUTURE_DATE,

    /** A meter value without the date it was read. */
    METER_WITHOUT_DATE,
    NEGATIVE_METER,

    /** A repetition changed with "Cambiar" is empty or out of range. */
    INVALID_REPETITION,
}

sealed interface CreateFromTemplateResult {
    /** [reminds] is true when something will remind: ask for the notification permission. */
    data class Created(val itemId: Long, val reminds: Boolean) : CreateFromTemplateResult

    /** [taskNames] are the answers with a problem; [repetitionTaskNames], the tasks with a wrong repetition. */
    data class Invalid(
        val errors: Set<StartingPointError>,
        val taskNames: Set<String> = emptySet(),
        val repetitionTaskNames: Set<String> = emptySet(),
    ) : CreateFromTemplateResult
}

/**
 * Creates an item from a template with its tasks and, from the answers of "Punto de partida",
 * an entry "Registro inicial" per task (with its meter reading) or, for documents, a manual
 * reminder on the expiry date, all in one transaction (RF-02, SPEC §13). When the user does not
 * have the template's category, it is created last in the same transaction.
 */
class CreateFromTemplate @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val categories: CategoryRepository,
    private val tasks: TaskRepository,
    private val entries: EntryRepository,
    private val readings: MeterReadingRepository,
    private val reminders: ReminderRepository,
    private val recalculate: RecalculateAutoReminders,
    private val settings: SettingsRepository,
    private val changes: ReminderChangeListener,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(draft: StartingPointDraft): CreateFromTemplateResult {
        val today = time.today()
        validate(draft, today)?.let { return it }
        val defaultAdvanceDays = settings.current().defaultAdvanceDays
        val template = draft.template
        val answers = draft.answers.filter { it.date != null }.associateBy { it.taskName }

        val touched = mutableSetOf<Long>()
        val result = transaction.inTransaction {
            val categoryId = when (val chosen = draft.categoryId) {
                null -> {
                    val suggestion = checkNotNull(draft.newCategory)
                    // Someone may have added it in the meantime: never a duplicate name.
                    categories.findByName(suggestion.name)?.id ?: categories.insert(
                        Category(
                            name = suggestion.name,
                            emoji = suggestion.emoji,
                            isSensitive = suggestion.isSensitive,
                            sortOrder = categories.nextSortOrder(),
                        ),
                    )
                }
                else -> chosen.takeIf { categories.get(it) != null }
                    ?: return@inTransaction CreateFromTemplateResult.Invalid(setOf(StartingPointError.CATEGORY_REQUIRED))
            }
            val itemId = items.insert(
                Item(categoryId = categoryId, name = draft.name.trim(), emoji = template.emoji, meterUnit = template.meterUnit),
            )
            for (templateTask in template.tasks) {
                val advanceDays = templateTask.advanceDays ?: defaultAdvanceDays
                val taskId = tasks.insert(
                    Task(itemId = itemId, name = templateTask.name, recurrence = templateTask.recurrence, advanceDays = advanceDays),
                )
                val answer = answers[templateTask.name] ?: continue
                val date = checkNotNull(answer.date)
                when (template.question) {
                    StartingQuestion.LAST_TIME -> {
                        val entryId = entries.insert(
                            Entry(itemId = itemId, taskId = taskId, date = date, description = draft.initialEntryDetail),
                        )
                        if (answer.meter != null && template.meterUnit != null) {
                            readings.insert(MeterReading(itemId = itemId, entryId = entryId, date = date, value = answer.meter))
                        }
                    }
                    StartingQuestion.EXPIRY -> touched += reminders.insert(
                        Reminder(
                            itemId = itemId,
                            taskId = taskId,
                            source = ReminderSource.MANUAL,
                            title = templateTask.name,
                            dueDate = date,
                            advanceDays = advanceDays,
                            state = ReminderState.PENDING,
                        ),
                    )
                }
            }
            val current = draft.currentMeter
            if (current != null && template.meterUnit != null) {
                readings.insert(MeterReading(itemId = itemId, date = today, value = current))
            }
            touched += recalculate.forItem(itemId)
            CreateFromTemplateResult.Created(itemId, reminds = touched.isNotEmpty())
        }
        if (result is CreateFromTemplateResult.Created) changes.onRemindersChanged(touched)
        return result
    }

    private fun validate(draft: StartingPointDraft, today: LocalDate): CreateFromTemplateResult.Invalid? {
        val errors = mutableSetOf<StartingPointError>()
        val name = draft.name.trim()
        if (name.isEmpty()) errors += StartingPointError.NAME_REQUIRED
        if (name.codePointCount(0, name.length) > Item.NAME_MAX_LENGTH) errors += StartingPointError.NAME_TOO_LONG
        if (draft.categoryId == null && draft.newCategory == null) errors += StartingPointError.CATEGORY_REQUIRED
        if ((draft.currentMeter ?: 0) < 0) errors += StartingPointError.NEGATIVE_METER

        val wrongTasks = mutableSetOf<String>()
        if (draft.template.question == StartingQuestion.LAST_TIME) {
            for (answer in draft.answers) {
                val date = answer.date
                val problems = buildSet {
                    if (date != null && date.isAfter(today)) add(StartingPointError.FUTURE_DATE)
                    if (answer.meter != null && date == null) add(StartingPointError.METER_WITHOUT_DATE)
                    if ((answer.meter ?: 0) < 0) add(StartingPointError.NEGATIVE_METER)
                }
                if (problems.isNotEmpty()) wrongTasks += answer.taskName
                errors += problems
            }
        }
        // The template may come with repetitions changed in "Punto de partida" (phase 12).
        val wrongRepetitions = draft.template.tasks.filterNot { it.hasValidRepetition() }.map { it.name }.toSet()
        if (wrongRepetitions.isNotEmpty()) errors += StartingPointError.INVALID_REPETITION
        return if (errors.isEmpty()) null else CreateFromTemplateResult.Invalid(errors, wrongTasks, wrongRepetitions)
    }

    private fun TemplateTask.hasValidRepetition(): Boolean =
        recurrence.time?.let { it.value in TimeInterval.VALID_RANGE } != false &&
            recurrence.meter?.let { it > 0 } != false &&
            advanceDays?.let { it in Task.ADVANCE_DAYS_RANGE } != false
}
