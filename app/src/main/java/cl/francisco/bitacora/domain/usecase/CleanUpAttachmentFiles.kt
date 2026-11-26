package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.core.time.TimeProvider
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.SettingsRepository
import javax.inject.Inject

/**
 * At app start, at most once a day: deletes attachment files without a row and temporary files
 * (pending, camera) more than a day old (SPEC §10).
 */
class CleanUpAttachmentFiles @Inject constructor(
    private val attachments: AttachmentRepository,
    private val files: AttachmentFiles,
    private val settings: SettingsRepository,
    private val time: TimeProvider,
) {
    /** How many files went, or null when it already ran today. */
    suspend operator fun invoke(): Int? {
        val today = time.today()
        if (settings.current().lastFilesCleanupOn == today) return null
        val deleted = files.cleanUp(attachments.getAllFileNames().toSet())
        settings.update { it.copy(lastFilesCleanupOn = today) }
        return deleted
    }
}
