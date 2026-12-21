package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.R
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorSpacing
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme

@Composable
fun EditorialDialogSurface(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MentorTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clip(MentorShapes.md)
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, MentorShapes.md)
                    .verticalScroll(rememberScrollState())
                    .padding(MentorSpacing.xl),
                content = content,
            )
        }
    }
}

@Composable
fun EditorialNoticeDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String = stringResource(R.string.action_got_it),
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    EditorialDialogSurface(onDismiss = onDismiss, modifier = modifier) {
        Text(
            text = stringResource(R.string.dialog_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        if (extraContent != null) {
            Spacer(Modifier.height(spacing.md))
            extraContent()
        }
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = confirmLabel,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun EditorialConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(R.string.action_cancel),
    destructive: Boolean = false,
    confirmTestTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    EditorialDialogSurface(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.dialog_eyebrow),
            style = MentorTextStyles.eyebrow,
            color = colors.accent,
        )
        Spacer(Modifier.height(spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Spacer(Modifier.height(spacing.md))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkMuted,
        )
        Spacer(Modifier.height(spacing.xl))
        EditorialButton(
            text = confirmLabel,
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            style = if (destructive) EditorialButtonStyle.Danger else EditorialButtonStyle.Primary,
            testTag = confirmTestTag,
        )
        Spacer(Modifier.height(spacing.sm))
        EditorialButton(
            text = dismissLabel,
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            style = EditorialButtonStyle.Quiet,
        )
    }
}
