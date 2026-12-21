package io.github.surang.mentorloop.ui.persona

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MentorProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

enum class PersonaSaveStatus {
    Loaded,
    Dirty,
    Saving,
    Saved,
    Failed,
}

sealed interface PersonaNotice {
    data class PresetApplied(val origin: MentorPresetOrigin) : PersonaNotice
    data class PresetCopied(val origin: MentorPresetOrigin) : PersonaNotice
    data object BlankCreated : PersonaNotice
}

/**
 * Edits the single active mentor profile. Structured fields, advanced mode, and the live
 * prompt preview all read from the same draft; [save] persists it through the container's
 * [io.github.surang.mentorloop.data.MentorProfileStore].
 */
@Stable
class PersonaController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {
    var profile by mutableStateOf(MentorPresets.strictCoach())
        private set

    var advancedMode by mutableStateOf(false)
        private set

    var saveStatus by mutableStateOf(PersonaSaveStatus.Loaded)
        private set

    var notice by mutableStateOf<PersonaNotice?>(null)
        private set

    private var hydrated = false
    private var hasLocalEdits = false
    private var saving = false
    private var lastObserved: MentorProfile? = null

    fun hydrate(saved: MentorProfile) {
        if (!hydrated) {
            hydrated = true
            lastObserved = saved
            if (!hasLocalEdits) {
                profile = saved
            }
            return
        }
        if (saved == lastObserved) return
        lastObserved = saved
        // Reflect external changes such as replace-all import or clear-all while preserving
        // unsaved local edits in progress.
        if (!hasLocalEdits && !saving && profile != saved) {
            profile = saved
            notice = null
            saveStatus = PersonaSaveStatus.Loaded
        }
    }

    fun updateName(value: String) = mutate { it.copy(name = value) }

    fun updateRelationship(value: String) = mutate { it.copy(relationship = value) }

    fun updatePersonality(value: String) = mutate { it.copy(personality = value) }

    fun updateStrictness(value: Int) = mutate { it.copy(strictness = value.coerceIn(1, 5)) }

    fun updateSpeakingStyle(value: String) = mutate { it.copy(speakingStyle = value) }

    fun updateCatchphrases(value: String) = mutate { it.copy(catchphrases = value) }

    fun updateBannedWords(value: String) = mutate { it.copy(bannedWords = value) }

    fun updateSampleMessages(value: String) = mutate { it.copy(sampleMessages = value) }

    fun updateIdentityNote(value: String) = mutate { it.copy(identityNote = value) }

    fun updateSafetyBoundaries(value: String) = mutate { it.copy(safetyBoundaries = value) }

    fun updateRawPromptOverride(value: String) = mutate { it.copy(rawPromptOverride = value) }

    fun clearRawPromptOverride() = mutate { it.copy(rawPromptOverride = "") }

    fun setAdvancedModeEnabled(enabled: Boolean) {
        advancedMode = enabled
    }

    fun toggleAdvancedMode() {
        advancedMode = !advancedMode
    }

    fun applyPreset(origin: MentorPresetOrigin) {
        if (origin == MentorPresetOrigin.Custom) {
            applyBlank()
            return
        }
        profile = MentorPresets.preset(origin).copy(updatedAt = profile.updatedAt)
        markDirty(notice = PersonaNotice.PresetApplied(origin))
    }

    fun copySelectedPreset() {
        val origin = profile.presetOrigin
        if (origin == MentorPresetOrigin.Custom) return
        profile = MentorPresets.preset(origin).copy(updatedAt = profile.updatedAt)
        markDirty(notice = PersonaNotice.PresetCopied(origin))
    }

    fun applyBlank() {
        profile = MentorPresets.blank().copy(updatedAt = profile.updatedAt)
        markDirty(notice = PersonaNotice.BlankCreated)
    }

    fun save(onSaved: (() -> Unit)? = null) {
        if (saving) return
        saving = true
        saveStatus = PersonaSaveStatus.Saving
        scope.launch {
            try {
                val toSave = profile.copy(updatedAt = container.clock.now().toEpochMilli())
                container.mentorProfileStore.save(toSave)
                profile = toSave
                hasLocalEdits = false
                saveStatus = PersonaSaveStatus.Saved
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                saveStatus = PersonaSaveStatus.Failed
            } finally {
                saving = false
            }
            onSaved?.invoke()
        }
    }

    private fun mutate(transform: (MentorProfile) -> MentorProfile) {
        profile = transform(profile)
        markDirty(notice = null)
    }

    private fun markDirty(notice: PersonaNotice?) {
        hasLocalEdits = true
        this.notice = notice
        if (saveStatus != PersonaSaveStatus.Failed) {
            saveStatus = PersonaSaveStatus.Dirty
        }
    }
}

@Composable
fun rememberPersonaController(container: AppContainer): PersonaController {
    val scope = rememberCoroutineScope()
    val controller = remember(container) { PersonaController(container, scope) }
    val saved by container.mentorProfileStore.profile.collectAsState(initial = null)
    androidx.compose.runtime.LaunchedEffect(saved) {
        saved?.let(controller::hydrate)
    }
    return controller
}
