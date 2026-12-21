package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFactInput
import io.github.surang.mentorloop.domain.tools.MemorySaveValidation
import io.github.surang.mentorloop.domain.tools.MemoryToolValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryToolValidatorTest {
    @Test
    fun validFactsAreParsedNormalizedAndDeduplicatedWithinCall() {
        val result = MemoryToolValidator.validate(
            """
            {"facts":[
              {"category":"exam_date","content":"  2027 年 1 月 12 日  考试 "},
              {"category":"weakness","content":"条件概率\n计算"},
              {"category":"exam_date","content":"2027 年 1 月 12 日 考试"}
            ]}
            """.trimIndent(),
        )
        assertTrue(result is MemorySaveValidation.Valid)
        val valid = result as MemorySaveValidation.Valid
        assertEquals(
            listOf(
                MemoryFactInput(MemoryCategory.ExamDate, "2027 年 1 月 12 日 考试"),
                MemoryFactInput(MemoryCategory.Weakness, "条件概率 计算"),
            ),
            valid.facts,
        )
        assertTrue(valid.canonicalArgumentsJson.contains("\"exam_date\""))
        assertTrue(valid.canonicalArgumentsJson.contains("条件概率 计算"))
    }

    @Test
    fun invalidArgumentsAndCategoriesAreRejected() {
        listOf(
            "" to "缺少",
            "{not json" to "JSON",
            "[]" to "对象",
            """{"facts":[]}""" to "至少",
            """{"facts":"x"}""" to "数组",
            """{"facts":[{"category":"likes","content":"x"}]}""" to "category 无效",
            """{"facts":[{"category":"other"}]}""" to "content",
            """{"facts":[{"category":"other","content":"   "}]}""" to "不能为空",
            """{"facts":[{"category":"other","content":"${"长".repeat(501)}"}]}""" to "过长",
            """{"facts":[{"category":"other","content":"x","extra":1}]}""" to "不支持",
            """{"facts":[{"category":"other","content":"x"}],"extra":1}""" to "不支持",
            """{"facts":[${(1..21).joinToString(",") { """{"category":"other","content":"fact $it"}""" }}]}""" to "最多",
            """{"facts":[{"category":"other","content":"x"},{"category":"other","content":""}]}""" to "第 2 条",
        ).forEach { (raw, expectedFragment) ->
            val result = MemoryToolValidator.validate(raw)
            assertTrue("Expected invalid for: $raw", result is MemorySaveValidation.Invalid)
            assertTrue(
                "Expected message to contain '$expectedFragment' but was '${(result as MemorySaveValidation.Invalid).message}'",
                result.message.contains(expectedFragment),
            )
        }
    }
}
