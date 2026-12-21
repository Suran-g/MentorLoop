package io.github.surang.mentorloop.domain

import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.supervision.PlanParseError
import io.github.surang.mentorloop.domain.supervision.PlanParseResult
import io.github.surang.mentorloop.domain.supervision.PlanResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class PlanResponseParserTest {
    @Test
    fun parsesStructuredPlanJsonWithAllIntents() {
        val raw = """
            {
              "checkins": [
                {"windowStart":"07:30","windowEnd":"09:30","intent":"plan","draft":"早上先做例题"},
                {"windowStart":"12:30","windowEnd":"13:30","intent":"progress","draft":"看看上午进度"},
                {"windowStart":"20:30","windowEnd":"22:00","intent":"review","draft":"晚上回顾错题"},
                {"windowStart":"22:00","windowEnd":"22:30","intent":"follow-up","draft":"跟进一下"}
              ]
            }
        """.trimIndent()

        val result = PlanResponseParser.parse(raw) as PlanParseResult.Success
        assertEquals(4, result.checkins.size)
        val first = result.checkins.first()
        assertEquals(LocalTime.of(7, 30), first.windowStart)
        assertEquals(LocalTime.of(9, 30), first.windowEnd)
        assertEquals(CheckinIntent.Plan, first.intent)
        assertEquals("早上先做例题", first.draft)
        assertEquals(CheckinIntent.Progress, result.checkins[1].intent)
        assertEquals(CheckinIntent.Review, result.checkins[2].intent)
        assertEquals(CheckinIntent.FollowUp, result.checkins[3].intent)
    }

    @Test
    fun toleratesCodeFencesAndSurroundingProse() {
        val raw = """
            这是今天的安排：
            ```json
            {"checkins":[{"windowStart":"7:45","windowEnd":"8:45","intent":"跟进","draft":"检查任务"}]}
            ```
            希望有帮助。
        """.trimIndent()

        val result = PlanResponseParser.parse(raw) as PlanParseResult.Success
        val checkin = result.checkins.single()
        assertEquals(LocalTime.of(7, 45), checkin.windowStart)
        assertEquals(LocalTime.of(8, 45), checkin.windowEnd)
        assertEquals(CheckinIntent.FollowUp, checkin.intent)
    }

    @Test
    fun acceptsBareArrayShape() {
        val raw = """[{"windowStart":"20:30","windowEnd":"21:00","intent":"review","draft":"回顾"}]"""
        val result = PlanResponseParser.parse(raw) as PlanParseResult.Success
        assertEquals(CheckinIntent.Review, result.checkins.single().intent)
    }

    @Test
    fun rejectsEmptyAndMalformedJson() {
        assertEquals(
            PlanParseResult.Failure(PlanParseError.EmptyResponse),
            PlanResponseParser.parse("   "),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidJson),
            PlanResponseParser.parse("not json at all"),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidJson),
            PlanResponseParser.parse("""{"checkins": ["""),
        )
    }

    @Test
    fun rejectsInvalidStructureTimeIntentAndBlankDraft() {
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidStructure),
            PlanResponseParser.parse("""{"foo":"bar"}"""),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidStructure),
            PlanResponseParser.parse("""{"checkins":["oops"]}"""),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidTimeFormat),
            PlanResponseParser.parse(
                """{"checkins":[{"windowStart":"25:00","windowEnd":"09:30","intent":"plan","draft":"x"}]}""",
            ),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.InvalidIntent),
            PlanResponseParser.parse(
                """{"checkins":[{"windowStart":"07:30","windowEnd":"09:30","intent":"unknown","draft":"x"}]}""",
            ),
        )
        assertEquals(
            PlanParseResult.Failure(PlanParseError.BlankDraft),
            PlanResponseParser.parse(
                """{"checkins":[{"windowStart":"07:30","windowEnd":"09:30","intent":"plan","draft":"   "}]}""",
            ),
        )
    }

    @Test
    fun parseTimeIsStrict() {
        assertEquals(LocalTime.of(7, 5), PlanResponseParser.parseTime("07:05"))
        assertEquals(LocalTime.of(7, 5), PlanResponseParser.parseTime("7:05"))
        assertEquals(LocalTime.of(23, 59), PlanResponseParser.parseTime("23:59"))
        assertTrue(PlanResponseParser.parseTime("24:00") == null)
        assertTrue(PlanResponseParser.parseTime("07:60") == null)
        assertTrue(PlanResponseParser.parseTime("7") == null)
        assertTrue(PlanResponseParser.parseTime(null) == null)
    }
}
