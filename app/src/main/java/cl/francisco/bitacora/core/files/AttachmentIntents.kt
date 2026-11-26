package cl.francisco.bitacora.core.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Hands an attachment to another app through FileProvider with a temporary read permission
 * (SPEC §10 and §12). The file itself never leaves the app's private storage.
 */
object AttachmentIntents {

    /** Opens a PDF with the system app. False when no app can open it. */
    fun open(context: Context, file: File, mimeType: String): Boolean {
        val uri = FileProvider.getUriForFile(context, AttachmentStorage.authority(context), file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(context, intent)
    }

    /** Shares a photo or PDF with ACTION_SEND. */
    fun share(context: Context, file: File, mimeType: String, displayName: String, chooserTitle: String): Boolean {
        val uri = FileProvider.getUriForFile(context, AttachmentStorage.authority(context), file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The chooser needs the URI in ClipData to pass the read permission on.
        send.clipData = ClipData.newUri(context.contentResolver, displayName, uri)
        val chooser = Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return start(context, chooser)
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
