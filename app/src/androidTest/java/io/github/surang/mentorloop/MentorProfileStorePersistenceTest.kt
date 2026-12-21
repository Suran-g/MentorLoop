package io.github.surang.mentorloop

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.MentorLoopDatabase
import io.github.surang.mentorloop.data.RoomMentorProfileStore
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MentorProfileStorePersistenceTest {
    @Test
    fun roomStorePersistsActiveProfileAcrossRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "mentorloop-persona-test-${System.nanoTime()}.db"
        var database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName).build()
        try {
            val store = RoomMentorProfileStore(database)
            assertEquals(MentorPresets.strictCoach(), store.profile.first())

            val saved = MentorPresets.blank().copy(
                name = "持久化导师",
                relationship = "学习伙伴",
                personality = "耐心、直接",
                strictness = 4,
                speakingStyle = "先问进度，再给行动",
                catchphrases = "先完成五分钟",
                bannedWords = "废物",
                sampleMessages = "今天先做哪一件？",
                identityNote = "以学习伙伴介绍自己",
                rawPromptOverride = "原始覆盖内容",
                safetyBoundaries = "自定义边界一\n自定义边界二",
                presetOrigin = MentorPresetOrigin.GentleSenior,
                updatedAt = 12345L,
            )
            store.save(saved)
            assertEquals(saved, store.profile.first())

            database.close()
            database = Room.databaseBuilder(context, MentorLoopDatabase::class.java, databaseName).build()
            val recreated = RoomMentorProfileStore(database)
            assertEquals(saved, recreated.profile.first())
        } finally {
            runCatching { database.close() }
            context.deleteDatabase(databaseName)
        }
    }
}
