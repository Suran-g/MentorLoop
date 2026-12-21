package io.github.surang.mentorloop.domain.supervision

import io.github.surang.mentorloop.ai.AiGateway
import io.github.surang.mentorloop.ai.ChatCompletionMessage
import io.github.surang.mentorloop.ai.ChatCompletionRequest
import io.github.surang.mentorloop.ai.ChatCompletionRole
import io.github.surang.mentorloop.ai.ChatStreamEvent
import io.github.surang.mentorloop.ai.ProviderPreset
import io.github.surang.mentorloop.data.ApiKeyStore
import io.github.surang.mentorloop.data.GoalStore
import io.github.surang.mentorloop.data.InMemoryMemoryFactStore
import io.github.surang.mentorloop.data.MemoryFactStore
import io.github.surang.mentorloop.data.MentorProfileStore
import io.github.surang.mentorloop.data.ProviderSettings
import io.github.surang.mentorloop.data.ProviderSettingsStore
import io.github.surang.mentorloop.data.SupervisionPlanStore
import io.github.surang.mentorloop.data.SupervisionScheduleStore
import io.github.surang.mentorloop.data.TodoStore
import io.github.surang.mentorloop.domain.memory.MemoryContextLayer
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.MentorProfile
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.prompt.ContextPromptLayer
import io.github.surang.mentorloop.domain.prompt.MentorContextAssembler
import io.github.surang.mentorloop.domain.prompt.MentorContextRequest
import io.github.surang.mentorloop.platform.AppClock
import io.github.surang.mentorloop.platform.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Generates, persists, and edits daily supervision plans. AI generation reuses the shared
 * mentor context assembly (persona, current time, goals/todos) and falls back to a deterministic
 * template plan whenever the provider is unavailable, fails, returns invalid output, or no API
 * key is configured. At most one plan is kept per local date; manual regeneration replaces it.
 */
