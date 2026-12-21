package io.github.surang.mentorloop.domain.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenEstimatorTest {
    @Test
    fun estimatesCjkAndOtherCharactersDeterministically() {
        assertEquals(0, TokenEstimator.estimateText(""))
        assertEquals(0, TokenEstimator.estimateText("  \n\t "))
        assertEquals(2, TokenEstimator.estimateText("你好"))
        assertEquals(1, TokenEstimator.estimateText("a b"))
        assertEquals(1, TokenEstimator.estimateText("abcd"))
        assertEquals(2, TokenEstimator.estimateText("abcde"))
        assertEquals(4, TokenEstimator.estimateText("你好abcde"))
        assertTrue(
            TokenEstimator.estimateText("长".repeat(100)) >
                TokenEstimator.estimateText("长".repeat(10)),
        )
    }

    @Test
    fun messageEstimateAddsOverheadAndImageCostOnlyForInlineImages() {
        val textOnly = TokenEstimator.estimateMessage("abcd")
        assertEquals(TokenEstimator.DEFAULT_MESSAGE_OVERHEAD_TOKENS + 1, textOnly)
        val withImage = TokenEstimator.estimateMessage(
            content = "abcd",
            hasImagePayload = true,
            imageTokenCost = ImageContextPolicy.IMAGE_TOKEN_COST,
        )
        assertEquals(textOnly + ImageContextPolicy.IMAGE_TOKEN_COST, withImage)
        assertEquals(
            textOnly,
            TokenEstimator.estimateMessage("abcd", hasImagePayload = false, imageTokenCost = 512),
        )
    }
}
