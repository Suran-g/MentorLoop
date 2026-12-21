package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.memory.MemoryContextLayer
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.prompt.ContextBudget
import io.github.surang.mentorloop.domain.prompt.ContextHistoryMessage
import io.github.surang.mentorloop.domain.prompt.ContextTrimmer
import io.github.surang.mentorloop.domain.prompt.MentorContextAssembler
import io.github.surang.mentorloop.domain.prompt.MentorContextRequest
import io.github.surang.mentorloop.ai.ChatCompletionRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MemoryContextLayerTest {
    private val now = LocalDateTime.of(2026, 12, 20, 8, 10)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val profile = MentorPresets.gentleSenior().copy(name = "测试导师")

    private val facts = listOf(
        MemoryFact(
            id = 1L,
            category = MemoryCategory.ExamDate,
            content = "2027 年 1 月 12 日期末考试",
            createdAt = 10L,
            updatedAt = 10L,
        ),
        MemoryFact(
            id = 2L,
            category = MemoryCategory.Weakness,
            content = "条件概率\n特征值计算",
            createdAt = 20L,
            updatedAt = 20L,
        ),
        MemoryFact(
            id = 3L,
            category = MemoryCategory.Preference,
            content = "晚上更适合做整块练习",
            createdAt = 30L,
            updatedAt = 30L,
        ),
    )

    @Test
    fun contextLayerRendersNothingWhenNoFactsExist() {
        assertNull(MemoryContextLayer(emptyList()).render(now, zone))
    }

    @Test
    fun contextLayerRendersCategoriesAndSingleLineContent() {
        val rendered = MemoryContextLayer(facts).render(now, zone)!!
        assertTrue(rendered.contains("【长期记忆】"))
        assertTrue(rendered.contains("考试日期：2027 年 1 月 12 日期末考试"))
        assertTrue(rendered.contains("薄弱点：条件概率 特征值计算"))
        assertTrue(rendered.contains("学习偏好：晚上更适合做整块练习"))
    }

    @Test
    fun assemblerIncludesMemoryLayerAfterGoalsAndSummaryAndBeforePlanInstructions() {
        val prompt = MentorContextAssembler.assemble(
            MentorContextRequest(
                profile = profile,
                now = now,
                zone = zone,
                conversationSummary = io.github.surang.mentorloop.domain.model.ConversationSummary(
                    content = "此前复习了概率论第一章",
                    lastCoveredMessageId = 4L,
                    updatedAt = 5L,
                ),
                extraLayers = listOf(
                    MemoryContextLayer(facts),
                    io.github.surang.mentorloop.domain.prompt.ContextPromptLayer { _, _ ->
                        "【任务层】额外说明"
                    },
                ),
            ),
        )
        val goalIndex = prompt.indexOf("【当前目标与待办】")
        val summaryIndex = prompt.indexOf("【对话摘要】")
        val memoryIndex = prompt.indexOf("【长期记忆】")
        val taskIndex = prompt.indexOf("【任务层】")
        assertTrue(goalIndex >= 0)
        assertTrue(goalIndex < summaryIndex)
        assertTrue(summaryIndex < memoryIndex)
        assertTrue(memoryIndex < taskIndex)
        assertTrue(prompt.contains("条件概率 特征值计算"))
        assertFalse(prompt.contains("条件概率\n特征值计算"))
    }

    @Test
    fun memoryInsideSystemPromptIsProtectedWhenHistoryIsTrimmed() {
        val systemPrompt = MentorContextAssembler.assemble(
            MentorContextRequest(
                profile = profile,
                now = now,
                zone = zone,
                extraLayers = listOf(MemoryContextLayer(facts)),
            ),
        )
        val history = (1..12).map { index ->
            ContextHistoryMessage(
                messageId = index.toLong(),
                role = if (index % 2 == 0) ChatCompletionRole.Assistant else ChatCompletionRole.User,
                content = "历史消息-$index-" + "长".repeat(250),
            )
        }
        val budget = ContextBudget(maxTotalTokens = 1400)
        val trimmed = ContextTrimmer.trim(systemPrompt, history, budget)

        assertTrue(trimmed.systemPrompt.contains("【长期记忆】"))
        assertTrue(trimmed.systemPrompt.contains("2027 年 1 月 12 日期末考试"))
        assertTrue(trimmed.systemPrompt.contains("条件概率 特征值计算"))
        assertTrue(trimmed.history.size < history.size)
        assertTrue(trimmed.history.last().messageId == 12L)
    }
}
