package cl.francisco.bitacora.navigation

import androidx.annotation.StringRes
import cl.francisco.bitacora.R
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

// Type-safe Navigation Compose destinations; bitacora:// deep links are in DeepLinks.

@Serializable
data object UpcomingDestination

@Serializable
data object ItemsDestination

@Serializable
data object HistoryDestination

@Serializable
data object SettingsDestination

@Serializable
data class ItemDetailDestination(val itemId: Long)

/** New item when [itemId] is null; [categoryId] preselects a category for a new one. */
@Serializable
data class ItemFormDestination(val itemId: Long? = null, val categoryId: Long? = null)

/** Categories in Settings (RF-31). */
@Serializable
data object CategoriesDestination

/** New category when [categoryId] is null. */
@Serializable
data class CategoryFormDestination(val categoryId: Long? = null)

/** Export and import (SPEC §11); [export] opens the file picker right away (notice of Upcoming). */
@Serializable
data class BackupDestination(val export: Boolean = false)

/** "Nuevo elemento": blank or from a template; [categoryId] carries the list's filter to a blank one. */
@Serializable
data class TemplatePickerDestination(val categoryId: Long? = null)

/** "Punto de partida" of a template (RF-02). */
@Serializable
data class StartingPointDestination(val templateId: String)

/** New task when [taskId] is null. */
@Serializable
data class TaskFormDestination(val itemId: Long, val taskId: Long? = null)

/** New entry when [entryId] is null; [taskId] preselects its task. */
@Serializable
data class EntryFormDestination(val itemId: Long, val taskId: Long? = null, val entryId: Long? = null)

@Serializable
data class EntryDetailDestination(val entryId: Long)

/** The photos of an entry at full screen, starting with [attachmentId]. */
@Serializable
data class PhotoViewerDestination(val entryId: Long, val attachmentId: Long)

/** New manual reminder when [reminderId] is null; [taskId] preselects its task. */
@Serializable
data class ReminderFormDestination(val itemId: Long, val reminderId: Long? = null, val taskId: Long? = null)

/** "Actualizar km" (RF-16): a dialog over the item detail or Upcoming. */
@Serializable
data class MeterReadingDestination(val itemId: Long)

/** "Registrar" from Upcoming: pick the item, then the entry form. */
@Serializable
data object PickItemDestination

/** The three bottom tabs. Everything else opens on top of them. */
enum class TopLevelTab(
    val destination: Any,
    val route: KClass<*>,
    @param:StringRes val labelRes: Int,
) {
    UPCOMING(UpcomingDestination, UpcomingDestination::class, R.string.tab_upcoming),
    ITEMS(ItemsDestination, ItemsDestination::class, R.string.tab_items),
    HISTORY(HistoryDestination, HistoryDestination::class, R.string.tab_history),
}
