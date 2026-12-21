package io.github.surang.mentorloop.domain.prompt

import io.github.surang.mentorloop.domain.model.ChatMessage
import io.github.surang.mentorloop.domain.model.ChatRole

/**
 * Keeps image payloads out of older history turns. Only the most recent user image messages get
 * their base64 data URL attached to the request; older image messages stay as a textual marker so
 * the mentor still knows an image was shared without blowing up the request budget.
 */
object ImageContextPolicy {
    const val MAX_RECENT_IMAGE_MESSAGES: Int = 3

    /**
     * Approximate token cost charged per inline image payload during context budgeting. Providers
     * bound vision image cost internally; this local estimate keeps requests predictably small.
     */
    const val IMAGE_TOKEN_COST: Int = 512

    /** Small recent-image budget shared by context assembly (two images by default). */
    const val MAX_RECENT_IMAGE_TOKENS: Int = 1_024
    const val OMITTED_IMAGE_MARKER: String = "【此前发送的图片已省略】"

    fun recentImageIds(
        history: List<ChatMessage>,
        maxImages: Int = MAX_RECENT_IMAGE_MESSAGES,
        maxImageTokens: Int = Int.MAX_VALUE,
        imageTokenCost: Int = IMAGE_TOKEN_COST,
    ): Set<Long> {
        if (maxImages <= 0) return emptySet()
        val cost = imageTokenCost.coerceAtLeast(0)
        if (cost > 0 && maxImageTokens < cost) return emptySet()
        val ids = LinkedHashSet<Long>()
        var usedTokens = 0
        for (message in history.asReversed()) {
            if (message.role != ChatRole.User) continue
            val imageId = message.imageId ?: continue
            if (imageId in ids) continue
            if (ids.size >= maxImages) break
            if (cost > 0 && usedTokens + cost > maxImageTokens) break
            ids.add(imageId)
            usedTokens += cost
        }
        return ids
    }

    fun omittedImageText(caption: String): String = buildString {
        val trimmed = caption.trim()
        if (trimmed.isNotEmpty()) {
            append(trimmed)
            append('\n')
        }
        append(OMITTED_IMAGE_MARKER)
    }
}
