package io.github.surang.mentorloop

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomMessageStore
import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole
import io.github.surang.mentorloop.domain.model.MessageStatus
import io.github.surang.mentorloop.domain.model.TokenUsage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatRoomPersistenceTest {
    @Test
    fun roomMessageStorePersistsUsageAndDeletionAcrossRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-chat-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(
            context,
            MentorLoopDatabase::class.java,
            databaseName,
        ).build()
        try {
            val store = RoomMessageStore(database)
            val user = store.append(
                ChatMessage(
                    role = ChatRole.User,
                    content = "持久化问题",
                    status = MessageStatus.Sent,
                    timestamp = 1_766_199_000_000L,
                ),
            )
            val assistant = store.append(
                ChatMessage(
                    role = ChatRole.Mentor,
                    content = "持久化回复",
                    status = MessageStatus.Sent,
                    timestamp = 1_766_199_060_000L,
                    tokenUsage = TokenUsage(10, 20, 30),
                ),
            )
            assertTrue(user.id > 0L)
            assertTrue(assistant.id > user.id)
            assertEquals(listOf(user, assistant), store.messages.first())

            database.close()
            database = Room.databaseBuilder(
                context,
                MentorLoopDatabase::class.java,
                databaseName,
            ).build()
            val recreated = RoomMessageStore(database)
            assertEquals(listOf(user, assistant), recreated.messages.first())

            recreated.delete(user.id)
            assertEquals(listOf(assistant), recreated.messages.first())

            recreated.update(assistant.copy(status = MessageStatus.Cancelled))
            val updated = recreated.messages.first().single()
            assertEquals(MessageStatus.Cancelled, updated.status)
            assertEquals(TokenUsage(10, 20, 30), updated.tokenUsage)
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
