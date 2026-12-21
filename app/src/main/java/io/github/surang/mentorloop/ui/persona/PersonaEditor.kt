package io.github.surang.mentorloop.ui.persona

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.domain.model.DEFAULT_SAFETY_BOUNDARIES
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.prompt.MentorPromptAssembler
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.time.LocalDateTime
import java.time.ZoneId

fun presetTagSuffix(origin: MentorPresetOrigin): String = origin.id.replace("_", "")

@StringRes
fun presetTitleRes(origin: MentorPresetOrigin): Int = when (origin) {
    MentorPresetOrigin.StrictCoach -> R.string.persona_strict_title
    MentorPresetOrigin.GentleSenior -> R.string.persona_gentle_title
    MentorPresetOrigin.HumorousBuddy -> R.string.persona_humorous_title
    MentorPresetOrigin.Custom -> R.string.persona_editor_unnamed
}

@StringRes
private fun presetMetaRes(origin: MentorPresetOrigin): Int = when (origin) {
    MentorPresetOrigin.StrictCoach -> R.string.persona_strict_meta
    MentorPresetOrigin.GentleSenior -> R.string.persona_gentle_meta
    MentorPresetOrigin.HumorousBuddy -> R.string.persona_humorous_meta
    MentorPresetOrigin.Custom -> R.string.persona_editor_origin_custom
}

@StringRes
private fun presetBodyRes(origin: MentorPresetOrigin): Int = when (origin) {
    MentorPresetOrigin.StrictCoach -> R.string.persona_strict_body
    MentorPresetOrigin.GentleSenior -> R.string.persona_gentle_body
    MentorPresetOrigin.HumorousBuddy -> R.string.persona_humorous_body
    MentorPresetOrigin.Custom -> R.string.persona_editor_blank
}

@StringRes
fun originLabelRes(origin: MentorPresetOrigin): Int = when (origin) {
    MentorPresetOrigin.StrictCoach -> R.string.persona_editor_origin_strict
    MentorPresetOrigin.GentleSenior -> R.string.persona_editor_origin_gentle
    MentorPresetOrigin.HumorousBuddy -> R.string.persona_editor_origin_humorous
    MentorPresetOrigin.Custom -> R.string.persona_editor_origin_custom
}