class SupervisionPlanService(
    private val clock: AppClock,
    private val networkMonitor: NetworkMonitor,
    private val profileStore: MentorProfileStore,
    private val providerSettingsStore: ProviderSettingsStore,
    private val apiKeyStore: ApiKeyStore,
    private val goalStore: GoalStore,
    private val todoStore: TodoStore,
    private val scheduleStore: SupervisionScheduleStore,
    private val planStore: SupervisionPlanStore,
    private val aiGateway: AiGateway,
    private val memoryFactStore: MemoryFactStore = InMemoryMemoryFactStore(),
) {
    private val mutationMutex = Mutex()

    suspend fun ensureTodayPlan(regenerate: Boolean = false): SupervisionPlan =
        ensurePlanForDate(clock.localDate(), regenerate)

    suspend fun ensureNextDayPlan(regenerate: Boolean = false): SupervisionPlan =
        ensurePlanForDate(clock.localDate().plusDays(1), regenerate)

    suspend fun ensurePlanForDate(
        targetDate: LocalDate,
        regenerate: Boolean = false,
    ): SupervisionPlan = mutationMutex.withLock {
        val existing = planStore.loadPlan(targetDate)
        if (!regenerate && existing != null) {
            return@withLock existing
        }
        val generated = generatePlan(targetDate = targetDate, existing = existing)
        planStore.save(generated)
    }

    suspend fun updateCheckin(
        planDate: LocalDate,
        checkinId: Long,
        windowStart: LocalTime,
        windowEnd: LocalTime,
        intent: CheckinIntent,
    ): PlanEditResult = mutationMutex.withLock {
        val plan = planStore.loadPlan(planDate) ?: return@withLock PlanEditResult.NotFound
        val schedule = scheduleStore.schedule.first()
        val nowMillis = clock.now().toEpochMilli()
        when (
            val result = SupervisionPlanEditor.edit(
                plan = plan,
                checkinId = checkinId,
                windowStart = windowStart,
                windowEnd = windowEnd,
                intent = intent,
                schedule = schedule,
                nowMillis = nowMillis,
            )
        ) {
            is PlanEditResult.Updated -> PlanEditResult.Updated(planStore.save(result.plan))
            is PlanEditResult.Invalid -> result
            PlanEditResult.NotFound -> result
        }
    }

    private suspend fun generatePlan(
        targetDate: LocalDate,
        existing: SupervisionPlan?,
    ): SupervisionPlan {
        val schedule = scheduleStore.schedule.first()
        val profile = profileStore.profile.first()
        val settings = providerSettingsStore.settings.first()
        val goals = goalStore.goals.first()
        val todos = todoStore.todos.first()
        val nowMillis = clock.now().toEpochMilli()
        val nowLocal = clock.localDateTime()
        val createdAt = existing?.createdAt ?: nowMillis

        val aiCheckins = requestAiCheckins(
            targetDate = targetDate,
            schedule = schedule,
            profile = profile,
            settings = settings,
            goals = goals,
            todos = todos,
            nowLocal = nowLocal,
            nowMillis = nowMillis,
        )
        if (aiCheckins != null) {
            return SupervisionPlan(
                id = 0L,
                date = targetDate,
                generatedAt = nowMillis,
                source = PlanSource.Ai,
                status = PlanStatus.Active,
                checkins = aiCheckins,
                createdAt = createdAt,
                updatedAt = nowMillis,
            )
        }
        return FallbackPlanFactory.create(
            targetDate = targetDate,
            schedule = schedule,
            goals = goals,
            todos = todos,
            nowMillis = nowMillis,
        ).copy(
            createdAt = createdAt,
            updatedAt = nowMillis,
        )
    }

    private suspend fun requestAiCheckins(
        targetDate: LocalDate,
        schedule: SupervisionSchedule,
        profile: MentorProfile,
        settings: ProviderSettings,
        goals: List<Goal>,
        todos: List<Todo>,
        nowLocal: LocalDateTime,
        nowMillis: Long,
    ): List<SupervisionCheckin>? {
        val apiKey = try {
            apiKeyStore.load()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }?.trim().orEmpty()
        if (apiKey.isEmpty()) return null

        val online = try {
            networkMonitor.isOnline.first()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            true
        }
        if (!online) return null

        val memoryFacts = memoryFactStore.facts.first()
        val systemPrompt = MentorContextAssembler.assemble(
            MentorContextRequest(
                profile = profile,
                now = nowLocal,
                zone = clock.zone,
                goals = goals,
                todos = todos,
                extraLayers = listOf(
                    MemoryContextLayer(memoryFacts),
                    PlanGenerationPromptLayer(targetDate, schedule, todos),
                ),
            ),
        )
        val request = ChatCompletionRequest(
            baseUrl = settings.baseUrl.trim(),
            model = settings.model.trim(),
            apiKey = apiKey,
            messages = listOf(
                ChatCompletionMessage(ChatCompletionRole.System, systemPrompt),
                ChatCompletionMessage(
                    ChatCompletionRole.User,
                    "请为 $targetDate 生成督导计划，只返回约定的 JSON。",
                ),
            ),
            providerPreset = settings.preset,
            thinkingEnabled = settings.preset == ProviderPreset.DeepSeek,
        )

        val accumulated = StringBuilder()
        try {
            aiGateway.streamChat(request).collect { event ->
                if (event is ChatStreamEvent.ContentDelta) {
                    accumulated.append(event.text)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return null
        }

        val parsed = when (val result = PlanResponseParser.parse(accumulated.toString())) {
            is PlanParseResult.Failure -> return null
            is PlanParseResult.Success -> result.checkins
        }
        val validTodoIds = todos.map { it.id }.toSet()
        val inputs = parsed.map { checkin ->
            CheckinValidationInput(
                windowStart = checkin.windowStart,
                windowEnd = checkin.windowEnd,
                scheduledTime = null,
                intent = checkin.intent,
                draft = checkin.draft,
                linkedTodoId = checkin.linkedTodoId,
            )
        }
        val errors = SupervisionPlanValidator.validate(
            checkins = inputs,
            schedule = schedule,
            allowedWindows = schedule.activeWindows(),
        )
        if (errors.isNotEmpty()) return null

        return parsed
            .sortedWith(compareBy<ParsedCheckin> { it.windowStart }.thenBy { it.windowEnd })
            .map { checkin ->
                SupervisionCheckin(
                    id = 0L,
                    windowStart = checkin.windowStart,
                    windowEnd = checkin.windowEnd,
                    scheduledTime = null,
                    intent = checkin.intent,
                    draft = checkin.draft,
                    status = CheckinStatus.Planned,
                    linkedTodoId = checkin.linkedTodoId?.takeIf { it in validTodoIds },
                    createdAt = nowMillis,
                    updatedAt = nowMillis,
                )
            }
    }

    private class PlanGenerationPromptLayer(
        private val targetDate: LocalDate,
        private val schedule: SupervisionSchedule,
        private val todos: List<Todo>,
    ) : ContextPromptLayer {
        override fun render(now: LocalDateTime, zone: ZoneId): String {
            val windows = schedule.activeWindows()
            val maxCheckins = windows.size.coerceAtLeast(1)
            return buildString {
                appendLine("【督导计划生成任务】")
                appendLine("请为 $targetDate 生成当天的督导计划，包含 1 到 $maxCheckins 次问候（check-in）。")
                appendLine("目标日期：$targetDate；当前时间：${now.format(TIME_FORMATTER)}；时区：${zone.id}")
                appendLine("允许的时间窗口（每个问候的时间窗口必须完全落在其中一个窗口内，且不得重叠）：")
                windows.forEach { window ->
                    appendLine("- ${window.start.format(TIME_FORMATTER)}–${window.end.format(TIME_FORMATTER)}")
                }
                val quiet = schedule.quietHours
                appendLine(
                    "安静时段：${quiet.start.format(TIME_FORMATTER)}–${quiet.end.format(TIME_FORMATTER)}" +
                        "（不得安排任何问候或计划时间）。",
                )
                appendLine("意图 intent 只能是：plan、progress、review、follow-up。")
                val openTodos = todos.filter { !it.isCompleted }
                if (openTodos.isNotEmpty()) {
                    appendLine("如需把某次问候关联到具体待办，可在 linkedTodoId 填下列真实未完成待办 ID，否则省略或填 null：")
                    openTodos.take(10).forEach { todo ->
                        appendLine("- ${todo.id}: ${todo.title}")
                    }
                } else {
                    appendLine("当前没有可关联的未完成待办，linkedTodoId 请省略或填 null。")
                }
                appendLine(
                    "草稿 draft 要结合上面的目标与待办，用导师人格口吻写 1–2 句简体中文，" +
                        "具体可执行，不要编造不存在的目标或进度。",
                )
                appendLine("只返回 JSON，不要输出解释或 Markdown 代码块：")
                appendLine(
                    """{"checkins":[{"windowStart":"HH:mm","windowEnd":"HH:mm","intent":"plan","draft":"...","linkedTodoId":null}]}""",
                )
            }.trimEnd()
        }
    }

    companion object {
        private val TIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    }
}
