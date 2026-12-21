package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.domain.model.MemoryFactInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFactStoreTest {
    @Test
    fun inMemoryStoreSupportsInsertUpdateDeleteAndClear() = runTest {
        val store = InMemoryMemoryFactStore()
        assertTrue(store.facts.first().isEmpty())

        val first = store.insert(
            MemoryFact(
                category = MemoryCategory.ExamDate,
                content = "2027-01-12",
                sourceMessageId = 3L,
                createdAt = 10L,
                updatedAt = 10L,
            ),
        )
        val second = store.insert(
            MemoryFact(
                category = MemoryCategory.Weakness,
                content = "条件概率",
                createdAt = 20L,
                updatedAt = 20L,
            ),
        )
        assertTrue(first.id > 0L)
        assertTrue(second.id > first.id)
        assertEquals(listOf(first, second), store.loadAll())
        assertEquals(listOf(first, second), store.facts.first())

        val edited = first.copy(category = MemoryCategory.Subject, content = "概率论", updatedAt = 30L)
        store.update(edited)
        assertEquals(edited, store.findByKey(MemoryCategory.Subject, "概率论"))
        assertNull(store.findByKey(MemoryCategory.ExamDate, "2027-01-12"))

        store.delete(second.id)
        assertEquals(listOf(edited), store.facts.first())

        store.clear()
        assertTrue(store.loadAll().isEmpty())
    }

    @Test
    fun upsertDeduplicatesByNormalizedCategoryAndContentUpdatingExistingRow() = runTest {
        val store = InMemoryMemoryFactStore()
        val first = store.upsert(
            input = MemoryFactInput(MemoryCategory.Preference, "晚上  学习"),
            sourceMessageId = 1L,
            nowMillis = 100L,
        )
        assertTrue(first.created)
        assertEquals("晚上 学习", first.fact.content)
        assertEquals(1L, first.fact.sourceMessageId)
        assertNull(first.previousContent)

        val second = store.upsert(
            input = MemoryFactInput(MemoryCategory.Preference, " 晚上 学习 "),
            sourceMessageId = 2L,
            nowMillis = 200L,
        )
        assertFalse(second.created)
        assertEquals(first.fact.id, second.fact.id)
        assertEquals(100L, second.fact.createdAt)
        assertEquals(200L, second.fact.updatedAt)
        assertEquals(2L, second.fact.sourceMessageId)
        assertEquals("晚上 学习", second.previousContent)
        assertEquals(1, store.facts.first().size)

        val differentCategory = store.upsert(
            input = MemoryFactInput(MemoryCategory.Subject, "晚上 学习"),
            sourceMessageId = 5L,
            nowMillis = 300L,
        )
        assertTrue(differentCategory.created)
        assertEquals(2, store.facts.first().size)
        assertEquals(5L, differentCategory.fact.sourceMessageId)

        val updatedWithoutSource = store.upsert(
            input = MemoryFactInput(MemoryCategory.Subject, "  晚上  学习  "),
            sourceMessageId = null,
            nowMillis = 400L,
        )
        assertFalse(updatedWithoutSource.created)
        assertNotNull(updatedWithoutSource.fact.id)
        assertEquals(300L, updatedWithoutSource.fact.createdAt)
        assertEquals(400L, updatedWithoutSource.fact.updatedAt)
        assertEquals(5L, updatedWithoutSource.fact.sourceMessageId)
    }
}
