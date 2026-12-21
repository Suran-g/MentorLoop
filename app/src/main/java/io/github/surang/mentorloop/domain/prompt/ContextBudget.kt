package io.github.surang.mentorloop.domain.prompt

/**
 * Configurable token budget for one chat request.
 *
 * Protected layers (system prompt with persona/base behavior/safety/time, goals/todos snapshot,
 * rolling summary, future memory layers, tool-outcome and supervision-plan context) are always
 * kept intact. The budget applies to protected layers plus the recent conversation window; the
 * oldest conversation messages are dropped first, while the latest relevant turn and pinned
 * pending-action cards are always retained. Image payloads are counted at [imageTokenCost] and
 * only the newest images inside [maxRecentImages] and [maxRecentImageTokens] are sent inline.
 */
data class ContextBudget(
    val maxTotalTokens: Int = DEFAULT_MAX_TOTAL_TOKENS,
    val messageOverheadTokens: Int = TokenEstimator.DEFAULT_MESSAGE_OVERHEAD_TOKENS,
    val imageTokenCost: Int = ImageContextPolicy.IMAGE_TOKEN_COST,
    val maxRecentImages: Int = ImageContextPolicy.MAX_RECENT_IMAGE_MESSAGES,
    val maxRecentImageTokens: Int = ImageContextPolicy.MAX_RECENT_IMAGE_TOKENS,
) {
    companion object {
        /**
         * Conservative total input budget per request. Leaving margin below typical provider
         * context windows keeps long chats bounded while protected layers and recent turns fit.
         */
        const val DEFAULT_MAX_TOTAL_TOKENS: Int = 6_000
    }
}
