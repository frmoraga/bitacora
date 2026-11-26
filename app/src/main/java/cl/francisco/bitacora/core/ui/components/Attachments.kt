package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.files.AttachmentStorage
import cl.francisco.bitacora.core.files.PdfThumbnails
import cl.francisco.bitacora.domain.model.Attachment
import cl.francisco.bitacora.domain.model.PendingAttachment
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** An attachment as the screens show it: saved or still pending, with its file on disk. */
data class AttachmentTile(
    /** Stable key for lists: "saved-12" or "pending-UUID.jpg". */
    val key: String,
    val file: File,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    /** False when the row has no file, e.g. after Android restored the database without them. */
    val available: Boolean = true,
    /** Null while it is still pending. */
    val attachmentId: Long? = null,
) {
    val isPdf: Boolean get() = mimeType == Attachment.MIME_PDF

    companion object {
        /** Checks the file on disk: call it off the main thread. */
        fun saved(attachment: Attachment, storage: AttachmentStorage): AttachmentTile {
            val file = storage.file(attachment.fileName)
            return AttachmentTile(
                key = "saved-${attachment.id}",
                file = file,
                displayName = attachment.displayName,
                mimeType = attachment.mimeType,
                sizeBytes = attachment.sizeBytes,
                available = file.exists(),
                attachmentId = attachment.id,
            )
        }

        fun pending(attachment: PendingAttachment, storage: AttachmentStorage): AttachmentTile = AttachmentTile(
            key = "pending-${attachment.fileName}",
            file = storage.pendingFile(attachment.fileName),
            displayName = attachment.displayName,
            mimeType = attachment.mimeType,
            sizeBytes = attachment.sizeBytes,
        )
    }
}

/**
 * Square thumbnail: the photo with Coil, or the first page of a PDF (SPEC §10). Decorative: the
 * element around it names the file.
 */
@Composable
fun AttachmentThumbnail(tile: AttachmentTile, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !tile.available -> PlaceholderIcon(R.drawable.ic_broken_image)
            tile.isPdf -> PdfPage(tile.file)
            else -> AsyncImage(
                model = tile.file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PdfPage(pdf: File) {
    val cacheDir = LocalContext.current.cacheDir
    val page by produceState<File?>(initialValue = null, pdf) {
        value = withContext(Dispatchers.IO) { PdfThumbnails.firstPage(cacheDir, pdf) }
    }
    val rendered = page
    if (rendered == null) {
        PlaceholderIcon(R.drawable.ic_pdf)
    } else {
        AsyncImage(
            model = rendered,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun PlaceholderIcon(drawable: Int) {
    Icon(
        painter = painterResource(drawable),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
