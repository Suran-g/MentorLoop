package io.github.surang.mentorloop.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.domain.memory.MemoryContentValidation
import io.github.surang.mentorloop.domain.memory.MemoryFactRules
import io.github.surang.mentorloop.domain.model.MemoryCategory
import io.github.surang.mentorloop.domain.model.MemoryFact
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialChip
import io.github.surang.mentorloop.ui.components.EditorialConfirmDialog
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.EditorialTextField
import io.github.surang.mentorloop.ui.components.EmptyState
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Real memory management UI backed by [io.github.surang.mentorloop.data.MemoryFactStore].
 * Lists persisted facts, edits category/content, deletes individual facts, and clears all
 * memory behind a confirmation dialog without touching the conversation history.
 */
@Composable
fun MemorySettingsContent(
    container: AppContainer,
    modifier: Modifier = Modifier,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val facts by container.memoryFactStore.facts.collectAsState(initial = emptyList())
    var editingFact by remember { mutableStateOf<MemoryFact?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var actionFailed by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        if (facts.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.settings_memory_empty),
                body = stringResource(R.string.settings_memory_empty_body),
                testTag = MentorLoopTestTags.SETTINGS_MEMORY_EMPTY,
            )
        } else {
            facts.forEachIndexed { index, fact ->
                MemoryFactRow(
                    fact = fact,
                    onEdit = {
                        actionFailed = false
                        editingFact = fact
                    },
                    onDelete = {
                        actionFailed = false
                        scope.launch {
                            try {
                                container.memoryFactStore.delete(fact.id)
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                actionFailed = true
                            }
                        }
                    },
                )
                if (index < facts.lastIndex) Hairline()
            }
        }
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_clear_memory),
            subtitle = stringResource(R.string.settings_clear_memory_subtitle),
            trailing = stringResource(R.string.settings_clear_memory_action),
            onClick = {
                actionFailed = false
                showClearConfirm = true
            },
            showChevron = false,
            testTag = MentorLoopTestTags.SETTINGS_MEMORY_CLEAR,
        )
        if (actionFailed) {
            Hairline()
            Text(
                text = stringResource(R.string.settings_memory_action_failed),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier
                    .testTag(MentorLoopTestTags.SETTINGS_MEMORY_ERROR)
                    .padding(horizontal = spacing.lg, vertical = spacing.md),
            )
        }
        Hairline()
        Text(
            text = stringResource(R.string.settings_memory_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
        )
    }

    editingFact?.let { fact ->
        MemoryFactEditDialog(
            fact = fact,
            onDismiss = { editingFact = null },
            onSave = { category, rawContent ->
                when (val validation = MemoryFactRules.validateContent(rawContent)) {
                    is MemoryContentValidation.Invalid -> validation.message
                    is MemoryContentValidation.Valid -> {
                        val normalized = validation.normalized
                        val key = MemoryFactRules.contentKey(normalized)
                        val duplicate = facts.any { other ->
                            other.id != fact.id &&
                                other.category == category &&
                                MemoryFactRules.contentKey(
                                    MemoryFactRules.normalizeContent(other.content) ?: other.content,
                                ) == key
                        }
                        if (duplicate) {
                            resources.getString(R.string.settings_memory_editor_duplicate)
                        } else {
                            try {
                                container.memoryFactStore.update(
                                    fact.copy(
                                        category = category,
                                        content = normalized,
                                        updatedAt = container.clock.now().toEpochMilli(),
                                    ),
                                )
                                null
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                resources.getString(R.string.settings_memory_editor_save_failed)
                            }
                        }
                    }
                }
            },
        )
    }

    if (showClearConfirm) {
        EditorialConfirmDialog(
            title = stringResource(R.string.settings_clear_memory_confirm_title),
            body = stringResource(R.string.settings_clear_memory_confirm_body),
            confirmLabel = stringResource(R.string.settings_clear_memory_confirm_action),
            onConfirm = {
                showClearConfirm = false
                actionFailed = false
                scope.launch {
                    try {
                        container.memoryFactStore.clear()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        actionFailed = true
                    }
                }
            },
            onDismiss = { showClearConfirm = false },
            destructive = true,
            confirmTestTag = MentorLoopTestTags.SETTINGS_MEMORY_CLEAR_CONFIRM,
        )
    }
}

