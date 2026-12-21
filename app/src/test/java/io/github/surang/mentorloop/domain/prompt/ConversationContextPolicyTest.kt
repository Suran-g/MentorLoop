package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.ConversationSummary
import io.github.surang.mentorloop.domain.model.MessageKind
import io.github.surang.mentorloop.domain.model.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationContextPolicyTest {
    private fun message(
        id: Long,
        role: ChatRole = ChatRole.User,
        content: String = "消息$id",
        status: MessageStatus = MessageStatus.Sent,
        kind: MessageKind = MessageKind.Text,
        imageId: Long? = null,
    ) = ChatMessage(
        id = id,
        role = role,
        content = content,
        status = status,
        timestamp = id,
        kind = kind,
        imageId = imageId,
    )

    @Test
    fun eligibilityKeepsUsableConversationMessagesAndDropsSystemAndIncompleteOnes() {
        val messages = listOf(
            message(1, ChatRole.System, "系统"),
            message(2, ChatRole.User, "正常"),
            message(3, ChatRole.User, "失败", status = MessageStatus.Failed),
            message(4, ChatRole.Mentor, "发送中", status = MessageStatus.Sending),
            message(5, ChatRole.Mentor, "流式", status = MessageStatus.Streaming),
            message(6, ChatRole.User, "   "),
            message(7, ChatRole.User, "", kind = MessageKind.Image),
            message(8, ChatRole.User, "图", kind = MessageKind.Image, imageId = 10L),
            message(
                id = 9,
                role = ChatRole.Mentor,
                content = "确认卡片",
                kind = MessageKind.ConfirmationCard,
            ),
            message(
                id = 10,
                role = ChatRole.Mentor,
                content = "计划更新",
                kind = MessageKind.PlanUpdateCard,
            ),
        )

        assertEquals(
            listOf(2L, 8L, 9L, 10L),
            ConversationContextPolicy.eligibleMessages(messages).map { it.id },
        )
        assertFalse(ConversationContextPolicy.isEligible(messages.first()))
        assertTrue(ConversationContextPolicy.isEligible(messages[1]))
    }

    @Test
    fun summaryFiltersCoveredMessagesOutOfRecentWindowAndUnsummarizedPortion() {
        val messages = listOf(
            message(1, ChatRole.User, "问题1"),
            message(2, ChatRole.Mentor, "回复1"),
            message(3, ChatRole.User, "问题2"),
            message(4, ChatRole.Mentor, "回复2"),
            message(5, ChatRole.User, "问题3"),
            message(6, ChatRole.Mentor, "回复3"),
        )
        val summary = ConversationSummary(
            content = "前两轮摘要",
            lastCoveredMessageId = 4L,
            updatedAt = 100L,
        )

        assertEquals(
            listOf(1L, 2L, 3L, 4L, 5L, 6L),
            ConversationContextPolicy.recentMessages(messages, null).map { it.id },
        )
        assertEquals(
            listOf(5L, 6L),
            ConversationContextPolicy.recentMessages(messages, summary).map { it.id },
        )
        assertEquals(
            listOf(5L, 6L),
            ConversationContextPolicy.unsummarizedMessages(messages, summary).map { it.id },
        )
        assertEquals(
            listOf(1L, 2L, 3L, 4L, 5L, 6L),
            ConversationContextPolicy.unsummarizedMessages(messages, null).map { it.id },
        )
    }

    @Test
    fun latestLearnerTurnStaysInRecentWindowEvenWhenSummaryCoversIt() {
        val messages = listOf(
            message(1, ChatRole.User, "旧问题"),
            message(2, ChatRole.Mentor, "旧回复"),
            message(3, ChatRole.User, "最新问题"),
            message(4, ChatRole.Mentor, "最新回复"),
        )
        val summary = ConversationSummary(
            content = "摘要",
            lastCoveredMessageId = 4L,
            updatedAt = 100L,
        )

        assertEquals(
            listOf(3L, 4L),
            ConversationContextPolicy.recentMessages(messages, summary).map { it.id },
        )
    }
}
