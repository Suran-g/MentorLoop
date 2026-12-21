package io.github.surang.mentorloop.ui.goals

import io.github.surang.mentorloop.domain.model.GoalProgress
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GoalCopyTest {
    @Test
    fun deadlineAndRemainingDaysAreDeterministic() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals("2027 年 1 月 12 日", GoalCopy.formatDeadline(LocalDate.of(2027, 1, 12)))
        assertEquals("还剩 23 天", GoalCopy.remainingDaysLabel(LocalDate.of(2027, 1, 12), today))
        assertEquals("今天截止", GoalCopy.remainingDaysLabel(today, today))
        assertEquals("已过期 2 天", GoalCopy.remainingDaysLabel(today.minusDays(2), today))
    }

    @Test
    fun completionPercentageAndAverageRoundSensibly() {
        val progress = listOf(
            GoalProgress(completedCount = 1, totalCount = 3),
            GoalProgress(completedCount = 2, totalCount = 2),
        )
        assertEquals("33%", GoalCopy.percentLabel(1f / 3f))
        assertEquals(67, GoalCopy.averageCompletionPercent(progress))
        assertEquals(0, GoalCopy.averageCompletionPercent(emptyList()))
    }
}
