package io.github.surang.mentorloop.data

import io.github.surang.mentorloop.domain.model.SupervisionPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Persistent storage for daily supervision plans. At most one plan exists per local date;
 * [save] replaces any existing plan for that date rather than creating a duplicate.
 */
interface SupervisionPlanStore {
    val plans: Flow<List<SupervisionPlan>>

    fun observePlan(date: LocalDate): Flow<SupervisionPlan?>

    suspend fun loadPlan(date: LocalDate): SupervisionPlan?

    suspend fun save(plan: SupervisionPlan): SupervisionPlan

    /** Replaces every plan/check-in with [plans], preserving explicit ids for backup restore. */
    suspend fun replaceAll(plans: List<SupervisionPlan>)

    suspend fun clear()
}

class InMemorySupervisionPlanStore(
    initialPlans: List<SupervisionPlan> = emptyList(),
) : SupervisionPlanStore {
    private val lock = Mutex()
    private val state = MutableStateFlow<List<SupervisionPlan>>(emptyList())
    private var nextPlanId: Long = 1L
    private var nextCheckinId: Long = 1L

    init {
        val normalized = mutableListOf<SupervisionPlan>()
        initialPlans.forEach { plan ->
            val planId = if (plan.id == 0L) {
                nextPlanId++
            } else {
                if (plan.id >= nextPlanId) nextPlanId = plan.id + 1L
                plan.id
            }
            val checkins = plan.checkins.map { checkin ->
                val id = if (checkin.id == 0L) {
                    nextCheckinId++
                } else {
                    if (checkin.id >= nextCheckinId) nextCheckinId = checkin.id + 1L
                    checkin.id
                }
                checkin.copy(id = id)
            }
            normalized.removeAll { it.date == plan.date }
            normalized += plan.copy(id = planId, checkins = sortCheckins(checkins))
        }
        state.value = normalized.sortedBy { it.date }
    }

    override val plans: Flow<List<SupervisionPlan>> = state

    override fun observePlan(date: LocalDate): Flow<SupervisionPlan?> =
        state.map { list -> list.firstOrNull { it.date == date } }

    override suspend fun loadPlan(date: LocalDate): SupervisionPlan? =
        state.value.firstOrNull { it.date == date }

    override suspend fun save(plan: SupervisionPlan): SupervisionPlan = lock.withLock {
        val existing = state.value.firstOrNull { it.date == plan.date }
        val planId = when {
            existing != null -> existing.id
            plan.id != 0L && state.value.none { it.id == plan.id } -> {
                if (plan.id >= nextPlanId) nextPlanId = plan.id + 1L
                plan.id
            }

            else -> nextPlanId++
        }
        val existingCheckinIds = existing?.checkins?.map { it.id }?.toSet().orEmpty()
        val usedCheckinIds = mutableSetOf<Long>()
        val savedCheckins = plan.checkins.map { checkin ->
            val id = when {
                checkin.id != 0L && checkin.id in existingCheckinIds && checkin.id !in usedCheckinIds ->
                    checkin.id

                checkin.id != 0L && existingCheckinIds.isEmpty() && checkin.id !in usedCheckinIds &&
                    state.value.none { other ->
                        other.date != plan.date && other.checkins.any { it.id == checkin.id }
                    } -> {
                    if (checkin.id >= nextCheckinId) nextCheckinId = checkin.id + 1L
                    checkin.id
                }

                else -> nextCheckinId++
            }
            usedCheckinIds += id
            checkin.copy(id = id)
        }
        val saved = plan.copy(id = planId, checkins = sortCheckins(savedCheckins))
        state.value = (state.value.filterNot { it.date == plan.date } + saved).sortedBy { it.date }
        saved
    }

    override suspend fun replaceAll(plans: List<SupervisionPlan>) = lock.withLock {
        var maxPlanId = 0L
        var maxCheckinId = 0L
        val normalized = plans.map { plan ->
            if (plan.id > maxPlanId) maxPlanId = plan.id
            val checkins = plan.checkins.map { checkin ->
                if (checkin.id > maxCheckinId) maxCheckinId = checkin.id
                checkin
            }
            plan.copy(checkins = sortCheckins(checkins))
        }.sortedBy { it.date }
        nextPlanId = maxPlanId + 1L
        nextCheckinId = maxCheckinId + 1L
        state.value = normalized
    }

    override suspend fun clear() = lock.withLock {
        state.value = emptyList()
        nextPlanId = 1L
        nextCheckinId = 1L
    }

    private fun sortCheckins(
        checkins: List<io.github.surang.mentorloop.domain.model.SupervisionCheckin>,
    ) = checkins.sortedWith(
        compareBy<io.github.surang.mentorloop.domain.model.SupervisionCheckin> { it.windowStart }
            .thenBy { it.windowEnd }
            .thenBy { it.id },
    )
}
