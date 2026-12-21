package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.ai.ChatCompletionRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextTrimmerTest {
    private fun entry(
        id: Long,
        role: ChatCompletionRole,
        content: String,
        imageDataUrl: String? = null,
        pinned: Boolean = false,
    ) = ContextHistoryMessage(
        messageId = id,
        role = role,
        content = content,
        imageDataUrl = imageDataUrl,
        pinned = pinned,
    )

    private fun systemCost(system: String, budget: ContextBudget): Int =
        TokenEstimator.estimateMessage(
            content = system,
            messageOverheadTokens = budget.messageOverheadTokens,
            imageTokenCost = budget.imageTokenCost,
        )

    private fun entryCost(item: ContextHistoryMessage, budget: ContextBudget): Int =
        TokenEstimator.estimateMessage(
            content = item.content,
            hasImagePayload = item.hasImagePayload,
            imageTokenCost = budget.imageTokenCost,
            messageOverheadTokens = budget.messageOverheadTokens,
        )

    @Test
    fun oldestMessagesAreDroppedFirstWhileProtectedSystemAndLatestTurnSurvive() {
        val system = "【系统提示】人格与摘要必须保留"
        val baseBudget = ContextBudget()
        val history = listOf(
            entry(1, ChatCompletionRole.User, "一".repeat(200)),
            entry(2, ChatCompletionRole.Assistant, "二".repeat(200)),
            entry(3, ChatCompletionRole.Assistant, "三".repeat(200)),
            entry(4, ChatCompletionRole.User, "最新问题"),
        )
        val budget = baseBudget.copy(
            maxTotalTokens = systemCost(system, baseBudget) +
                entryCost(history[2], baseBudget) +
                entryCost(history[3], baseBudget),
        )

        val trimmed = ContextTrimmer.trim(system, history, budget)

        assertEquals(system, trimmed.systemPrompt)
        assertEquals(listOf(3L, 4L), trimmed.history.map { it.messageId })
        assertEquals(budget.maxTotalTokens, trimmed.estimatedTokens)
        assertTrue(trimmed.estimatedTokens <= budget.maxTotalTokens)
    }

    @Test
    fun latestRelevantTurnIsRetainedEvenWhenTheBudgetIsTiny() {
        val system = "系统"
        val baseBudget = ContextBudget()
        val history = listOf(
            entry(1, ChatCompletionRole.User, "旧问题".repeat(100)),
            entry(2, ChatCompletionRole.Assistant, "旧回复".repeat(100)),
            entry(3, ChatCompletionRole.User, "最新问题"),
            entry(4, ChatCompletionRole.Assistant, "最新回复"),
        )
        val budget = baseBudget.copy(maxTotalTokens = 1)

        val trimmed = ContextTrimmer.trim(system, history, budget)

        assertEquals(system, trimmed.systemPrompt)
        assertEquals(listOf(3L, 4L), trimmed.history.map { it.messageId })
        // Protected layers and the latest turn are never truncated or dropped to satisfy budget.
        assertTrue(trimmed.estimatedTokens > budget.maxTotalTokens)
    }

    @Test
    fun latestMessageIsRetainedWhenHistoryHasNoUserMessage() {
        val system = "系统"
        val history = listOf(
            entry(1, ChatCompletionRole.Assistant, "很旧的回复".repeat(100)),
            entry(2, ChatCompletionRole.Assistant, "最新主动问候"),
        )
        val trimmed = ContextTrimmer.trim(
            systemPrompt = system,
            history = history,
            budget = ContextBudget(maxTotalTokens = 1),
        )

        assertEquals(listOf(2L), trimmed.history.map { it.messageId })
    }

    @Test
    fun pinnedPendingActionCardIsRetainedWhileOlderUnpinnedMessagesAreDropped() {
        val system = "系统"
        val baseBudget = ContextBudget()
        val history = listOf(
            entry(1, ChatCompletionRole.Assistant, "【工具操作记录】待确认创建目标", pinned = true),
            entry(2, ChatCompletionRole.User, "中间旧消息".repeat(100)),
            entry(3, ChatCompletionRole.User, "现在确认吗"),
        )
        val budget = baseBudget.copy(
            maxTotalTokens = systemCost(system, baseBudget) +
                entryCost(history[0], baseBudget) +
                entryCost(history[2], baseBudget),
        )

        val trimmed = ContextTrimmer.trim(system, history, budget)

        assertEquals(listOf(1L, 3L), trimmed.history.map { it.messageId })
        assertTrue(trimmed.estimatedTokens <= budget.maxTotalTokens)
    }

    @Test
    fun inlineImagePayloadCountsAgainstTheBudget() {
        val system = "系统"
        val baseBudget = ContextBudget()
        val imageEntry = entry(
            1,
            ChatCompletionRole.User,
            "旧图片说明",
            imageDataUrl = "data:image/jpeg;base64,AAAA",
        )
        val textEntry = entry(2, ChatCompletionRole.Assistant, "中间回复")
        val latestUser = entry(3, ChatCompletionRole.User, "最新问题")
        val history = listOf(imageEntry, textEntry, latestUser)
        val budget = baseBudget.copy(
            maxTotalTokens = systemCost(system, baseBudget) +
                // Without the image payload cost all three entries would fit exactly.
                entryCost(imageEntry.copy(imageDataUrl = null), baseBudget) +
                entryCost(textEntry, baseBudget) +
                entryCost(latestUser, baseBudget),
        )

        val trimmed = ContextTrimmer.trim(system, history, budget)

        assertEquals(listOf(2L, 3L), trimmed.history.map { it.messageId })
        assertEquals(0, trimmed.history.count { it.hasImagePayload })
        assertTrue(trimmed.estimatedTokens <= budget.maxTotalTokens)
    }
}
