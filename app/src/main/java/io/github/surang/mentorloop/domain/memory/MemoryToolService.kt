package io.github.surang.mentorloop.domain.memory

import io.github.surang.mentorloop.app.AppTransactionRunner
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MemoryFactUpsert
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionChange
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.tools.MemorySaveValidation
import io.github.surang.mentorloop.domain.tools.MemoryToolValidator
import io.github.surang.mentorloop.domain.tools.MemoryTools
import io.github.surang.mentorloop.platform.AppClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface MemorySaveOutcome {
    data class Applied(
        val action: PendingAction,
        val upserts: List<MemoryFactUpsert>,
    ) : MemorySaveOutcome

    data class Failed(val action: PendingAction) : MemorySaveOutcome
}

/**
 * Application service for `save_memory`. Valid calls upsert facts and record an automatically
 * applied [PendingAction] (no confirmation card); invalid calls record only a failed action so
 * neither memory nor any other data changes.
 */
class MemoryToolService(
    private val memoryFactStore: MemoryFactStore,
    private val pendingActionStore: PendingActionStore,
    private val clock: AppClock,
    private val transactionRunner: AppTransactionRunner,
) {
    private val mutationMutex = Mutex()

    suspend fun save(
        rawArgumentsJson: String,
        sourceMessageId: Long?,
    ): MemorySaveOutcome = mutationMutex.withLock {
        val nowMillis = clock.now().toEpochMilli()
        val storedArguments = rawArgumentsJson.take(MAX_STORED_ARGUMENTS)
        return when (val validation = MemoryToolValidator.validate(rawArgumentsJson)) {
            is MemorySaveValidation.Invalid -> {
                val failed = pendingActionStore.create(
                    PendingAction(
                        toolName = MemoryTools.SAVE_MEMORY,
                        argumentsJson = storedArguments,
                        title = "无法执行：${MemoryTools.displayName(MemoryTools.SAVE_MEMORY)}",
                        summary = validation.message,
                        changes = emptyList(),
                        status = PendingActionStatus.Failed,
                        errorDetail = validation.message,
                        createdAt = nowMillis,
                        resolvedAt = nowMillis,
                    ),
                )
                MemorySaveOutcome.Failed(failed)
            }

            is MemorySaveValidation.Valid -> {
                val outcome = transactionRunner.run {
                    val upserts = validation.facts.map { input ->
                        memoryFactStore.upsert(
                            input = input,
                            sourceMessageId = sourceMessageId,
                            nowMillis = nowMillis,
                        )
                    }
                    val changes = upserts.map { upsert ->
                        PendingActionChange(
                            label = "记忆 · ${MemoryCopy.categoryLabel(upsert.fact.category)}",
                            before = if (upsert.created) null else upsert.previousContent,
                            after = upsert.fact.content,
                        )
                    }
                    val createdCount = upserts.count { it.created }
                    val updatedCount = upserts.size - createdCount
                    val summary = buildString {
                        append("已自动保存 ${upserts.size} 条记忆")
                        if (createdCount > 0 || updatedCount > 0) {
                            append("（新增 $createdCount 条，更新 $updatedCount 条）")
                        }
                        append("；可在设置中编辑或删除。")
                    }
                    val action = pendingActionStore.create(
                        PendingAction(
                            toolName = MemoryTools.SAVE_MEMORY,
                            argumentsJson = validation.canonicalArgumentsJson,
                            title = "保存记忆（${upserts.size} 条）",
                            summary = summary,
                            changes = changes,
                            status = PendingActionStatus.Applied,
                            errorDetail = null,
                            createdAt = nowMillis,
                            resolvedAt = nowMillis,
                        ),
                    )
                    MemorySaveOutcome.Applied(action = action, upserts = upserts)
                }
                outcome
            }
        }
    }

    private companion object {
        const val MAX_STORED_ARGUMENTS = 4000
    }
}
