package cl.francisco.bitacora.domain.usecase

import cl.francisco.bitacora.domain.model.BackupSnapshot
import cl.francisco.bitacora.domain.reminders.ReminderChangeListener
import cl.francisco.bitacora.domain.repository.BackupRepository
import cl.francisco.bitacora.domain.repository.ReminderRepository
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

/** Every row, read in one transaction so the export is consistent (SPEC §11). */
class ReadBackupSnapshot @Inject constructor(
    private val transaction: TransactionRunner,
    private val backups: BackupRepository,
) {
    suspend operator fun invoke(): BackupSnapshot = transaction.inTransaction { backups.snapshot() }
}

sealed interface RestoreResult {
    data object Restored : RestoreResult

    /** The backup is damaged: nothing changed. */
    data class Invalid(val problem: String) : RestoreResult
}

/**
 * Replaces every row with a backup's (SPEC §11, "Importación", steps 4 and 5): in one
 * transaction it deletes everything, inserts the backup keeping its ids and recalculates every
 * automatic reminder. Then the reminders of before and after refresh their notices and alarms.
 * Attachment files are the caller's: they are not in the database.
 */
class RestoreBackup @Inject constructor(
    private val transaction: TransactionRunner,
    private val backups: BackupRepository,
    private val reminders: ReminderRepository,
    private val recalculate: RecalculateAutoReminders,
    private val changes: ReminderChangeListener,
) {
    suspend operator fun invoke(snapshot: BackupSnapshot): RestoreResult {
        snapshot.problem()?.let { return RestoreResult.Invalid(it) }
        val touched = transaction.inTransaction {
            // Archived items have no notices or alarms left to clear.
            val before = reminders.getPending().map { it.id }
            backups.replaceAll(snapshot)
            val recalculated = recalculate.forAll()
            (before + snapshot.reminders.filter { it.isPending }.map { it.id } + recalculated).toSet()
        }
        changes.onRemindersChanged(touched)
        return RestoreResult.Restored
    }
}
