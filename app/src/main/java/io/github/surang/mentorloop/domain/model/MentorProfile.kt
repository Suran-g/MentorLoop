package io.github.surang.mentorloop.domain.model

/**
 * Which built-in template a profile was copied from. [Custom] means the profile was created
 * from scratch (or is the blank persona).
 */
enum class MentorPresetOrigin(val id: String) {
    StrictCoach("strict_coach"),
    GentleSenior("gentle_senior"),
    HumorousBuddy("humorous_buddy"),
    Custom("custom"),
    ;

    companion object {
        fun fromId(id: String): MentorPresetOrigin =
            entries.firstOrNull { it.id == id } ?: Custom
    }
}

val DEFAULT_SAFETY_BOUNDARIES: String = listOf(
    "不羞辱、不贬低学习者",
    "不制造焦虑，也不用内疚或过度压力推动学习",
    "不提供医疗或法律建议，必要时建议咨询专业人士",
).joinToString("\n")

/**
 * The learner's single active mentor persona. Structured fields are the primary editing surface;
 * [rawPromptOverride], when non-blank, replaces the persona block generated from them while the
 * structured values stay preserved.
 */
data class MentorProfile(
    val name: String = "",
    val relationship: String = "",
    val personality: String = "",
    val strictness: Int = 3,
    val speakingStyle: String = "",
    val catchphrases: String = "",
    val bannedWords: String = "",
    val sampleMessages: String = "",
    val identityNote: String = "",
    val rawPromptOverride: String = "",
    val safetyBoundaries: String = DEFAULT_SAFETY_BOUNDARIES,
    val presetOrigin: MentorPresetOrigin = MentorPresetOrigin.Custom,
    val updatedAt: Long = 0L,
) {
    val hasRawPromptOverride: Boolean
        get() = rawPromptOverride.isNotBlank()
}
