package io.github.surang.mentorloop.domain.model

/**
 * Categories used by structured mentor memory. [wireName] is the stable tool/JSON/database
 * representation; labels are localized in the UI and prompt layers.
 */
enum class MemoryCategory(val wireName: String) {
    ExamDate("exam_date"),
    Subject("subject"),
    Weakness("weakness"),
    Preference("preference"),
    Commitment("commitment"),
    Other("other"),
    ;

    companion object {
        fun fromWire(raw: String): MemoryCategory? =
            entries.firstOrNull { it.wireName == raw.trim().lowercase() }
    }
}

/**
 * One structured fact the mentor retains about the learner. Facts are deduplicated by category
 * plus normalized content; [sourceMessageId] optionally records the learner message that
 * prompted the memory.
 */
data class MemoryFact(
    val id: Long = 0L,
    val category: MemoryCategory,
    val content: String,
    val sourceMessageId: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

/** Validated input to a memory upsert. */
data class MemoryFactInput(
    val category: MemoryCategory,
    val content: String,
)
