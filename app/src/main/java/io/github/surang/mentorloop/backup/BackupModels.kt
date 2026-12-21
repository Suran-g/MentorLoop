package io.github.surang.mentorloop.backup

import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MentorProfile
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.PendingAction
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo

const val CURRENT_EXPORT_SCHEMA_VERSION = 1
const val APP_VERSION = "0.1.0"

/** Text appended to exported messages whose local image binary is intentionally omitted. */
const val IMAGE_OMITTED_PLACEHOLDER = "[图片已省略：导出文件不包含图片]"

/**
 * Complete non-secret, image-binary-free snapshot of local app data. The API key and image files
 * are deliberately absent from this model so they cannot leak into an export document.
 */
data class BackupData(
    val mentorProfile: MentorProfile,
    val goals: List<Goal>,
    val todos: List<Todo>,
    val messages: List<ChatMessage>,
    val pendingActions: List<PendingAction>,
    val supervisionPlans: List<SupervisionPlan>,
    val memoryFacts: List<MemoryFact>,
    val conversationSummary: ConversationSummary?,
    val providerSettings: ProviderSettings,
    val supervisionSchedule: SupervisionSchedule,
)

data class ImportSummary(
    val goals: Int,
    val todos: Int,
    val messages: Int,
    val omittedImages: Int,
    val pendingActions: Int,
    val plans: Int,
    val checkins: Int,
    val memoryFacts: Int,
    val hasConversationSummary: Boolean,
    val hasMentorProfile: Boolean = true,
)

data class ParsedExport(
    val schemaVersion: Int,
    val exportedAt: String,
    val appVersion: String,
    val fileName: String?,
    val data: BackupData,
    val summary: ImportSummary,
)

enum class ExportErrorCode {
    MalformedJson,
    UnsupportedSchemaVersion,
    MissingField,
    InvalidField,
    DuplicateId,
    InvalidReference,
}

data class ExportValidationError(
    val code: ExportErrorCode,
    val message: String,
    val path: String? = null,
)

sealed interface ExportParseResult {
    data class Success(val parsed: ParsedExport) : ExportParseResult

    data class Failure(val error: ExportValidationError) : ExportParseResult
}

fun BackupData.summary(): ImportSummary = ImportSummary(
    goals = goals.size,
    todos = todos.size,
    messages = messages.size,
    omittedImages = messages.count { message -> message.hasOmittedImageMarker() },
    pendingActions = pendingActions.size,
    plans = supervisionPlans.size,
    checkins = supervisionPlans.sumOf { it.checkins.size },
    memoryFacts = memoryFacts.size,
    hasConversationSummary = conversationSummary != null,
    hasMentorProfile = true,
)

fun ChatMessage.hasOmittedImageMarker(): Boolean =
    imageId != null ||
        kind == MessageKind.Image ||
        content.contains(IMAGE_OMITTED_PLACEHOLDER)

/** Inserts the textual omitted-image placeholder once, preserving any caption. */
fun ensureImageOmittedPlaceholder(content: String): String {
    if (content.contains(IMAGE_OMITTED_PLACEHOLDER)) return content
    return buildString {
        val trimmed = content.trim()
        if (trimmed.isNotEmpty()) {
            append(trimmed)
            append('\n')
        }
        append(IMAGE_OMITTED_PLACEHOLDER)
    }
}
