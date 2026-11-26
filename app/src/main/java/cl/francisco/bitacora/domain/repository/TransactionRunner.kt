package cl.francisco.bitacora.domain.repository

/** Runs a block in a single database transaction. Nested calls join the outer transaction. */
interface TransactionRunner {
    suspend fun <T> inTransaction(block: suspend () -> T): T
}
