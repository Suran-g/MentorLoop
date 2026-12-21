package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.CheckinIntent
import java.time.LocalTime

enum class PlanParseError {
    EmptyResponse,
    InvalidJson,
    InvalidStructure,
    InvalidTimeFormat,
    InvalidIntent,
    BlankDraft,
}

data class ParsedCheckin(
    val windowStart: LocalTime,
    val windowEnd: LocalTime,
    val intent: CheckinIntent,
    val draft: String,
    val linkedTodoId: Long? = null,
)

sealed interface PlanParseResult {
    data class Success(val checkins: List<ParsedCheckin>) : PlanParseResult

    data class Failure(val error: PlanParseError) : PlanParseResult
}

/**
 * Parses the structured JSON plan returned by the model. Tolerates a fenced code block or
 * surrounding prose around the JSON object, but rejects malformed fields so the caller can fall
 * back to the deterministic template plan.
 */
object PlanResponseParser {
    private val TIME_REGEX = Regex("""^([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?$""")

    fun parse(raw: String): PlanParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return PlanParseResult.Failure(PlanParseError.EmptyResponse)
        val json = extractJson(trimmed)
            ?: return PlanParseResult.Failure(PlanParseError.InvalidJson)
        val parsed = runCatching { MiniJson.parse(json) }.getOrNull()
            ?: return PlanParseResult.Failure(PlanParseError.InvalidJson)
        val entries = when (parsed) {
            is Map<*, *> -> parsed["checkins"] as? List<*>
            is List<*> -> parsed
            else -> null
        } ?: return PlanParseResult.Failure(PlanParseError.InvalidStructure)

        val checkins = mutableListOf<ParsedCheckin>()
        entries.forEach { entry ->
            val map = entry as? Map<*, *>
                ?: return PlanParseResult.Failure(PlanParseError.InvalidStructure)
            val start = parseTime(map["windowStart"] as? String)
                ?: return PlanParseResult.Failure(PlanParseError.InvalidTimeFormat)
            val end = parseTime(map["windowEnd"] as? String)
                ?: return PlanParseResult.Failure(PlanParseError.InvalidTimeFormat)
            val intent = parseIntent(map["intent"] as? String)
                ?: return PlanParseResult.Failure(PlanParseError.InvalidIntent)
            val draft = (map["draft"] as? String)?.trim().orEmpty()
            if (draft.isEmpty()) {
                return PlanParseResult.Failure(PlanParseError.BlankDraft)
            }
            checkins += ParsedCheckin(
                windowStart = start,
                windowEnd = end,
                intent = intent,
                draft = draft,
                linkedTodoId = parseLinkedTodoId(map["linkedTodoId"]),
            )
        }
        return PlanParseResult.Success(checkins)
    }

    fun parseTime(raw: String?): LocalTime? {
        val value = raw?.trim() ?: return null
        val match = TIME_REGEX.matchEntire(value) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return runCatching { LocalTime.of(hour, minute) }.getOrNull()
    }

    private fun parseLinkedTodoId(raw: Any?): Long? {
        val value = when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        } ?: return null
        return value.takeIf { it > 0L }
    }

    private fun parseIntent(raw: String?): CheckinIntent? {
        val normalized = raw?.trim()?.lowercase()?.replace("_", "")?.replace("-", "")?.replace(" ", "")
            ?: return null
        return when (normalized) {
            "plan", "计划" -> CheckinIntent.Plan
            "progress", "进度" -> CheckinIntent.Progress
            "review", "回顾", "复盘" -> CheckinIntent.Review
            "followup", "follow-up", "跟进" -> CheckinIntent.FollowUp
            else -> null
        }
    }

    private fun extractJson(raw: String): String? {
        val fenced = Regex("""```(?:json)?\s*(.*?)```""", RegexOption.DOT_MATCHES_ALL)
            .find(raw)
            ?.groupValues
            ?.getOrNull(1)
            ?.trim()
        if (!fenced.isNullOrEmpty()) return fenced
        val firstObject = raw.indexOf('{')
        val firstArray = raw.indexOf('[')
        val start = listOf(firstObject, firstArray).filter { it >= 0 }.minOrNull() ?: return null
        val open = raw[start]
        val close = if (open == '{') '}' else ']'
        val end = raw.lastIndexOf(close)
        if (end <= start) return null
        return raw.substring(start, end + 1)
    }
}
