package cl.francisco.bitacora.core.templates

import android.content.Context
import androidx.annotation.StringRes
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.templates.CategoryCatalog.Key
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
 * The templates of SPEC §13, in code and in category order. Names come from strings.xml; each
 * template points at a suggested category of [CategoryCatalog].
 */
@Singleton
class TemplateCatalog @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val categories: CategoryCatalog,
) {

    val templates: List<ItemTemplate> by lazy { DEFINITIONS.map { it.toTemplate(context, categories) } }

    fun find(id: String): ItemTemplate? = templates.firstOrNull { it.id == id }

    /** Detail of the entries "Punto de partida" creates (RF-02). */
    val initialEntryDetail: String get() = context.getString(R.string.starting_point_initial_entry)

    private class TaskDefinition(@param:StringRes val name: Int, val recurrence: Recurrence, val advanceDays: Int?)

    private class Definition(
        val id: String,
        @param:StringRes val name: Int,
        val emoji: String,
        val category: Key,
        val tasks: List<TaskDefinition>,
        val meterUnit: String? = null,
        val question: StartingQuestion = StartingQuestion.LAST_TIME,
    ) {
        fun toTemplate(context: Context, categories: CategoryCatalog) = ItemTemplate(
            id = id,
            name = context.getString(name),
            emoji = emoji,
            category = categories.suggestion(category),
            tasks = tasks.map { TemplateTask(context.getString(it.name), it.recurrence, it.advanceDays) },
            meterUnit = meterUnit,
            question = question,
        )
    }

    companion object {
        const val CAR = "car"

        private fun weeks(count: Int) = Recurrence(TimeInterval(count, IntervalUnit.WEEKS))

        private fun months(count: Int) = Recurrence(TimeInterval(count, IntervalUnit.MONTHS))

        private fun monthsOrKm(count: Int, km: Long) = Recurrence(TimeInterval(count, IntervalUnit.MONTHS), meter = km)

        private fun km(value: Long) = Recurrence(meter = value)

        private fun task(@StringRes name: Int, recurrence: Recurrence, advanceDays: Int?) = TaskDefinition(name, recurrence, advanceDays)

        /** A single repeating task. */
        private fun simple(id: String, @StringRes name: Int, emoji: String, category: Key, @StringRes task: Int, recurrence: Recurrence, advanceDays: Int) =
            Definition(id, name, emoji, category, listOf(task(task, recurrence, advanceDays)))

        /** An identity document: asks when it expires and reminds 60 days before. */
        private fun document(id: String, @StringRes name: Int, emoji: String) = Definition(
            id, name, emoji, Key.DOCUMENTS,
            listOf(task(R.string.template_task_renewal, Recurrence.NONE, 60)),
            question = StartingQuestion.EXPIRY,
        )

        private val DEFINITIONS = listOf(
            // Hogar
            simple("shower_filter", R.string.template_shower_filter, "🚿", Key.HOME, R.string.template_task_filter_change, months(6), 7),
            simple("water_heater", R.string.template_water_heater, "🔥", Key.HOME, R.string.template_task_maintenance, months(12), 14),
            simple("extinguisher", R.string.template_extinguisher, "🧯", Key.HOME, R.string.template_task_extinguisher_check, months(12), 14),
            Definition(
                "air_conditioner", R.string.template_air_conditioner, "❄️", Key.HOME,
                listOf(
                    task(R.string.template_task_filter_cleaning, months(3), 7),
                    task(R.string.template_task_technical_maintenance, months(12), 14),
                ),
            ),
            simple("water_filter", R.string.template_water_filter, "💧", Key.HOME, R.string.template_task_cartridge_change, months(6), 7),
            simple("smoke_detector", R.string.template_smoke_detector, "🚨", Key.HOME, R.string.template_task_battery_change, months(12), 7),
            simple("washing_machine", R.string.template_washing_machine, "🧺", Key.HOME, R.string.template_task_single_filter_cleaning, months(3), 7),
            simple("range_hood", R.string.template_range_hood, "🍳", Key.HOME, R.string.template_task_single_filter_cleaning, months(3), 7),
            simple("mattress", R.string.template_mattress, "🛏️", Key.HOME, R.string.template_task_mattress_flip, months(6), 7),
            simple("pest_control", R.string.template_pest_control, "🐜", Key.HOME, R.string.template_task_fumigation, months(12), 14),
            simple("gutters", R.string.template_gutters, "🌧️", Key.HOME, R.string.template_task_cleaning, months(12), 30),
            simple("fireplace", R.string.template_fireplace, "🧱", Key.HOME, R.string.template_task_cleaning_and_check, months(12), 30),
            // Vehículos
            Definition(
                CAR, R.string.template_car, "🚗", Key.VEHICLES,
                listOf(
                    task(R.string.template_task_oil_change, monthsOrKm(6, 10_000), 14),
                    task(R.string.template_task_vehicle_inspection, months(12), 30),
                    task(R.string.template_task_circulation_permit, months(12), 30),
                    task(R.string.template_task_tire_rotation, km(10_000), 7),
                    task(R.string.template_task_alignment, km(10_000), 7),
                ),
                meterUnit = Item.METER_KM,
            ),
            Definition(
                "motorcycle", R.string.template_motorcycle, "🏍️", Key.VEHICLES,
                listOf(
                    task(R.string.template_task_motorcycle_oil_change, monthsOrKm(6, 3_000), 7),
                    task(R.string.template_task_vehicle_inspection, months(12), 30),
                    task(R.string.template_task_circulation_permit, months(12), 30),
                ),
                meterUnit = Item.METER_KM,
            ),
            simple("bicycle", R.string.template_bicycle, "🚲", Key.VEHICLES, R.string.template_task_maintenance, months(6), 7),
            // Salud
            simple("dentist", R.string.template_dentist, "🦷", Key.HEALTH, R.string.template_task_checkup, months(6), 14),
            Definition(
                "doctor", R.string.template_doctor, "🩺", Key.HEALTH,
                listOf(
                    task(R.string.template_task_preventive_checkup, months(12), 30),
                    // Does not repeat: no advance notice of its own.
                    task(R.string.template_task_consultation, Recurrence.NONE, null),
                ),
            ),
            simple("eye_doctor", R.string.template_eye_doctor, "👓", Key.HEALTH, R.string.template_task_eye_exam, months(12), 30),
            simple("specialist", R.string.template_specialist, "🏥", Key.HEALTH, R.string.template_task_checkup, months(12), 30),
            simple("blood_test", R.string.template_blood_test, "🩸", Key.HEALTH, R.string.template_task_blood_test, months(12), 14),
            simple("flu_vaccine", R.string.template_flu_vaccine, "💉", Key.HEALTH, R.string.template_task_annual_vaccine, months(12), 14),
            Definition(
                "contact_lenses", R.string.template_contact_lenses, "👁️", Key.HEALTH,
                listOf(
                    task(R.string.template_task_lens_change, months(1), 3),
                    task(R.string.template_task_lens_case_change, months(3), 7),
                ),
            ),
            simple("prescription", R.string.template_prescription, "💊", Key.HEALTH, R.string.template_task_prescription_renewal, months(3), 7),
            // Mascotas
            Definition(
                "pet", R.string.template_pet, "🐾", Key.PETS,
                listOf(
                    task(R.string.template_task_annual_vaccine, months(12), 14),
                    task(R.string.template_task_deworming, months(3), 7),
                    task(R.string.template_task_vet_checkup, months(12), 14),
                ),
            ),
            simple("pet_grooming", R.string.template_pet_grooming, "🐩", Key.PETS, R.string.template_task_bath_and_trim, months(2), 7),
            // Documentos y trámites
            document("document", R.string.template_document, "📄"),
            document("id_card", R.string.template_id_card, "🆔"),
            document("passport", R.string.template_passport, "🛂"),
            document("driver_license", R.string.template_driver_license, "🚦"),
            simple("tax_return", R.string.template_tax_return, "🧾", Key.DOCUMENTS, R.string.template_task_tax_return, months(12), 30),
            // Pagos y suscripciones
            simple("insurance", R.string.template_insurance, "🛡️", Key.PAYMENTS, R.string.template_task_renewal, months(12), 30),
            simple("subscription", R.string.template_subscription, "🔁", Key.PAYMENTS, R.string.template_task_renewal, months(12), 14),
            // Tecnología
            Definition(
                "computer", R.string.template_computer, "💻", Key.TECHNOLOGY,
                listOf(
                    task(R.string.template_task_backup, months(1), 3),
                    task(R.string.template_task_internal_cleaning, months(12), 14),
                ),
            ),
            simple("passwords", R.string.template_passwords, "🔑", Key.TECHNOLOGY, R.string.template_task_password_review, months(12), 14),
            // Jardín y plantas
            Definition(
                "indoor_plants", R.string.template_indoor_plants, "🌿", Key.GARDEN,
                listOf(
                    task(R.string.template_task_fertilize, months(1), 3),
                    task(R.string.template_task_repot, months(12), 14),
                ),
            ),
            simple("lawn", R.string.template_lawn, "🌱", Key.GARDEN, R.string.template_task_fertilize, months(3), 7),
            simple("trees", R.string.template_trees, "🌳", Key.GARDEN, R.string.template_task_pruning, months(12), 30),
            simple("irrigation", R.string.template_irrigation, "💦", Key.GARDEN, R.string.template_task_check, months(12), 14),
            simple("lawn_mower", R.string.template_lawn_mower, "🚜", Key.GARDEN, R.string.template_task_maintenance, months(12), 14),
            // Cuidado personal
            simple("haircut", R.string.template_haircut, "💇", Key.PERSONAL_CARE, R.string.template_task_haircut, weeks(6), 3),
            simple("toothbrush", R.string.template_toothbrush, "🦷", Key.PERSONAL_CARE, R.string.template_task_toothbrush_change, months(3), 3),
            // Deporte
            Definition(
                "running_shoes", R.string.template_running_shoes, "👟", Key.SPORTS,
                listOf(task(R.string.template_task_shoes_change, km(700), 7)),
                meterUnit = Item.METER_KM,
            ),
            simple("gym", R.string.template_gym, "🏋️", Key.SPORTS, R.string.template_task_membership_renewal, months(12), 14),
        )
    }
}
