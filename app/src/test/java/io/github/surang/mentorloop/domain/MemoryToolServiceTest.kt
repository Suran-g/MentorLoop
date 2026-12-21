package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.app.ImmediateAppTransactionRunner
import io.github.surang.mentorloop.data.InMemoryMemoryFactStore
import io.github.surang.mentorloop.data.InMemoryPendingActionStore
import io.github.surang.mentorloop.domain.memory.MemorySaveOutcome
import io.github.surang.mentorloop.domain.memory.MemoryToolService
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.PendingActionStatus
import io.github.surang.mentorloop.platform.AppClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class MemoryToolServiceTest {
    private class TestClock(var nowMillis: Long) : AppClock {
        override val zone: ZoneId = ZoneId.of("Asia/Shanghai")
        override fun now(): Instant = Instant.ofEpochMilli(nowMillis)
    }

    @Test
    fun validSaveAutoAppliesUpsertsAndUpdatesDuplicatesInsteadOfAccumulating() = runTest {
        val store = InMemoryMemoryFactStore()
        val actions = InMemoryPendingActionStore()
        val clock = TestClock(1_000L)
        val service = MemoryToolService(
            memoryFactStore = store,
            pendingActionStore = actions,
            clock = clock,
            transactionRunner = ImmediateAppTransactionRunner,
        )

        val first = service.save(
            rawArgumentsJson = """
                {"facts":[
                  {"category":"exam_date","content":" 2027 年 1 月 12 日期末考试 "},
                  {"category":"weakness","content":"条件概率和特征值"}
                ]}
            """.trimIndent(),
            sourceMessageId = 42L,
        )
        assertTrue(first is MemorySaveOutcome.Applied)
        val firstOutcome = first as MemorySaveOutcome.Applied
        assertEquals(PendingActionStatus.Applied, firstOutcome.action.status)
        assertEquals(1_000L, firstOutcome.action.createdAt)
        assertEquals(1_000L, firstOutcome.action.resolvedAt)
        assertTrue(firstOutcome.upserts.all { it.created })
        val stored = store.facts.first()
        assertEquals(2, stored.size)
        assertEquals(
            listOf("2027 年 1 月 12 日期末考试", "条件概率和特征值"),
            stored.map { it.content },
        )
        assertTrue(stored.all { it.sourceMessageId == 42L })
        assertTrue(stored.all { it.createdAt == 1_000L && it.updatedAt == 1_000L })

        val createdAtByContent = stored.associate { it.content to it.createdAt }
        clock.nowMillis = 2_000L
        val second = service.save(
            rawArgumentsJson = """
                {"facts":[
                  {"category":"exam_date","content":"2027  年 1 月 12 日期末考试"},
                  {"category":"preference","content":"晚上九点后适合做整块练习"}
                ]}
            """.trimIndent(),
            sourceMessageId = 77L,
        )
        assertTrue(second is MemorySaveOutcome.Applied)
        val secondOutcome = second as MemorySaveOutcome.Applied
        val updatedAction = secondOutcome.action
        assertEquals(PendingActionStatus.Applied, updatedAction.status)
        assertTrue(updatedAction.summary.contains("新增 1 条"))
        assertTrue(updatedAction.summary.contains("更新 1 条"))
        assertEquals(2, updatedAction.changes.size)
        assertTrue(updatedAction.changes.any { it.before != null && it.after == "2027 年 1 月 12 日期末考试" })

        val afterSecond = store.facts.first()
        assertEquals(3, afterSecond.size)
        val examFacts = afterSecond.filter { it.category == MemoryCategory.ExamDate }
        assertEquals(1, examFacts.size)
        assertEquals(1_000L, examFacts.single().createdAt)
        assertEquals(2_000L, examFacts.single().updatedAt)
        assertEquals(77L, examFacts.single().sourceMessageId)
        assertEquals(createdAtByContent["2027 年 1 月 12 日期末考试"], examFacts.single().createdAt)
        val weakness = afterSecond.single { it.category == MemoryCategory.Weakness }
        assertEquals(1_000L, weakness.updatedAt)
        assertEquals(1_000L, weakness.createdAt)
        // Weakness was not included in the second call, so it keeps its original source.
        assertEquals(42L, weakness.sourceMessageId)
        assertEquals(2, actions.actions.first().count { it.status == PendingActionStatus.Applied })
    }

    @Test
    fun caseInsensitiveDuplicatesUpdateTheSameFact() = runTest {
        val store = InMemoryMemoryFactStore()
        val actions = InMemoryPendingActionStore()
        val clock = TestClock(100L)
        val service = MemoryToolService(store, actions, clock, ImmediateAppTransactionRunner)

        service.save("""{"facts":[{"category":"subject","content":"Linear Algebra"}]}""", 1L)
        clock.nowMillis = 200L
        val outcome = service.save(
            """{"facts":[{"category":"subject","content":"  linear   algebra  "}]}""",
            2L,
        )
        assertTrue(outcome is MemorySaveOutcome.Applied)
        val facts = store.facts.first()
        assertEquals(1, facts.size)
        assertEquals("linear algebra", facts.single().content)
        assertEquals(100L, facts.single().createdAt)
        assertEquals(200L, facts.single().updatedAt)
        assertFalse((outcome as MemorySaveOutcome.Applied).upserts.single().created)
    }

    @Test
    fun invalidSaveRecordsFailedActionAndLeavesMemoryUntouched() = runTest {
        val store = InMemoryMemoryFactStore()
        val actions = InMemoryPendingActionStore()
        val clock = TestClock(500L)
        val service = MemoryToolService(store, actions, clock, ImmediateAppTransactionRunner)

        val outcome = service.save(
            """{"facts":[{"category":"other","content":"ok"},{"category":"bad","content":"no"}]}""",
            sourceMessageId = 5L,
        )
        assertTrue(outcome is MemorySaveOutcome.Failed)
        val failed = (outcome as MemorySaveOutcome.Failed).action
        assertEquals(PendingActionStatus.Failed, failed.status)
        assertTrue(failed.errorDetail!!.contains("category 无效"))
        assertEquals(500L, failed.createdAt)
        assertEquals(500L, failed.resolvedAt)
        assertTrue(store.facts.first().isEmpty())
        assertEquals(listOf(failed), actions.actions.first())
    }
}
