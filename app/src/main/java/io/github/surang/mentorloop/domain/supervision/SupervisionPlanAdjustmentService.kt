package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.app.AppTransactionRunner
import io.github.surang.mentorloop.data.PendingActionStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.tools.PlanAdjustmentValidationResult
import io.github.surang.mentorloop.domain.tools.SupervisionPlanAdjustmentValidator
import io.github.surang.mentorloop.domain.tools.SupervisionPlanTools
import io.github.surang.mentorloop.platform.AppClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface PlanAdjustmentOutcome {
    data class Applied(
        val action: PendingAction,
        val plan: SupervisionPlan,
    ) : PlanAdjustmentOutcome

    data class Rejected(val action: PendingAction) : PlanAdjustmentOutcome
}

sealed interface PlanUndoOutcome {
    data class Undone(
        val action: PendingAction,
        val plan: SupervisionPlan,
    ) : PlanUndoOutcome

    data class AlreadyUndone(val action: PendingAction) : PlanUndoOutcome

    data class NotUndoable(val action: PendingAction?) : PlanUndoOutcome

    data class Failed(val message: String) : PlanUndoOutcome
}

/**
 * Application service for `update_supervision_plan`. Valid adjustments apply automatically:
 * the previous plan is snapshotted, the updated plan is persisted, an Applied action record is
 * created, and [SupervisionEngine.onPlanEdited] reschedules active check-ins/alarms. Invalid
 * adjustments persist only a Failed action and never touch plan/scheduling state. Undo restores
 * the snapshotted plan and scheduled check-ins, guarded by a mutex and persisted status so a
 * second undo/apply cannot repeat.
 */
class SupervisionPlanAdjustmentService(
    private val clock: AppClock,
    private val planStore: SupervisionPlanStore,
    private val scheduleStore: SupervisionScheduleStore,
    private val todoStore: TodoStore,
    private val pendingActionStore: PendingActionStore,
    private val transactionRunner: AppTransactionRunner,
    private val supervisionEngine: SupervisionEngine,
) {
    private val mutationMutex = Mutex()

    suspend fun adjust(rawArgumentsJson: String): PlanAdjustmentOutcome = mutationMutex.withLock {
        val nowMillis = clock.now().toEpochMilli()
        val today = clock.localDate()
        val storedArguments = rawArgumentsJson.take(MAX_STORED_ARGUMENTS)
        val plan = planStore.loadPlan(today)
        val validation = if (plan == null) {
            PlanAdjustmentValidationResult.Invalid("今天还没有督导计划，无法调整。")
        } else {
            SupervisionPlanAdjustmentValidator.validate(
                rawArgumentsJson = rawArgumentsJson,
                plan = plan,
                schedule = scheduleStore.schedule.first(),
                todos = todoStore.todos.first(),
                nowMillis = nowMillis,
            )
        }
        when (validation) {
            is PlanAdjustmentValidationResult.Invalid -> {
                val failed = pendingActionStore.create(
                    PendingAction(
                        toolName = SupervisionPlanTools.UPDATE_SUPERVISION_PLAN,
                        argumentsJson = storedArguments,
                        title = "无法调整今日督导计划",
                        summary = validation.message,
                        changes = emptyList(),
                        status = PendingActionStatus.Failed,
                        errorDetail = validation.message,
                        createdAt = nowMillis,
                        resolvedAt = nowMillis,
                    ),
                )
                PlanAdjustmentOutcome.Rejected(failed)
            }

            is PlanAdjustmentValidationResult.Valid -> {
                val originalPlan = plan!!
                val snapshot = SupervisionPlanSnapshot.encode(originalPlan)
                val action = transactionRunner.run {
                    planStore.save(validation.updatedPlan)
                    pendingActionStore.create(
                        PendingAction(
                            toolName = SupervisionPlanTools.UPDATE_SUPERVISION_PLAN,
                            argumentsJson = storedArguments,
                            title = "调整今日督导计划",
                            summary = validation.summary,
                            changes = validation.changes,
                            status = PendingActionStatus.Applied,
                            errorDetail = null,
                            createdAt = nowMillis,
                            resolvedAt = nowMillis,
                            undoSnapshotJson = snapshot,
                        ),
                    )
                }
                rescheduleQuietly()
                val synced = planStore.loadPlan(today) ?: validation.updatedPlan
                PlanAdjustmentOutcome.Applied(action, synced)
            }
        }
    }

    suspend fun undo(actionId: Long): PlanUndoOutcome = mutationMutex.withLock {
        val action = pendingActionStore.load(actionId)
            ?: return@withLock PlanUndoOutcome.NotUndoable(null)
        if (action.toolName != SupervisionPlanTools.UPDATE_SUPERVISION_PLAN) {
            return@withLock PlanUndoOutcome.NotUndoable(action)
        }
        when (action.status) {
            PendingActionStatus.Undone -> return@withLock PlanUndoOutcome.AlreadyUndone(action)
            PendingActionStatus.Applied -> Unit
            else -> return@withLock PlanUndoOutcome.NotUndoable(action)
        }
        val snapshot = action.undoSnapshotJson
            ?: return@withLock PlanUndoOutcome.Failed("找不到调整前的计划快照。")
        val previousPlan = SupervisionPlanSnapshot.decode(snapshot)
            ?: return@withLock PlanUndoOutcome.Failed("无法恢复调整前的计划。")
        val nowMillis = clock.now().toEpochMilli()
        val undoneAction = action.copy(
            status = PendingActionStatus.Undone,
            resolvedAt = nowMillis,
        )
        val restored = transactionRunner.run {
            val saved = planStore.save(previousPlan)
            pendingActionStore.update(undoneAction)
            saved
        }
        rescheduleQuietly()
        val synced = planStore.loadPlan(previousPlan.date) ?: restored
        PlanUndoOutcome.Undone(undoneAction, synced)
    }

    private suspend fun rescheduleQuietly() {
        try {
            supervisionEngine.onPlanEdited()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The plan itself is already persisted; scheduling will retry on next app start.
        }
    }

    private companion object {
        const val MAX_STORED_ARGUMENTS = 4000
    }
}
