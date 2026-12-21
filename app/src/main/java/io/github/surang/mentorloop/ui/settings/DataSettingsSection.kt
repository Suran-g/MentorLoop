package io.github.surang.mentorloop.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.backup.ExportCodec
import io.github.surang.mentorloop.backup.ExportParseResult
import io.github.surang.mentorloop.backup.ParsedExport
import io.github.surang.mentorloop.platform.BackupFileError
import io.github.surang.mentorloop.platform.BackupFileEvent
import io.github.surang.mentorloop.ui.MentorLoopTestTags
import io.github.surang.mentorloop.ui.components.EditorialButton
import io.github.surang.mentorloop.ui.components.EditorialButtonStyle
import io.github.surang.mentorloop.ui.components.EditorialConfirmDialog
import io.github.surang.mentorloop.ui.components.EditorialDialogSurface
import io.github.surang.mentorloop.ui.components.EditorialNoticeDialog
import io.github.surang.mentorloop.ui.components.Hairline
import io.github.surang.mentorloop.ui.components.ListRow
import io.github.surang.mentorloop.ui.provider.labelRes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class DataActionStatus(
    val message: String,
    val isError: Boolean = false,
)

/**
 * Real Data/Backup settings section: SAF JSON export with plaintext warning, validated import
 * with incoming-data summary and explicit replace-all confirmation, and clear-all-data behind a
 * destructive confirmation. Cancellation and I/O errors stay in the section as non-crashing
 * status text/dialogs.
 */
