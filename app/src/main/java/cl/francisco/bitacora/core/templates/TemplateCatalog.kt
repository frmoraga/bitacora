package cl.francisco.bitacora.core.templates

import android.content.Context
import androidx.annotation.StringRes
import cl.francisco.bitacora.R
import cl.francisco.bitacora.domain.model.IntervalUnit
import cl.francisco.bitacora.domain.model.Item
import cl.francisco.bitacora.domain.model.ItemTemplate
import cl.francisco.bitacora.domain.model.Recurrence
import cl.francisco.bitacora.domain.model.StartingQuestion
import cl.francisco.bitacora.domain.model.TemplateTask
import cl.francisco.bitacora.domain.model.TimeInterval
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The templates of SPEC §13, in code. Names come from strings.xml like the seeded categories,
 * whose names also say where each template goes.
 */
@Singleton
class TemplateCatalog @Inject constructor(@param:ApplicationContext private val context: Context) {

    val templates: List<ItemTemplate> by lazy { DEFINITIONS.map { it.toTemplate(context) } }

    fun find(id: String): ItemTemplate? = templates.firstOrNull { it.id == id }

    /** Detail of the entries "Punto de partida" creates (RF-02). */
    val initialEntryDetail: String get() = context.getString(R.string.starting_point_initial_entry)

    private class TaskDefinition(@param:StringRes val name: Int, val recurrence: Recurrence, val advanceDays: Int?)

    private class Definition(
        val id: String,
        @param:StringRes val name: Int,
        val emoji: String,
        @param:StringRes val category: Int,
        val tasks: List<TaskDefinition>,
        val meterUnit: String? = null,
        val question: StartingQuestion = StartingQuestion.LAST_TIME,
    ) {
        fun toTemplate(context: Context) = ItemTemplate(
            id = id,
            name = context.getString(name),
            emoji = emoji,
            categoryName = context.getString(category),
            tasks = tasks.map { TemplateTask(context.getString(it.name), it.recurrence, it.advanceDays) },
            meterUnit = meterUnit,
            question = question,
        )
    }

    companion object {
        const val CAR = "car"

        private fun months(count: Int) = Recurrence(TimeInterval(count, IntervalUnit.MONTHS))

        private fun task(@StringRes name: Int, recurrence: Recurrence, advanceDays: Int?) = TaskDefinition(name, recurrence, advanceDays)

        private val DEFINITIONS = listOf(
            Definition(
                "shower_filter", R.string.template_shower_filter, "🚿", R.string.seed_category_home,
                listOf(task(R.string.template_task_filter_change, months(6), 7)),
            ),
            Definition(
                "water_heater", R.string.template_water_heater, "🔥", R.string.seed_category_home,
                listOf(task(R.string.template_task_maintenance, months(12), 14)),
            ),
            Definition(
                "extinguisher", R.string.template_extinguisher, "🧯", R.string.seed_category_home,
                listOf(task(R.string.template_task_extinguisher_check, months(12), 14)),
            ),
            Definition(
                "air_conditioner", R.string.template_air_conditioner, "❄️", R.string.seed_category_home,
                listOf(
                    task(R.string.template_task_filter_cleaning, months(3), 7),
                    task(R.string.template_task_technical_maintenance, months(12), 14),
                ),
            ),
            Definition(
                CAR, R.string.template_car, "🚗", R.string.seed_category_vehicles,
                listOf(
                    task(R.string.template_task_oil_change, Recurrence(TimeInterval(6, IntervalUnit.MONTHS), meter = 10_000), 14),
                    task(R.string.template_task_vehicle_inspection, months(12), 30),
                    task(R.string.template_task_circulation_permit, months(12), 30),
                    task(R.string.template_task_tire_rotation, Recurrence(meter = 10_000), 7),
                ),
                meterUnit = Item.METER_KM,
            ),
            Definition(
                "dentist", R.string.template_dentist, "🦷", R.string.seed_category_health,
                listOf(task(R.string.template_task_checkup, months(6), 14)),
            ),
            Definition(
                "doctor", R.string.template_doctor, "🩺", R.string.seed_category_health,
                listOf(
                    task(R.string.template_task_preventive_checkup, months(12), 30),
                    // Does not repeat: no advance notice of its own.
                    task(R.string.template_task_consultation, Recurrence.NONE, null),
                ),
            ),
            Definition(
                "eye_doctor", R.string.template_eye_doctor, "👓", R.string.seed_category_health,
                listOf(task(R.string.template_task_eye_exam, months(12), 30)),
            ),
            Definition(
                "pet", R.string.template_pet, "🐾", R.string.seed_category_pets,
                listOf(
                    task(R.string.template_task_annual_vaccine, months(12), 14),
                    task(R.string.template_task_deworming, months(3), 7),
                    task(R.string.template_task_vet_checkup, months(12), 14),
                ),
            ),
            Definition(
                "document", R.string.template_document, "📄", R.string.seed_category_documents,
                listOf(task(R.string.template_task_renewal, Recurrence.NONE, 60)),
                question = StartingQuestion.EXPIRY,
            ),
        )
    }
}
