package cl.francisco.bitacora.domain.model

/** How "Punto de partida" asks about a template's tasks (SPEC §13). */
enum class StartingQuestion {
    /** "¿Cuándo fue la última vez?" for each repeating task: each answer becomes an entry. */
    LAST_TIME,

    /** "¿Cuándo vence?" for documents: the answer becomes a manual reminder. */
    EXPIRY,
}

/** A task a template creates. Null [advanceDays] means the default from Settings. */
data class TemplateTask(
    val name: String,
    val recurrence: Recurrence = Recurrence.NONE,
    val advanceDays: Int? = null,
)

/**
 * A ready-made item with its usual tasks and intervals (SPEC §13). Templates live in code;
 * everything they create can be edited afterwards.
 */
data class ItemTemplate(
    val id: String,
    val name: String,
    val emoji: String,
    /** The suggested category it goes in; created from "Punto de partida" when missing. */
    val category: CategorySuggestion,
    val tasks: List<TemplateTask>,
    val meterUnit: String? = null,
    val question: StartingQuestion = StartingQuestion.LAST_TIME,
) {
    val categoryName: String get() = category.name

    /** The tasks "Punto de partida" asks about: the repeating ones, or all of them for documents. */
    val askedTasks: List<TemplateTask>
        get() = if (question == StartingQuestion.EXPIRY) tasks else tasks.filter { it.recurrence.repeats }
}
