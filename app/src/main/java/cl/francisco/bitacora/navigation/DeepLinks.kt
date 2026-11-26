package cl.francisco.bitacora.navigation

import android.net.Uri
import androidx.core.net.toUri

/**
 * `bitacora://` links used by notifications (SPEC §8) and the widget (RF-33). They are always sent
 * in explicit intents to MainActivity, so no other app can open them.
 */
object DeepLinks {
    const val ITEM_PATTERN = "bitacora://item/{itemId}"
    const val NEW_ENTRY_PATTERN = "bitacora://entry/new?itemId={itemId}&taskId={taskId}"

    /** "Registrar" without an item: pick it first, as from Upcoming. */
    const val PICK_ITEM = "bitacora://entry/pick"

    fun item(itemId: Long): Uri = "bitacora://item/$itemId".toUri()

    fun pickItem(): Uri = PICK_ITEM.toUri()

    fun newEntry(itemId: Long, taskId: Long?): Uri {
        val task = taskId?.let { "&taskId=$it" }.orEmpty()
        return "bitacora://entry/new?itemId=$itemId$task".toUri()
    }
}