@Composable
fun DataSettingsContent(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onDataReplaced: () -> Unit = {},
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var showExportWarning by remember { mutableStateOf(false) }
    var exportInProgress by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<DataActionStatus?>(null) }
    var importStatus by remember { mutableStateOf<DataActionStatus?>(null) }
    var clearStatus by remember { mutableStateOf<DataActionStatus?>(null) }
    var pendingImport by remember { mutableStateOf<ParsedExport?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var clearInProgress by remember { mutableStateOf(false) }

    LaunchedEffect(container) {
        container.backupFiles.events.collect { event ->
            when (event) {
                is BackupFileEvent.ExportSucceeded -> {
                    exportInProgress = false
                    exportStatus = DataActionStatus(
                        resources.getString(R.string.settings_export_success, event.fileName),
                    )
                }

                BackupFileEvent.ExportCancelled -> {
                    exportInProgress = false
                    exportStatus = DataActionStatus(
                        resources.getString(R.string.settings_export_cancelled),
                    )
                }

                is BackupFileEvent.ExportFailed -> {
                    exportInProgress = false
                    exportStatus = DataActionStatus(
                        resources.getString(R.string.settings_export_failed),
                        isError = true,
                    )
                }

                is BackupFileEvent.ImportSucceeded -> {
                    val result = withContext(Dispatchers.Default) {
                        ExportCodec.parse(event.content, event.fileName)
                    }
                    when (result) {
                        is ExportParseResult.Success -> {
                            importStatus = null
                            pendingImport = result.parsed
                        }

                        is ExportParseResult.Failure -> {
                            importStatus = null
                            importError = result.error.message
                        }
                    }
                }

                BackupFileEvent.ImportCancelled -> {
                    importStatus = DataActionStatus(
                        resources.getString(R.string.settings_import_cancelled),
                    )
                }

                is BackupFileEvent.ImportFailed -> {
                    val messageRes = when (event.error) {
                        BackupFileError.FileTooLarge -> R.string.settings_import_too_large
                        else -> R.string.settings_import_read_failed
                    }
                    importStatus = DataActionStatus(
                        resources.getString(messageRes),
                        isError = true,
                    )
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        ListRow(
            title = stringResource(R.string.settings_export_json),
            subtitle = stringResource(R.string.settings_export_json_subtitle),
            trailing = stringResource(R.string.settings_export_action),
            onClick = {
                if (!exportInProgress) {
                    showExportWarning = true
                }
            },
            showChevron = false,
            testTag = MentorLoopTestTags.SETTINGS_EXPORT_JSON,
        )
        exportStatus?.let { status ->
            DataStatusText(
                status = status,
                testTag = MentorLoopTestTags.SETTINGS_EXPORT_STATUS,
            )
        }
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_import_json),
            subtitle = stringResource(R.string.settings_import_json_subtitle),
            trailing = stringResource(R.string.settings_import_action),
            onClick = {
                importStatus = null
                container.backupFiles.openImportDocument()
            },
            showChevron = false,
            testTag = MentorLoopTestTags.SETTINGS_IMPORT_JSON,
        )
        importStatus?.let { status ->
            DataStatusText(
                status = status,
                testTag = MentorLoopTestTags.SETTINGS_IMPORT_STATUS,
            )
        }
        Hairline()
        ListRow(
            title = stringResource(R.string.settings_clear_data),
            subtitle = stringResource(R.string.settings_clear_data_subtitle),
            trailing = stringResource(R.string.settings_clear_action),
            titleColor = colors.accent,
            onClick = {
                if (!clearInProgress) {
                    clearStatus = null
                    showClearConfirm = true
                }
            },
            showChevron = false,
            testTag = MentorLoopTestTags.SETTINGS_CLEAR_DATA,
        )
        clearStatus?.let { status ->
            DataStatusText(
                status = status,
                testTag = MentorLoopTestTags.SETTINGS_CLEAR_STATUS,
            )
        }
        Hairline()
        Text(
            text = stringResource(R.string.settings_data_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkFaint,
            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.md),
        )
    }

    if (showExportWarning) {
        DataExportWarningDialog(
            onConfirm = {
                showExportWarning = false
                if (!exportInProgress) {
                    exportInProgress = true
                    exportStatus = DataActionStatus(
                        resources.getString(R.string.settings_export_in_progress),
                    )
                    scope.launch {
                        try {
                            val json = container.dataBackup.buildExportJson()
                            val timestamp = EXPORT_FILE_TIMESTAMP.format(
                                container.clock.localDateTime(),
                            )
                            val fileName = "mentorloop-backup-$timestamp.json"
                            container.backupFiles.createExportDocument(fileName, json)
                        } catch (error: CancellationException) {
                            exportInProgress = false
                            throw error
                        } catch (_: Exception) {
                            exportInProgress = false
                            exportStatus = DataActionStatus(
                                resources.getString(R.string.settings_export_failed),
                                isError = true,
                            )
                        }
                    }
                }
            },
            onDismiss = { showExportWarning = false },
        )
    }

    pendingImport?.let { parsed ->
        ImportSummaryDialog(
            parsed = parsed,
            onConfirm = {
                pendingImport = null
                scope.launch {
                    try {
                        container.dataBackup.replaceAll(parsed.data)
                        importStatus = DataActionStatus(
                            resources.getString(R.string.settings_import_done),
                        )
                        onDataReplaced()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        importStatus = null
                        importError = resources.getString(R.string.settings_import_apply_failed)
                    }
                }
            },
            onDismiss = { pendingImport = null },
        )
    }

    importError?.let { message ->
        EditorialNoticeDialog(
            title = stringResource(R.string.settings_import_error_title),
            body = message,
            onDismiss = { importError = null },
            modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_IMPORT_ERROR_DIALOG),
        )
    }

    if (showClearConfirm) {
        EditorialConfirmDialog(
            title = stringResource(R.string.settings_clear_confirm_title),
            body = stringResource(R.string.settings_clear_confirm_body),
            confirmLabel = stringResource(R.string.settings_clear_confirm_action),
            onConfirm = {
                showClearConfirm = false
                if (!clearInProgress) {
                    clearInProgress = true
                    clearStatus = DataActionStatus(
                        resources.getString(R.string.settings_clear_in_progress),
                    )
                    scope.launch {
                        try {
                            container.dataBackup.clearAll()
                            onDataReplaced()
                            clearStatus = DataActionStatus(
                                resources.getString(R.string.settings_clear_done),
                            )
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            clearStatus = DataActionStatus(
                                resources.getString(R.string.settings_clear_failed),
                                isError = true,
                            )
                        } finally {
                            clearInProgress = false
                        }
                    }
                }
            },
            onDismiss = { showClearConfirm = false },
            destructive = true,
            confirmTestTag = MentorLoopTestTags.SETTINGS_CLEAR_CONFIRM,
        )
    }
}

