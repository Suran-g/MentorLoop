package io.github.surang.mentorloop.data

import androidx.room.withTransaction
import io.github.surang.mentorloop.app.AppTransactionRunner

class RoomTransactionRunner(
    private val database: MentorLoopDatabase,
) : AppTransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = database.withTransaction(block)
}
