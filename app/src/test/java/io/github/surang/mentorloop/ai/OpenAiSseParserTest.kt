package io.github.surang.mentorloop.ai

import io.github.surang.mentorloop.domain.model.TokenUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiSseParserTest {
    @Test
    fun parsesContentDeltasAndDoneMarker() {
        val first = OpenAiSseParser.parseLine(
            """data: {"id":"chunk-1","choices":[{"index":0,"delta":{"content":"你好"}}]}""",
        )
        val second = OpenAiSseParser.parseLine(
            "data: {\"choices\":[{\"delta\":{\"content\":\"，世界\"}}]}\r",
        )
        val done = OpenAiSseParser.parseLine("data: [DONE]")

        assertEquals("你好", first?.contentDelta)
        assertNull(first?.usage)
        assertEquals("，世界", second?.contentDelta)
        assertEquals(SseChunk(done = true), done)
    }

    @Test
    fun parsesUsageChunkAndIgnoresNullUsageFields() {
        val usageChunk = OpenAiSseParser.parseLine(
            """data: {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":8,"total_tokens":20}}""",
        )
        val nullUsage = OpenAiSseParser.parseLine(
            """data: {"choices":[{"delta":{"content":"x"}}],"usage":null}""",
        )

        assertEquals(TokenUsage(12, 8, 20), usageChunk?.usage)
        assertNull(usageChunk?.contentDelta)
        assertEquals("x", nullUsage?.contentDelta)
        assertNull(nullUsage?.usage)
    }

    @Test
    fun ignoresBlankCommentAndNonDataLines() {
        assertNull(OpenAiSseParser.parseLine(""))
        assertNull(OpenAiSseParser.parseLine("   "))
        assertNull(OpenAiSseParser.parseLine(": keep-alive"))
        assertNull(OpenAiSseParser.parseLine("event: message"))
        assertNull(OpenAiSseParser.parseLine("id: 42"))
        assertNull(OpenAiSseParser.parseLine("""data: {"choices":[{"delta":{}}]}"""))
        assertNull(OpenAiSseParser.parseLine("""data: {"choices":[{"delta":{"content":""}}]}"""))
    }

    @Test
    fun parsesErrorChunkAndMalformedJsonWithoutLeakingPayload() {
        val error = OpenAiSseParser.parseLine(
            """data: {"error":{"message":"rate limited for sk-secret"}}""",
        )
        val malformed = OpenAiSseParser.parseLine("data: {not-json")

        assertTrue(error?.error == true)
        assertTrue(malformed?.error == true)
        assertFalse(error.toString().contains("sk-secret"))
    }

    @Test
    fun parsesEscapedCharactersInContent() {
        val chunk = OpenAiSseParser.parseLine(
            """data: {"choices":[{"delta":{"content":"line1\nline2 \"quoted\" \u4f60\u597d"}}]}""",
        )
        assertEquals("line1\nline2 \"quoted\" 你好", chunk?.contentDelta)
    }

    @Test
    fun parsesStreamedToolCallDeltasWithIdNameArgumentFragmentsAndFinishReason() {
        val first = OpenAiSseParser.parseLine(
            """data: {"choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"call_abc","type":"function","function":{"name":"create_goal","arguments":"{\"title\":"}}]},"finish_reason":null}]}""",
        )
        val second = OpenAiSseParser.parseLine(
            """data: {"choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"复习\"}"}}]}}]}""",
        )
        val finish = OpenAiSseParser.parseLine(
            """data: {"choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}""",
        )

        assertEquals(
            ToolCallDelta(
                index = 0,
                id = "call_abc",
                type = "function",
                name = "create_goal",
                argumentsDelta = "{\"title\":",
            ),
            first?.toolCallDeltas?.single(),
        )
        assertNull(first?.contentDelta)
        assertEquals(
            ToolCallDelta(index = 0, argumentsDelta = "\"复习\"}"),
            second?.toolCallDeltas?.single(),
        )
        assertEquals("tool_calls", finish?.finishReason)
        assertTrue(finish?.toolCallDeltas.isNullOrEmpty())
        assertNull(finish?.contentDelta)
    }

    @Test
    fun parsesMultipleToolCallsInOneChunkAndStructuredArgumentsFallback() {
        val chunk = OpenAiSseParser.parseLine(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"archive_goal","arguments":{"goalId":7}}},{"index":1,"id":"call_2","function":{"name":"complete_todo","arguments":"{}"}}]}}]}""",
        )

        val deltas = chunk?.toolCallDeltas.orEmpty()
        assertEquals(2, deltas.size)
        assertEquals("archive_goal", deltas[0].name)
        assertEquals("""{"goalId":7}""", deltas[0].argumentsDelta)
        assertEquals("complete_todo", deltas[1].name)
        assertEquals("{}", deltas[1].argumentsDelta)
    }
}
