package io.github.surang.mentorloop.domain.prompt

/**
 * Deterministic, provider-agnostic token estimate used for local context trimming.
 *
 * The heuristic intentionally stays simple and dependency-free: CJK/full-width/Kana/Hangul code
 * points count as roughly one token each, while whitespace is ignored and other characters are
 * grouped at four per token (rounded up). Values are only used to budget request size; they are
 * not billing or usage estimates and never replace provider-reported token usage.
 */
object TokenEstimator {
    /** Chat-format overhead (role/message delimiters) charged per completion message. */
    const val DEFAULT_MESSAGE_OVERHEAD_TOKENS: Int = 4

    fun estimateText(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            index += Character.charCount(codePoint)
            if (Character.isWhitespace(codePoint)) continue
            if (isCjk(codePoint)) cjk += 1 else other += 1
        }
        return cjk + (other + 3) / 4
    }

    fun estimateMessage(
        content: String,
        hasImagePayload: Boolean = false,
        imageTokenCost: Int = ImageContextPolicy.IMAGE_TOKEN_COST,
        messageOverheadTokens: Int = DEFAULT_MESSAGE_OVERHEAD_TOKENS,
    ): Int = messageOverheadTokens.coerceAtLeast(0) +
        estimateText(content) +
        if (hasImagePayload) imageTokenCost.coerceAtLeast(0) else 0

    private fun isCjk(codePoint: Int): Boolean =
        codePoint in 0x2E80..0x9FFF || // CJK radicals, kana, unified ideographs
            codePoint in 0xAC00..0xD7AF || // Hangul syllables
            codePoint in 0xF900..0xFAFF || // CJK compatibility ideographs
            codePoint in 0xFE30..0xFE4F ||
            codePoint in 0xFF00..0xFFEF || // full-width forms
            codePoint in 0x20000..0x2FA1F
}
