package cl.francisco.bitacora.data

import androidx.room.withTransaction
import cl.francisco.bitacora.core.database.BitacoraDatabase
import cl.francisco.bitacora.domain.repository.TransactionRunner
import javax.inject.Inject

class RoomTransactionRunner @Inject constructor(
    private val database: BitacoraDatabase,
) : TransactionRunner {
    override suspend fun <T> inTransaction(block: suspend () -> T): T = database.withTransaction(block)
}
