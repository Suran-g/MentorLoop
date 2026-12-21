package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.tools.PlanAdjustmentValidationResult
import io.github.surang.mentorloop.domain.tools.SupervisionPlanAdjustmentValidator
import io.github.surang.mentorloop.domain.tools.SupervisionPlanContextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SupervisionPlanAdjustmentValidatorTest {
    private val nowMillis = 1_000L
    private val today = LocalDate.of(2026, 12, 20)
    private val schedule = SupervisionSchedule()
    private val todos = listOf(
        Todo(id = 7, title = "整理错题", dueAt = LocalDateTime.of(2026, 12, 20, 20, 0)),
        Todo(id = 8, title = "背单词"),
    )
    private val morning = SupervisionCheckin(
        id = 1L,
        windowStart = LocalTime.of(7, 30),
        windowEnd = LocalTime.of(9, 30),
        scheduledTime = LocalTime.of(8, 15),
        intent = CheckinIntent.Plan,
        draft = "早上先定计划",
        status = CheckinStatus.Scheduled,
        createdAt = 10L,
        updatedAt = 10L,
    )
    private val evening = SupervisionCheckin(
        id = 2L,
        windowStart = LocalTime.of(20, 30),
        windowEnd = LocalTime.of(22, 30),
        scheduledTime = LocalTime.of(21, 0),
        intent = CheckinIntent.Review,
        draft = "晚上回顾今天",
        status = CheckinStatus.Scheduled,
        createdAt = 10L,
        updatedAt = 10L,
    )
    private val plan = SupervisionPlan(
        id = 1L,
        date = today,
        generatedAt = 10L,
        source = PlanSource.Fallback,
        status = PlanStatus.Active,
        checkins = listOf(morning, evening),
        createdAt = 10L,
        updatedAt = 10L,
    )

    private fun validate(raw: String, plan: SupervisionPlan = this.plan) =
        SupervisionPlanAdjustmentValidator.validate(
            rawArgumentsJson = raw,
            plan = plan,
            schedule = schedule,
            todos = todos,
            nowMillis = nowMillis,
        )

    private fun valid(raw: String, plan: SupervisionPlan = this.plan) =
        validate(raw, plan) as PlanAdjustmentValidationResult.Valid

    private fun invalid(raw: String, plan: SupervisionPlan = this.plan) =
        validate(raw, plan) as PlanAdjustmentValidationResult.Invalid

    @Test
    fun validWindowIntentDraftAndLinkedTodoAdjustmentRebuildsPlanAndClearsScheduledMinute() {
        val result = valid(
            """{"changes":[{"checkinId":1,"windowStart":"08:00","windowEnd":"09:00","intent":"progress","draft":"  新的早间草稿  ","linkedTodoId":7}]}""",
        )

        val updated = result.updatedPlan.checkins.first { it.id == 1L }
        assertEquals(LocalTime.of(8, 0), updated.windowStart)
        assertEquals(LocalTime.of(9, 0), updated.windowEnd)
        assertEquals(CheckinIntent.Progress, updated.intent)
        assertEquals("新的早间草稿", updated.draft)
        assertEquals(7L, updated.linkedTodoId)
        assertNull(updated.scheduledTime)
        assertEquals(nowMillis, updated.updatedAt)
        assertEquals(evening, result.updatedPlan.checkins.first { it.id == 2L })
        assertEquals(nowMillis, result.updatedPlan.updatedAt)
        assertTrue(result.summary.isNotBlank())
        assertTrue(result.changes.any { it.label.contains("时间窗口") && it.before == "07:30–09:30" && it.after == "08:00–09:00" })
        assertTrue(result.changes.any { it.label.contains("意图") && it.before == "计划" && it.after == "进度" })
        assertTrue(result.changes.any { it.label.contains("草稿") && it.after == "新的早间草稿" })
        assertTrue(result.changes.any { it.label.contains("关联待办") && it.after == "整理错题" })
    }

    @Test
    fun intentOrDraftOnlyEditKeepsExistingScheduledMinute() {
        val result = valid("""{"changes":[{"checkinId":1,"draft":"只改草稿"}]}""")
        val updated = result.updatedPlan.checkins.first { it.id == 1L }
        assertEquals(LocalTime.of(8, 15), updated.scheduledTime)
        assertEquals("只改草稿", updated.draft)
        assertEquals(CheckinIntent.Plan, updated.intent)
    }

    @Test
    fun partialWindowEndpointAndClearingLinkedTodoValidateAgainstExistingValues() {
        val result = valid(
            """{"changes":[{"checkinId":1,"windowEnd":"08:30","linkedTodoId":null}]}""",
        )
        val updated = result.updatedPlan.checkins.first { it.id == 1L }
        assertEquals(LocalTime.of(7, 30), updated.windowStart)
        assertEquals(LocalTime.of(8, 30), updated.windowEnd)
        assertNull(updated.linkedTodoId)
        assertTrue(result.changes.any { it.label.contains("关联待办") && it.before == "未关联" && it.after == "未关联" }.not())
    }

    @Test
    fun linkedTodoChangeReportsBeforeAndAfterTitles() {
        val linkedPlan = plan.copy(
            checkins = listOf(
                morning.copy(linkedTodoId = 8L),
                evening,
            ),
        )
        val result = valid("""{"changes":[{"checkinId":1,"linkedTodoId":7}]}""", linkedPlan)
        assertTrue(
            result.changes.any {
                it.label.contains("关联待办") && it.before == "背单词" && it.after == "整理错题"
            },
        )
        val cleared = valid("""{"changes":[{"checkinId":1,"linkedTodoId":null}]}""", linkedPlan)
        assertTrue(
            cleared.changes.any {
                it.label.contains("关联待办") && it.before == "背单词" && it.after == "未关联"
            },
        )
    }

    @Test
    fun rejectsOutOfBoundsQuietHoursTooShortOverlapAndInvalidWindow() {
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"windowStart":"10:00","windowEnd":"11:00"}]}""")
                .message.contains("允许时段"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":2,"windowStart":"12:30","windowEnd":"13:30"}]}""")
                .message.contains("允许时段"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":2,"windowStart":"23:10","windowEnd":"23:50"}]}""")
                .message.contains("安静时段"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"windowStart":"08:00","windowEnd":"08:09"}]}""")
                .message.contains("至少需要 10 分钟"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"windowStart":"20:45","windowEnd":"21:15"}]}""")
                .message.contains("重叠"),
        )
        assertTrue(
            invalid(
                """{"changes":[{"checkinId":1,"windowStart":"08:00","windowEnd":"09:00"},{"checkinId":2,"windowStart":"08:45","windowEnd":"09:15"}]}""",
            ).message.contains("重叠"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"windowStart":"09:00","windowEnd":"08:00"}]}""")
                .message.contains("结束时间必须晚于开始时间"),
        )
    }

    @Test
    fun rejectsBlankDraftInvalidIntentAndMalformedArguments() {
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"draft":"   "}]}""").message.contains("草稿内容不能为空"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"intent":"urgent"}]}""").message.contains("intent"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"windowStart":"8:75"}]}""").message.contains("HH:mm"),
        )
        assertTrue(invalid("""{"changes":[]}""").message.contains("至少提供一项"))
        assertTrue(invalid("""{"changes":"bad"}""").message.contains("必须是数组"))
        assertTrue(invalid("""{}""").message.contains("缺少必填字段：changes"))
        assertTrue(invalid("""{"changes":[{"checkinId":1,"extra":1}]}""").message.contains("不支持的字段"))
        assertTrue(invalid("{not json").message.contains("JSON"))
    }

    @Test
    fun rejectsMissingOrDuplicateCheckinIdsAndMissingTodos() {
        assertTrue(
            invalid("""{"changes":[{"checkinId":999,"draft":"x"}]}""").message.contains("找不到 ID 为 999 的今日问候"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"draft":"x"},{"checkinId":1,"intent":"progress"}]}""")
                .message.contains("重复"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"linkedTodoId":999}]}""").message.contains("找不到 ID 为 999 的待办"),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1}]}""").message.contains("至少提供一个要修改的字段"),
        )
    }

    @Test
    fun rejectsNoActualChangeFollowUpSentAndCountOverflow() {
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"draft":"早上先定计划"}]}""").message.contains("没有实际变化"),
        )
        val sentPlan = plan.copy(
            checkins = listOf(
                morning.copy(status = CheckinStatus.Sent),
                evening,
            ),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":1,"draft":"新草稿"}]}""", sentPlan).message.contains("无法调整"),
        )
        val followUpPlan = plan.copy(
            checkins = listOf(
                morning,
                evening.copy(isFollowUp = true, intent = CheckinIntent.FollowUp),
            ),
        )
        assertTrue(
            invalid("""{"changes":[{"checkinId":2,"draft":"新草稿"}]}""", followUpPlan).message.contains("跟进问候"),
        )

        val onePerDayPlan = plan // 2 checkins while schedule allows 1
        val singleScheduleResult = SupervisionPlanAdjustmentValidator.validate(
            rawArgumentsJson = """{"changes":[{"checkinId":1,"draft":"新草稿"}]}""",
            plan = onePerDayPlan,
            schedule = SupervisionSchedule(checkinsPerDay = 1),
            todos = todos,
            nowMillis = nowMillis,
        ) as PlanAdjustmentValidationResult.Invalid
        assertTrue(singleScheduleResult.message.contains("不能超过当前设置的 1 次"))
    }

    @Test
    fun planContextLayerIncludesCheckinIdsWindowsIntentsDraftsAndRules() {
        val linkedPlan = plan.copy(
            checkins = listOf(
                morning.copy(linkedTodoId = 7L),
                evening,
            ),
        )
        val rendered = SupervisionPlanContextLayer(linkedPlan, schedule)
            .render(LocalDateTime.of(2026, 12, 20, 8, 10), ZoneId.of("Asia/Shanghai"))!!

        listOf(
            "【今日督导计划】",
            "2026-12-20",
            "07:30–09:30",
            "20:30–22:30",
            "23:00–07:30",
            "问候 #1",
            "07:30–09:30",
            "意图：计划",
            "排程：08:15",
            "草稿：早上先定计划",
            "关联待办：#7",
            "问候 #2",
            "意图：回顾",
            "晚上回顾今天",
            "至少 10 分钟",
            "只有待进行、已排程或延后的问候可以调整",
        ).forEach { expected ->
            assertTrue("Expected context to contain '$expected'\n$rendered", rendered.contains(expected))
        }
    }

    @Test
    fun planContextLayerExplainsWhenNoPlanExists() {
        val rendered = SupervisionPlanContextLayer(null, schedule)
            .render(LocalDateTime.of(2026, 12, 20, 8, 10), ZoneId.of("Asia/Shanghai"))!!
        assertTrue(rendered.contains("今日尚无督导计划"))
        assertTrue(rendered.contains("07:30–09:30"))
    }
}
