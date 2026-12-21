package io.github.surang.mentorloop.domain.summary

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryTriggerPolicyTest {
    private fun message(
        id: Long,
        role: ChatRole,
        content: String = "消息$id",
        status: MessageStatus = MessageStatus.Sent,
    ) = ChatMessage(
        id = id,
        role = role,
        content = content,
        status = status,
        timestamp = id,
    )

    private fun exchange(count: Int, lastRole: ChatRole = ChatRole.Mentor): List<ChatMessage> =
        List(count) { index ->
            val id = index + 1L
            val role = if (id == count.toLong()) lastRole else {
                if (id % 2 == 1L) ChatRole.User else ChatRole.Mentor
            }
            message(id, role)
        }

    @Test
    fun belowThresholdAndNaturalBreakDoesNotTrigger() {
        val policy = SummaryTriggerPolicy()
        assertFalse(policy.shouldSummarize(emptyList()))
        assertFalse(policy.shouldSummarize(exchange(7, lastRole = ChatRole.Mentor)))
        assertFalse(policy.shouldSummarize(exchange(8, lastRole = ChatRole.User)))
    }

    @Test
    fun completedMentorReplyAtNaturalBreakCountTriggers() {
        val policy = SummaryTriggerPolicy()
        assertTrue(policy.shouldSummarize(exchange(8, lastRole = ChatRole.Mentor)))
        assertFalse(
            policy.shouldSummarize(
                exchange(8, lastRole = ChatRole.Mentor).mapIndexed { index, message ->
                    if (index == 7) message.copy(status = MessageStatus.Failed) else message
                },
            ),
        )
        assertFalse(
            policy.shouldSummarize(
                exchange(8, lastRole = ChatRole.Mentor).mapIndexed { index, message ->
                    if (index == 7) message.copy(content = "  ") else message
                },
            ),
        )
    }

    @Test
    fun messageThresholdTriggersRegardlessOfLastRole() {
        val policy = SummaryTriggerPolicy()
        assertTrue(policy.shouldSummarize(exchange(12, lastRole = ChatRole.User)))
        assertTrue(policy.shouldSummarize(exchange(12, lastRole = ChatRole.Mentor)))
    }

    @Test
    fun thresholdsAreConfigurable() {
        val policy = SummaryTriggerPolicy(messageThreshold = 4, naturalBreakMinMessages = 2)
        assertTrue(policy.shouldSummarize(exchange(2, lastRole = ChatRole.Mentor)))
        assertFalse(policy.shouldSummarize(exchange(1, lastRole = ChatRole.User)))
        assertTrue(policy.shouldSummarize(exchange(4, lastRole = ChatRole.User)))
    }
}
