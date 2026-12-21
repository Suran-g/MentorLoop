package io.github.surang.mentorloop.app

/**
 * Small transaction boundary shared by tool action application. Production wraps Room writes in
 * a database transaction; tests use the immediate implementation over shared in-memory stores.
 */
interface AppTransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

object ImmediateAppTransactionRunner : AppTransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = block()
}
