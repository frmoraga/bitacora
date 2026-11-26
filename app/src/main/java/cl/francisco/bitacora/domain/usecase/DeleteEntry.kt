package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.MeterReadingRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

/**
 * Deletes an entry with its meter reading and attachments (RF-10). Rows go in the transaction
 * (by cascade) and attachment files after the commit (SPEC §10).
 */
class DeleteEntry @Inject constructor(
    private val transaction: TransactionRunner,
    private val entries: EntryRepository,
    private val readings: MeterReadingRepository,
    private val attachments: AttachmentRepository,
    private val recalculate: RecalculateAutoReminders,
    private val attachmentFiles: AttachmentFiles,
    private val changes: ReminderChangeListener,
) {
    private data class Outcome(val fileNames: List<String>, val touched: Set<Long>)

    /** Returns false if the entry did not exist. */
    suspend operator fun invoke(entryId: Long): Boolean {
        val outcome = transaction.inTransaction {
            val entry = entries.get(entryId) ?: return@inTransaction null
            val names = attachments.getByEntry(entryId).map { it.fileName }
            val hadReading = readings.getByEntry(entryId) != null
            entries.delete(entryId)
            val touched = if (hadReading) recalculate.forItem(entry.itemId) else recalculate.forTask(entry.taskId)
            Outcome(names, touched)
        } ?: return false
        attachmentFiles.delete(outcome.fileNames)
        changes.onRemindersChanged(outcome.touched)
        return true
    }
}