@Composable
private fun DataStatusText(
    status: DataActionStatus,
    testTag: String,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Text(
        text = status.message,
        style = MaterialTheme.typography.bodySmall,
        color = if (status.isError) colors.accent else colors.inkMuted,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
    )
}

@Composable
private fun DataExportWarningDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    EditorialDialogSurface(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_EXPORT_WARNING_DIALOG),
    ) {
        Text(
            text = stringResource(R.string.dialog_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.settings_export_notice_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.settings_export_notice_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = stringResource(R.string.settings_export_confirm_action),
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.SETTINGS_EXPORT_WARNING_CONFIRM,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Quiet,
        )
    }
}

@Composable
private fun ImportSummaryDialog(
    parsed: ParsedExport,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val summary = parsed.summary
    val data = parsed.data
    val exportedAtDisplay = remember(parsed.exportedAt) {
        runCatching {
            Instant.parse(parsed.exportedAt)
                .atZone(ZoneId.systemDefault())
                .format(SUMMARY_TIMESTAMP)
        }.getOrElse { parsed.exportedAt }
    }
    val summaryLabel = if (summary.hasConversationSummary) {
        stringResource(R.string.settings_import_summary_yes)
    } else {
        stringResource(R.string.settings_import_summary_no)
    }
    val providerLabel = stringResource(data.providerSettings.preset.labelRes())
    EditorialDialogSurface(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_DIALOG),
    ) {
        Text(
            text = stringResource(R.string.dialog_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = stringResource(R.string.settings_import_summary_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.md))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(MentorLoopTestTags.SETTINGS_IMPORT_SUMMARY_TEXT),
        ) {
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_source,
                    parsed.appVersion,
                    exportedAtDisplay,
                ),
            )
            parsed.fileName?.takeIf { it.isNotBlank() }?.let { fileName ->
                SummaryLine(stringResource(R.string.settings_import_summary_file, fileName))
            }
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_profile,
                    stringResource(R.string.settings_import_summary_present),
                ),
            )
            SummaryLine(stringResource(R.string.settings_import_summary_goals, summary.goals))
            SummaryLine(stringResource(R.string.settings_import_summary_todos, summary.todos))
            SummaryLine(stringResource(R.string.settings_import_summary_messages, summary.messages))
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_omitted_images,
                    summary.omittedImages,
                ),
            )
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_actions,
                    summary.pendingActions,
                ),
            )
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_plans,
                    summary.plans,
                    summary.checkins,
                ),
            )
            SummaryLine(
                stringResource(R.string.settings_import_summary_memory, summary.memoryFacts),
            )
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_conversation_summary,
                    summaryLabel,
                ),
            )
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_model,
                    providerLabel,
                    data.providerSettings.model.ifBlank { "—" },
                ),
            )
            SummaryLine(
                stringResource(
                    R.string.settings_import_summary_supervision,
                    data.supervisionSchedule.checkinsPerDay,
                    if (data.supervisionSchedule.paused) {
                        stringResource(R.string.settings_import_summary_paused)
                    } else {
                        ""
                    },
                ),
            )
        }
        Spacer(Modifier.height(spacing.md))
        Text(
            text = stringResource(R.string.settings_import_summary_warning),
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = stringResource(R.string.settings_import_confirm_action),
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            testTag = MentorLoopTestTags.SETTINGS_IMPORT_CONFIRM,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = stringResource(R.string.action_cancel),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Quiet,
        )
    }
}

@Composable
private fun SummaryLine(text: String) {
    val colors = MentorTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.inkMuted,
        modifier = Modifier.padding(vertical = 2.dp),
    )
}

private val EXPORT_FILE_TIMESTAMP: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

private val SUMMARY_TIMESTAMP: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