/**
 * Shared persona editing surface used by onboarding and Settings. It contains the built-in
 * preset picker, every structured field, the optional identity note, the advanced raw-prompt
 * override and safety boundaries, and a live assembled prompt preview.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MentorPersonaEditor(
    controller: PersonaController,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    showPreview: Boolean = true,
    showSaveButton: Boolean = false,
    now: LocalDateTime? = null,
    zone: ZoneId? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val profile = controller.profile

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.persona_editor_presets_label),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        MentorPresets.builtInOrigins.forEach { origin ->
            PersonaPresetCard(
                title = stringResource(presetTitleRes(origin)),
                meta = stringResource(presetMetaRes(origin)),
                body = stringResource(presetBodyRes(origin)),
                selected = profile.presetOrigin == origin,
                onClick = { controller.applyPreset(origin) },
                testTag = "$testTagPrefix-${presetTagSuffix(origin)}",
            )
            Spacer(Modifier.height(spacing.sm))
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            EditorialButton(
                text = stringResource(R.string.persona_editor_copy_preset),
                onClick = { controller.copySelectedPreset() },
                style = EditorialButtonStyle.Secondary,
                enabled = profile.presetOrigin != MentorPresetOrigin.Custom,
                testTag = "$testTagPrefix-copy-preset",
            )
            EditorialButton(
                text = stringResource(R.string.persona_editor_blank),
                onClick = { controller.applyBlank() },
                style = EditorialButtonStyle.Secondary,
                testTag = "$testTagPrefix-blank",
            )
        }
        controller.notice?.let { notice ->
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = noticeText(notice),
                style = MentorTextStyles.window,
                color = colors.inkMuted,
                modifier = Modifier.testTag("$testTagPrefix-notice"),
            )
        }

        Spacer(Modifier.height(spacing.lg))
        Hairline()
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.persona_editor_fields_label),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.md))

        EditorialTextField(
            value = profile.name,
            onValueChange = controller::updateName,
            label = stringResource(R.string.persona_editor_name_label),
            placeholder = stringResource(R.string.persona_editor_name_placeholder),
            testTag = "$testTagPrefix-name",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.relationship,
            onValueChange = controller::updateRelationship,
            label = stringResource(R.string.persona_editor_relationship_label),
            placeholder = stringResource(R.string.persona_editor_relationship_placeholder),
            testTag = "$testTagPrefix-relationship",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.personality,
            onValueChange = controller::updatePersonality,
            label = stringResource(R.string.persona_editor_personality_label),
            placeholder = stringResource(R.string.persona_editor_personality_placeholder),
            testTag = "$testTagPrefix-personality",
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.persona_editor_strictness_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            (1..5).forEach { value ->
                EditorialChip(
                    text = value.toString(),
                    selected = profile.strictness == value,
                    onClick = { controller.updateStrictness(value) },
                    testTag = "$testTagPrefix-strictness-$value",
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.persona_editor_strictness_value, profile.strictness),
            style = MentorTextStyles.window,
            color = colors.inkMuted,
            modifier = Modifier.testTag("$testTagPrefix-strictness-value"),
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.speakingStyle,
            onValueChange = controller::updateSpeakingStyle,
            label = stringResource(R.string.persona_editor_speaking_style_label),
            placeholder = stringResource(R.string.persona_editor_speaking_style_placeholder),
            singleLine = false,
            testTag = "$testTagPrefix-speaking-style",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.catchphrases,
            onValueChange = controller::updateCatchphrases,
            label = stringResource(R.string.persona_editor_catchphrases_label),
            placeholder = stringResource(R.string.persona_editor_catchphrases_placeholder),
            singleLine = false,
            testTag = "$testTagPrefix-catchphrases",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.bannedWords,
            onValueChange = controller::updateBannedWords,
            label = stringResource(R.string.persona_editor_banned_words_label),
            placeholder = stringResource(R.string.persona_editor_banned_words_placeholder),
            singleLine = false,
            testTag = "$testTagPrefix-banned-words",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.sampleMessages,
            onValueChange = controller::updateSampleMessages,
            label = stringResource(R.string.persona_editor_sample_messages_label),
            placeholder = stringResource(R.string.persona_editor_sample_messages_placeholder),
            singleLine = false,
            testTag = "$testTagPrefix-sample-messages",
        )
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = profile.identityNote,
            onValueChange = controller::updateIdentityNote,
            label = stringResource(R.string.persona_editor_identity_note_label),
            placeholder = stringResource(R.string.persona_editor_identity_note_placeholder),
            helper = stringResource(
                if (profile.identityNote.isBlank()) {
                    R.string.persona_editor_identity_note_helper
                } else {
                    R.string.persona_editor_identity_note_helper_filled
                },
            ),
            singleLine = false,
            testTag = "$testTagPrefix-identity-note",
        )

        Spacer(Modifier.height(spacing.lg))
        Hairline()
        Spacer(Modifier.height(spacing.lg))
        EditorialChip(
            text = stringResource(
                if (controller.advancedMode) {
                    R.string.persona_editor_advanced_on
                } else {
                    R.string.persona_editor_advanced_toggle
                },
            ),
            selected = controller.advancedMode,
            onClick = { controller.toggleAdvancedMode() },
            testTag = "$testTagPrefix-advanced-toggle",
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.persona_editor_advanced_hint),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
        )
        if (controller.advancedMode) {
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = profile.safetyBoundaries,
                onValueChange = controller::updateSafetyBoundaries,
                label = stringResource(R.string.persona_editor_safety_label),
                placeholder = stringResource(R.string.persona_editor_safety_placeholder),
                helper = stringResource(R.string.persona_editor_safety_helper),
                singleLine = false,
                testTag = "$testTagPrefix-safety-boundaries",
            )
            Spacer(Modifier.height(spacing.md))
            EditorialTextField(
                value = profile.rawPromptOverride,
                onValueChange = controller::updateRawPromptOverride,
                label = stringResource(R.string.persona_editor_raw_override_label),
                placeholder = stringResource(R.string.persona_editor_raw_override_placeholder),
                helper = stringResource(R.string.persona_editor_raw_override_helper),
                singleLine = false,
                testTag = "$testTagPrefix-raw-override",
            )
            Spacer(Modifier.height(spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        if (profile.hasRawPromptOverride) {
                            R.string.persona_editor_override_active
                        } else {
                            R.string.persona_editor_override_inactive
                        },
                    ),
                    style = MentorTextStyles.window,
                    color = if (profile.hasRawPromptOverride) colors.accent else colors.inkFaint,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("$testTagPrefix-override-state"),
                )
                Spacer(Modifier.width(spacing.sm))
                EditorialButton(
                    text = stringResource(R.string.persona_editor_clear_override),
                    onClick = controller::clearRawPromptOverride,
                    style = EditorialButtonStyle.Quiet,
                    enabled = profile.hasRawPromptOverride,
                    testTag = "$testTagPrefix-clear-override",
                )
            }
        }

        if (showPreview) {
            Spacer(Modifier.height(spacing.lg))
            Hairline()
            Spacer(Modifier.height(spacing.lg))
            Text(
                text = stringResource(R.string.persona_editor_preview_title),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    if (profile.hasRawPromptOverride) {
                        R.string.persona_editor_preview_source_override
                    } else {
                        R.string.persona_editor_preview_source_structured
                    },
                ),
                style = MentorTextStyles.eyebrow,
                color = if (profile.hasRawPromptOverride) colors.accent else colors.inkFaint,
                modifier = Modifier.testTag("$testTagPrefix-preview-source"),
            )
            Spacer(Modifier.height(spacing.sm))
            val sampleCount = MentorPromptAssembler.lineItems(profile.sampleMessages).size
            val safetyCount = MentorPromptAssembler.lineItems(profile.safetyBoundaries).size
            val safetyIsDefault =
                profile.safetyBoundaries.trim() == DEFAULT_SAFETY_BOUNDARIES.trim()
            val identitySummary = stringResource(
                when {
                    profile.hasRawPromptOverride && profile.identityNote.isNotBlank() ->
                        R.string.persona_editor_preview_identity_overridden

                    profile.identityNote.isNotBlank() ->
                        R.string.persona_editor_preview_identity_on

                    else -> R.string.persona_editor_preview_identity_off
                },
            )
            val summaryText = listOf(
                stringResource(R.string.persona_editor_preview_base),
                stringResource(
                    if (profile.hasRawPromptOverride) {
                        R.string.persona_editor_preview_summary_override
                    } else {
                        R.string.persona_editor_preview_summary_structured
                    },
                ),
                stringResource(R.string.persona_editor_preview_sample_count, sampleCount),
                identitySummary,
                stringResource(
                    R.string.persona_editor_preview_safety_count,
                    safetyCount,
                    stringResource(
                        if (safetyIsDefault) {
                            R.string.persona_editor_preview_safety_default
                        } else {
                            R.string.persona_editor_preview_safety_custom
                        },
                    ),
                ),
                stringResource(
                    if (profile.hasRawPromptOverride) {
                        R.string.persona_editor_preview_override_on
                    } else {
                        R.string.persona_editor_preview_override_off
                    },
                ),
            ).joinToString("\n")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MentorShapes.sm)
                    .background(colors.surfaceMuted)
                    .border(1.dp, colors.hairline, MentorShapes.sm)
                    .padding(spacing.md),
            ) {
                Text(
                    text = summaryText,
                    style = MentorTextStyles.window,
                    color = colors.inkMuted,
                    modifier = Modifier.testTag("$testTagPrefix-preview-summary"),
                )
                Spacer(Modifier.height(spacing.md))
                Hairline()
                Spacer(Modifier.height(spacing.md))
                Text(
                    text = MentorPromptAssembler.assemble(profile, now, zone),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink,
                    modifier = Modifier.testTag("$testTagPrefix-preview"),
                )
            }
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = stringResource(R.string.persona_editor_preview_footnote),
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkFaint,
            )
        }

        if (showSaveButton) {
            Spacer(Modifier.height(spacing.lg))
            EditorialButton(
                text = stringResource(R.string.persona_editor_save),
                onClick = { controller.save() },
                style = EditorialButtonStyle.Primary,
                testTag = "$testTagPrefix-save",
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = saveStatusText(controller.saveStatus),
                style = MentorTextStyles.window,
                color = when (controller.saveStatus) {
                    PersonaSaveStatus.Failed -> colors.accent
                    PersonaSaveStatus.Dirty -> colors.inkMuted
                    else -> colors.inkFaint
                },
                modifier = Modifier.testTag("$testTagPrefix-save-status"),
            )
        }
    }
}

@Composable
private fun noticeText(notice: PersonaNotice): String = when (notice) {
    is PersonaNotice.PresetApplied -> stringResource(
        R.string.persona_editor_applied_status,
        stringResource(presetTitleRes(notice.origin)),
    )

    is PersonaNotice.PresetCopied -> stringResource(
        R.string.persona_editor_copy_status,
        stringResource(presetTitleRes(notice.origin)),
    )

    PersonaNotice.BlankCreated -> stringResource(R.string.persona_editor_blank_status)
}

@Composable
private fun saveStatusText(status: PersonaSaveStatus): String = when (status) {
    PersonaSaveStatus.Loaded -> stringResource(R.string.persona_editor_save_status_loaded)
    PersonaSaveStatus.Dirty -> stringResource(R.string.persona_editor_save_status_dirty)
    PersonaSaveStatus.Saving -> stringResource(R.string.persona_editor_save_status_saving)
    PersonaSaveStatus.Saved -> stringResource(R.string.persona_editor_save_status_saved)
    PersonaSaveStatus.Failed -> stringResource(R.string.persona_editor_save_status_failed)
}

@Composable
private fun PersonaPresetCard(
    title: String,
    meta: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val shape = MentorShapes.md
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, if (selected) colors.accent else colors.hairline, shape)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(spacing.lg)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = meta,
                style = MentorTextStyles.window,
                color = if (selected) colors.accent else colors.inkFaint,
            )
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkMuted,
            )
        }
        Spacer(Modifier.width(spacing.md))
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(1.5.dp, if (selected) colors.accent else colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                )
            }
        }
    }
}
