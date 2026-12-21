package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MentorProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for the single active mentor profile. The production implementation is
 * Room-backed; tests supply an in-memory fake so the container seam stays deterministic.
 */
interface MentorProfileStore {
    val profile: Flow<MentorProfile>

    suspend fun save(profile: MentorProfile)

    suspend fun clear()
}

class InMemoryMentorProfileStore(
    initial: MentorProfile = MentorPresets.strictCoach(),
) : MentorProfileStore {
    private val state = MutableStateFlow(initial)

    override val profile: Flow<MentorProfile> = state

    override suspend fun save(profile: MentorProfile) {
        state.value = profile
    }

    override suspend fun clear() {
        state.value = MentorPresets.strictCoach()
    }
}
