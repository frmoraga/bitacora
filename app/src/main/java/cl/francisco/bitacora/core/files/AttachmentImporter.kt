package cl.francisco.bitacora.core.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.time.BitacoraFormats
import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.PendingAttachment
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

/** What came out of processing a picked file. */
sealed interface ImportResult {
    data class Imported(val attachment: PendingAttachment) : ImportResult

    /** Over 20 MB (RF-19). */
    data class TooLarge(val displayName: String) : ImportResult

    /** Not an image or a PDF the app can read. */
    data class Unreadable(val displayName: String) : ImportResult
}

/**
 * Processes picked files into the pending folder, off the main thread (SPEC §10): photos are
 * turned, reduced and re-encoded by [ImageCompressor], PDFs are copied as they are.
 */
@Singleton
class AttachmentImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val storage: AttachmentStorage,
    private val time: TimeProvider,
) {
    private val resolver get() = context.contentResolver

    /** A photo from the gallery (Photo Picker). */
    suspend fun importImage(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val name = displayNameOf(uri) ?: context.getString(R.string.attachment_default_photo_name)
        compress(name) { resolver.openInputStream(uri) }
    }

    /** A photo the camera app wrote in `cache/camera/`; that file goes once processed. */
    suspend fun importCameraPhoto(file: File): ImportResult = withContext(Dispatchers.IO) {
        val name = context.getString(R.string.attachment_camera_name, BitacoraFormats.shortDate(time.today()))
        try {
            compress(name) { if (file.exists()) file.inputStream() else null }
        } finally {
            file.delete()
        }
    }

    /** A PDF from the system file picker, copied as it is: at most 20 MB. */
    suspend fun importPdf(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val name = displayNameOf(uri) ?: context.getString(R.string.attachment_default_pdf_name)
        val fileName = storage.newFileName("pdf")
        val target = storage.pendingFile(fileName)
        val copied = try {
            resolver.openInputStream(uri)?.use { input -> copyLimited(input, target) }
        } catch (_: IOException) {
            null
        }
        when {
            copied != null && copied < 0 -> {
                target.delete()
                ImportResult.TooLarge(name)
            }
            copied == null || !looksLikePdf(target) -> {
                target.delete()
                ImportResult.Unreadable(name)
            }
            else -> ImportResult.Imported(PendingAttachment(fileName, name, Attachment.MIME_PDF, copied))
        }
    }

    private fun compress(name: String, open: () -> InputStream?): ImportResult {
        val fileName = storage.newFileName("jpg")
        val target = storage.pendingFile(fileName)
        val written = try {
            ImageCompressor.compress(open, target)
        } catch (_: IOException) {
            false
        }
        return when {
            !written -> {
                target.delete()
                ImportResult.Unreadable(name)
            }
            target.length() > Attachment.MAX_SIZE_BYTES -> {
                target.delete()
                ImportResult.TooLarge(name)
            }
            else -> ImportResult.Imported(PendingAttachment(fileName, name, Attachment.MIME_JPEG, target.length()))
        }
    }

    /** Copies up to 20 MB; returns the bytes copied, or -1 when the file is bigger. */
    private fun copyLimited(input: InputStream, target: File): Long {
        target.parentFile?.mkdirs()
        var total = 0L
        target.outputStream().use { output ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > Attachment.MAX_SIZE_BYTES) return -1
                output.write(buffer, 0, read)
            }
        }
        return total
    }

    private fun looksLikePdf(file: File): Boolean = file.exists() && file.inputStream().use { input ->
        val header = ByteArray(PDF_MAGIC.size)
        input.read(header) == header.size && header.contentEquals(PDF_MAGIC)
    }

    /** `OpenableColumns.DISPLAY_NAME`, or the last part of the URI. */
    private fun displayNameOf(uri: Uri): String? {
        val fromProvider = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val fromPath = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast('\\')
        return (fromProvider ?: fromPath)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
        val PDF_MAGIC = "%PDF".toByteArray()
    }
}
