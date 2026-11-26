package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.ItemDeletionSummary
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.AttachmentFiles
import cl.francisco.bitacora.domain.repository.AttachmentRepository
import cl.francisco.bitacora.domain.repository.EntryRepository
import cl.francisco.bitacora.domain.repository.ItemRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

/**
 * Archiving hides the item and silences its reminders without touching its history; unarchiving
 * brings them back (RF-03). Reminders are kept: Upcoming and the daily check skip archived items,
 * and the change listener cancels or reschedules their notices and exact alarms.
 */
class SetItemArchived @Inject constructor(
    private val items: ItemRepository,
    private val reminders: ReminderRepository,
    private val changes: ReminderChangeListener,
) {
    /** Returns false if the item does not exist. */
    suspend operator fun invoke(itemId: Long, archived: Boolean): Boolean {
        val item = items.get(itemId) ?: return false
        if (item.archived == archived) return true
        items.update(item.copy(archived = archived))
        // Archiving silences its notices and alarms; unarchiving brings the alarms back.
        changes.onRemindersChanged(reminders.getPendingByItem(itemId).map { it.id }.toSet())
        return true
    }
}

/** Deletes an item with everything it has (RF-03). Files go after the commit (SPEC §10). */
class DeleteItem @Inject constructor(
    private val transaction: TransactionRunner,
    private val items: ItemRepository,
    private val entries: EntryRepository,
    private val attachments: AttachmentRepository,
    private val reminders: ReminderRepository,
    private val attachmentFiles: AttachmentFiles,
    private val changes: ReminderChangeListener,
) {
    /** How many entries and attachments the deletion takes, for the confirmation. */
    suspend fun summary(itemId: Long): ItemDeletionSummary? {
        items.get(itemId) ?: return null
        return ItemDeletionSummary(
            entries = entries.countByItem(itemId),
            attachments = attachments.getByItem(itemId).size,
        )
    }

    /** Returns false if the item did not exist. */
    suspend operator fun invoke(itemId: Long): Boolean {
        var removed: Set<Long> = emptySet()
        val fileNames = transaction.inTransaction {
            items.get(itemId) ?: return@inTransaction null
            val names = attachments.getByItem(itemId).map { it.fileName }
            removed = reminders.getPendingByItem(itemId).map { it.id }.toSet()
            // Tasks, entries, readings, reminders and attachment rows go by cascade.
            items.delete(itemId)
            names
        } ?: return false
        attachmentFiles.delete(fileNames)
        changes.onRemindersChanged(removed)
        return true
    }
}
