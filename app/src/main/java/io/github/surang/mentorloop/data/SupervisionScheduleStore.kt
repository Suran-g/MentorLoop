package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Persistent storage for the supervision rhythm used by daily plan generation and validation.
 * Production uses DataStore; tests supply an in-memory fake through the container seam.
 */
interface SupervisionScheduleStore {
    val schedule: Flow<SupervisionSchedule>

    suspend fun save(schedule: SupervisionSchedule)

    suspend fun clear()
}

class InMemorySupervisionScheduleStore(
    initial: SupervisionSchedule = SupervisionSchedule(),
) : SupervisionScheduleStore {
    private val state = MutableStateFlow(initial)

    override val schedule: Flow<SupervisionSchedule> = state

    override suspend fun save(schedule: SupervisionSchedule) {
        state.value = schedule
    }

    override suspend fun clear() {
        state.value = SupervisionSchedule()
    }
}
