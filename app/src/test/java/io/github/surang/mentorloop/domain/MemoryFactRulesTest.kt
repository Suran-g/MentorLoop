package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.memory.MemoryContentValidation
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
import io.github.surang.mentorloop.domain.model.MemoryCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFactRulesTest {
    @Test
    fun normalizeTrimsAndCollapsesWhitespace() {
        val validation = MemoryFactRules.validateContent("  条件概率\t和\n 特征值  计算  ")
        assertTrue(validation is MemoryContentValidation.Valid)
        assertEquals("条件概率 和 特征值 计算", (validation as MemoryContentValidation.Valid).normalized)
        assertEquals("条件概率 和 特征值 计算", MemoryFactRules.normalizeContent(" 条件概率  和 特征值 计算 "))
    }

    @Test
    fun blankAndOversizedContentAreRejected() {
        assertTrue(MemoryFactRules.validateContent("   \n\t ").let { it is MemoryContentValidation.Invalid })
        assertTrue(MemoryFactRules.normalizeContent("") == null)
        val exactLimit = "学".repeat(MemoryFactRules.MAX_CONTENT_LENGTH)
        assertTrue(MemoryFactRules.validateContent(exactLimit) is MemoryContentValidation.Valid)
        val tooLong = "学".repeat(MemoryFactRules.MAX_CONTENT_LENGTH + 1)
        val invalid = MemoryFactRules.validateContent(tooLong)
        assertTrue(invalid is MemoryContentValidation.Invalid)
        assertTrue((invalid as MemoryContentValidation.Invalid).message.contains("500"))
        assertNull(MemoryFactRules.normalizeContent(tooLong))
    }

    @Test
    fun contentKeyIsCaseInsensitiveAndCategoryWireNamesParseDeterministically() {
        assertEquals(
            MemoryFactRules.contentKey("Review Chapter 3"),
            MemoryFactRules.contentKey("review chapter 3"),
        )
        assertEquals(MemoryCategory.ExamDate, MemoryFactRules.categoryParse("exam_date"))
        assertEquals(MemoryCategory.Subject, MemoryFactRules.categoryParse(" SUBJECT "))
        assertEquals(MemoryCategory.Weakness, MemoryFactRules.categoryParse("weakness"))
        assertEquals(MemoryCategory.Preference, MemoryFactRules.categoryParse("preference"))
        assertEquals(MemoryCategory.Commitment, MemoryFactRules.categoryParse("commitment"))
        assertEquals(MemoryCategory.Other, MemoryFactRules.categoryParse("other"))
        assertNull(MemoryFactRules.categoryParse("unknown"))
    }
}
