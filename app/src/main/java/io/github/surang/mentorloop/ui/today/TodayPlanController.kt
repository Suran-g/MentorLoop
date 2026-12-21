package io.github.surang.mentorloop.ui.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import io.github.surang.mentorloop.domain.supervision.PlanEditResult
import io.github.surang.mentorloop.domain.supervision.PlanValidationError
import io.github.surang.mentorloop.domain.supervision.SupervisionPlanEditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Drives today's supervision plan card: first-open generation (AI or fallback), validated manual
 * window/intent edits, rescheduling through the supervision engine, and live updates as the
 * plan/pause state change in the background.
 */
@Stable
class TodayPlanController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    var plan by mutableStateOf<SupervisionPlan?>(null)
        private set
    var schedule by mutableStateOf(SupervisionSchedule())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf(false)
        private set
    var actionError by mutableStateOf(false)
        private set

    private var started = false
    private var generationJob: Job? = null

    fun onScreenEntered() {
        if (started) return
        started = true
        val today = container.clock.localDate()
        scope.launch {
            container.supervisionScheduleStore.schedule.collect { loaded ->
                schedule = loaded
            }
        }
        scope.launch {
            container.supervisionPlanStore.observePlan(today).collect { loaded ->
                plan = loaded
            }
        }
        generateToday(regenerate = false)
    }

    fun retryTodayPlan() {
        generateToday(regenerate = false)
    }

    fun regenerateTodayPlan() {
        generateToday(regenerate = true)
    }

    /**
     * Validates and optimistically applies a manual check-in edit. Returns validation errors for
     * the dialog; an empty list means the edit was accepted and is being persisted/rescheduled.
     */
    fun updateCheckin(
        checkinId: Long,
        windowStart: LocalTime,
        windowEnd: LocalTime,
        intent: CheckinIntent,
    ): List<PlanValidationError> {
        val current = plan ?: return listOf(PlanValidationError.CheckinNotFound)
        val nowMillis = container.clock.now().toEpochMilli()
        return when (
            val result = SupervisionPlanEditor.edit(
                plan = current,
                checkinId = checkinId,
                windowStart = windowStart,
                windowEnd = windowEnd,
                intent = intent,
                schedule = schedule,
                nowMillis = nowMillis,
            )
        ) {
            is PlanEditResult.Updated -> {
                actionError = false
                plan = result.plan
                scope.launch {
                    try {
                        val saved = container.supervisionPlanStore.save(result.plan)
                        if (plan?.date == saved.date) {
                            plan = saved
                        }
                        container.supervisionEngine.onPlanEdited()
                        val synced = container.supervisionPlanStore.loadPlan(saved.date)
                        if (synced != null && plan?.date == synced.date) {
                            plan = synced
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        if (plan?.date == current.date) {
                            plan = current
                        }
                        actionError = true
                    }
                }
                emptyList()
            }

            is PlanEditResult.Invalid -> result.errors
            PlanEditResult.NotFound -> listOf(PlanValidationError.CheckinNotFound)
        }
    }

    private fun generateToday(regenerate: Boolean) {
        if (generationJob?.isActive == true) return
        val date = container.clock.localDate()
        generationJob = scope.launch {
            isLoading = true
            loadError = false
            actionError = false
            try {
                val result = container.supervisionEngine.ensureTodayPlanScheduled(regenerate = regenerate)
                schedule = container.supervisionScheduleStore.schedule.first()
                if (result != null && result.date == date) {
                    plan = result
                } else if (!regenerate) {
                    plan = result
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                loadError = true
            } finally {
                isLoading = false
                generationJob = null
            }
        }
    }
}

@Composable
fun rememberTodayPlanController(container: AppContainer): TodayPlanController {
    val scope = rememberCoroutineScope()
    val controller = remember(container, scope) { TodayPlanController(container, scope) }
    LaunchedEffect(controller) {
        controller.onScreenEntered()
    }
    return controller
}
