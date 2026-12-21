package io.github.surang.mentorloop.platform

import kotlin.random.Random

/**
 * Injected randomness boundary for supervision scheduling.
 */
interface RandomSource {
    fun nextInt(fromInclusive: Int, untilExclusive: Int): Int
}

class RealRandomSource(
    private val random: Random = Random.Default,
) : RandomSource {
    override fun nextInt(fromInclusive: Int, untilExclusive: Int): Int =
        random.nextInt(fromInclusive, untilExclusive)
}
