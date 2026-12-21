package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.ai.MiniJson
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Versionless local JSON snapshot used to persist the plan that existed before an automatic
 * `update_supervision_plan` adjustment so undo can restore it (including scheduled minutes)
 * across restarts.
 */
object SupervisionPlanSnapshot {
    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun encode(plan: SupervisionPlan): String = MiniJson.stringify(
        linkedMapOf(
            "id" to plan.id,
            "date" to plan.date.toString(),
            "generatedAt" to plan.generatedAt,
            "source" to plan.source.name,
            "status" to plan.status.name,
            "createdAt" to plan.createdAt,
            "updatedAt" to plan.updatedAt,
            "checkins" to plan.checkins.map { checkin ->
                linkedMapOf(
                    "id" to checkin.id,
                    "windowStart" to checkin.windowStart.format(TIME_FORMATTER),
                    "windowEnd" to checkin.windowEnd.format(TIME_FORMATTER),
                    "scheduledTime" to checkin.scheduledTime?.format(TIME_FORMATTER),
                    "intent" to checkin.intent.name,
                    "draft" to checkin.draft,
                    "status" to checkin.status.name,
                    "linkedTodoId" to checkin.linkedTodoId,
                    "skipReason" to checkin.skipReason,
                    "sentMessageId" to checkin.sentMessageId,
                    "isFollowUp" to checkin.isFollowUp,
                    "createdAt" to checkin.createdAt,
                    "updatedAt" to checkin.updatedAt,
                )
            },
        ),
    )

    fun decode(raw: String): SupervisionPlan? = runCatching {
        val map = MiniJson.parse(raw) as? Map<*, *> ?: return@runCatching null
        val checkinsRaw = map["checkins"] as? List<*> ?: return@runCatching null
        SupervisionPlan(
            id = map.long("id"),
            date = LocalDate.parse(map.string("date")),
            generatedAt = map.long("generatedAt"),
            source = enumValue<PlanSource>(map.string("source"))
                ?: return@runCatching null,
            status = enumValue<PlanStatus>(map.string("status"))
                ?: return@runCatching null,
            checkins = checkinsRaw.map { item ->
                val checkin = item as? Map<*, *> ?: return@runCatching null
                SupervisionCheckin(
                    id = checkin.long("id"),
                    windowStart = parseTime(checkin.string("windowStart"))
                        ?: return@runCatching null,
                    windowEnd = parseTime(checkin.string("windowEnd"))
                        ?: return@runCatching null,
                    scheduledTime = checkin.nullableString("scheduledTime")?.let { rawTime ->
                        parseTime(rawTime) ?: return@runCatching null
                    },
                    intent = enumValue<CheckinIntent>(checkin.string("intent"))
                        ?: return@runCatching null,
                    draft = checkin.string("draft"),
                    status = enumValue<CheckinStatus>(checkin.string("status"))
                        ?: return@runCatching null,
                    linkedTodoId = checkin.nullableLong("linkedTodoId"),
                    skipReason = checkin.nullableString("skipReason"),
                    sentMessageId = checkin.nullableLong("sentMessageId"),
                    isFollowUp = checkin["isFollowUp"] as? Boolean ?: false,
                    createdAt = checkin.long("createdAt"),
                    updatedAt = checkin.long("updatedAt"),
                )
            },
            createdAt = map.long("createdAt"),
            updatedAt = map.long("updatedAt"),
        )
    }.getOrNull()

    private fun parseTime(raw: String): LocalTime? =
        runCatching { LocalTime.parse(raw, TIME_FORMATTER) }.getOrNull()

    private inline fun <reified T : Enum<T>> enumValue(raw: String): T? =
        enumValues<T>().firstOrNull { it.name == raw }

    private fun Map<*, *>.string(key: String): String =
        this[key] as? String ?: error("Missing $key")

    private fun Map<*, *>.nullableString(key: String): String? =
        this[key]?.let { it as? String ?: error("Invalid $key") }

    private fun Map<*, *>.long(key: String): Long {
        val value = this[key] as? Number ?: error("Missing $key")
        val double = value.toDouble()
        require(!double.isNaN() && !double.isInfinite() && double == Math.floor(double))
        return value.toLong()
    }

    private fun Map<*, *>.nullableLong(key: String): Long? =
        this[key]?.let { raw ->
            val value = raw as? Number ?: error("Invalid $key")
            val double = value.toDouble()
            require(!double.isNaN() && !double.isInfinite() && double == Math.floor(double))
            value.toLong()
        }
}
