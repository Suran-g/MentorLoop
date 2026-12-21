package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.surang.mentorloop.ui.theme.MentorTheme

@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
    titleColor: Color = MentorTheme.colors.ink,
    testTag: String? = null,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val largeText = LocalDensity.current.fontScale > 1.3f
    val tagged = if (testTag != null) modifier.testTag(testTag) else modifier
    val interactiveModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
    }
    val baseModifier = tagged
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .then(interactiveModifier)
        .padding(horizontal = spacing.lg, vertical = spacing.md)
    if (largeText) {
        Column(modifier = baseModifier) {
            ListRowTitleAndSubtitle(
                title = title,
                subtitle = subtitle,
                titleColor = titleColor,
            )
            if (trailing != null || showChevron) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (trailing != null) {
                        Text(
                            text = trailing,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (showChevron) {
                        Spacer(Modifier.width(6.dp))
                        ListRowChevron()
                    }
                }
            }
        }
    } else {
        Row(
            modifier = baseModifier,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ListRowTitleAndSubtitle(
                    title = title,
                    subtitle = subtitle,
                    titleColor = titleColor,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(spacing.sm))
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron) {
                Spacer(Modifier.width(6.dp))
                ListRowChevron()
            }
        }
    }
}

@Composable
private fun ListRowTitleAndSubtitle(
    title: String,
    subtitle: String?,
    titleColor: Color,
) {
    val colors = MentorTheme.colors
    Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = titleColor,
    )
    if (subtitle != null) {
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun ListRowChevron() {
    Text(
        text = "→",
        style = MaterialTheme.typography.labelLarge,
        color = MentorTheme.colors.accent,
        modifier = Modifier.clearAndSetSemantics { },
    )
}
