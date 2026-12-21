package io.github.surang.mentorloop.domain.model

enum class PendingActionStatus {
    Pending,
    Applied,
    Rejected,
    Failed,
    Undone,
}

data class PendingActionChange(
    val label: String,
    val before: String? = null,
    val after: String,
)

/**
 * A persisted mutating tool call proposed by the mentor. Nothing is written to goals or todos
 * until the learner accepts the pending action. Failed validation/reapplication is recorded as
 * a failed action so it can be shown and included in future model context. Auto-applied
 * supervision plan adjustments use [undoSnapshotJson] to restore the previous plan on undo and
 * move to [PendingActionStatus.Undone] once undone.
 */
data class PendingAction(
    val id: Long = 0L,
    val toolName: String,
    val argumentsJson: String,
    val title: String,
    val summary: String,
    val changes: List<PendingActionChange> = emptyList(),
    val status: PendingActionStatus = PendingActionStatus.Pending,
    val errorDetail: String? = null,
    val createdAt: Long,
    val resolvedAt: Long? = null,
    val undoSnapshotJson: String? = null,
)