@Composable
private fun MemoryFactRow(
    fact: MemoryFact,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MentorLoopTestTags.settingsMemoryRowTag(fact.id))
            .padding(horizontal = spacing.lg, vertical = spacing.md),
    ) {
        Text(
            text = stringResource(fact.category.labelRes()),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = fact.content,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MentorShapes.sm)
                    .testTag(MentorLoopTestTags.settingsMemoryEditTag(fact.id))
                    .clickable(role = Role.Button, onClick = onEdit)
                    .padding(horizontal = spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.settings_memory_edit),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkMuted,
                )
            }
            Spacer(Modifier.width(spacing.xs))
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(MentorShapes.sm)
                    .testTag(MentorLoopTestTags.settingsMemoryDeleteTag(fact.id))
                    .clickable(role = Role.Button, onClick = onDelete)
                    .padding(horizontal = spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.settings_memory_delete),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryFactEditDialog(
    fact: MemoryFact,
    onDismiss: () -> Unit,
    onSave: suspend (MemoryCategory, String) -> String?,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var category by remember(fact.id) { mutableStateOf(fact.category) }
    var content by remember(fact.id) { mutableStateOf(fact.content) }
    var error by remember(fact.id) { mutableStateOf<String?>(null) }
    var saving by remember(fact.id) { mutableStateOf(false) }

    EditorialDialogSurface(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_DIALOG),
    ) {
        Text(
            text = stringResource(R.string.settings_memory_editor_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.settings_memory_editor_heading),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.lg))
        Text(
            text = stringResource(R.string.settings_memory_editor_category_label),
            style = MaterialTheme.typography.labelMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            MemoryCategory.entries.forEach { option ->
                EditorialChip(
                    text = stringResource(option.labelRes()),
                    selected = option == category,
                    onClick = {
                        category = option
                        error = null
                    },
                    testTag = MentorLoopTestTags.settingsMemoryCategoryTag(option),
                )
            }
        }
        Spacer(Modifier.height(spacing.md))
        EditorialTextField(
            value = content,
            onValueChange = {
                content = it
                error = null
            },
            label = stringResource(R.string.settings_memory_editor_content_label),
            placeholder = stringResource(R.string.settings_memory_editor_content_placeholder),
            helper = stringResource(
                R.string.settings_memory_editor_content_helper,
                MemoryFactRules.MAX_CONTENT_LENGTH,
            ),
            singleLine = false,
            enabled = !saving,
            testTag = MentorLoopTestTags.SETTINGS_MEMORY_EDIT_CONTENT,
        )
        error?.let { message ->
            Spacer(Modifier.height(spacing.md))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.accent,
                modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_MEMORY_EDIT_ERROR),
            )
        }
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = stringResource(R.string.settings_memory_editor_save),
            enabled = !saving,
            onClick = {
                saving = true
                error = null
                scope.launch {
                    val failedMessage = resources.getString(R.string.settings_memory_editor_save_failed)
                    val result = try {
                        onSave(category, content)
                    } catch (cancel: CancellationException) {
                        saving = false
                        throw cancel
                    } catch (_: Exception) {
                        failedMessage
                    }
                    saving = false
                    if (result == null) {
                        onDismiss()
                    } else {
                        error = result
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.SETTINGS_MEMORY_EDIT_SAVE,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
            style = EditorialButtonStyle.Quiet,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@StringRes
internal fun MemoryCategory.labelRes(): Int = when (this) {
    MemoryCategory.ExamDate -> R.string.memory_category_exam_date
    MemoryCategory.Subject -> R.string.memory_category_subject
    MemoryCategory.Weakness -> R.string.memory_category_weakness
    MemoryCategory.Preference -> R.string.memory_category_preference
    MemoryCategory.Commitment -> R.string.memory_category_commitment
    MemoryCategory.Other -> R.string.memory_category_other
}
