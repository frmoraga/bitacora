package cl.francisco.bitacora.domain.model

import java.time.Instant

/** Photo or PDF copied into the app's private storage and linked to an entry. */
data class Attachment(
    val id: Long = 0,
    val entryId: Long,
    /** Internal name, `UUID.jpg` or `UUID.pdf`, inside `filesDir/attachments/`. */
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Instant = Instant.EPOCH,
) {
    val isPdf: Boolean get() = mimeType == MIME_PDF

    companion object {
        const val MIME_JPEG = "image/jpeg"
        const val MIME_PDF = "application/pdf"
        const val MAX_PER_ENTRY = 10
        const val MAX_SIZE_BYTES = 20L * 1024 * 1024
    }
}

/**
 * A photo or PDF already processed when it was picked (compressed, or copied as is), waiting in
 * the pending folder until its entry is saved (SPEC §10).
 */
data class PendingAttachment(
    val fileName: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
) {
    val isPdf: Boolean get() = mimeType == Attachment.MIME_PDF
}
