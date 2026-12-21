package io.github.surang.mentorloop.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.surang.mentorloop.ui.markdown.InlineNode
import io.github.surang.mentorloop.ui.markdown.MarkdownBlock
import io.github.surang.mentorloop.ui.markdown.MarkdownInline
import io.github.surang.mentorloop.ui.markdown.MarkdownParser
import io.github.surang.mentorloop.ui.theme.MentorColors
import io.github.surang.mentorloop.ui.theme.MentorShapes
import io.github.surang.mentorloop.ui.theme.MentorTextStyles
import io.github.surang.mentorloop.ui.theme.MentorTheme
import java.util.Locale

@Composable
fun MarkdownContent(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = MentorTheme.colors.ink,
) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    val blocks = remember(text) { MarkdownParser.parse(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val inline = rememberInline(block.text, colors)
                    Text(
                        text = inline,
                        style = when (block.level) {
                            1, 2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        },
                        color = textColor,
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    val inline = rememberInline(block.text, colors)
                    Text(
                        text = inline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor,
                    )
                }

                is MarkdownBlock.CodeBlock -> CodeBlockView(block)
                is MarkdownBlock.BulletList -> Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    block.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.accent,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = rememberInline(item, colors),
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.NumberedList -> Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    block.items.forEachIndexed { itemIndex, item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "${itemIndex + 1}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkMuted,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = rememberInline(item, colors),
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MarkdownBlock.Quote -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(colors.accent.copy(alpha = 0.55f)),
                    )
                    Spacer(Modifier.width(spacing.sm))
                    Text(
                        text = rememberInline(block.text, colors),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkMuted,
                        modifier = Modifier.weight(1f),
                    )
                }

                MarkdownBlock.Divider -> Hairline()
            }
        }
    }
}

@Composable
private fun CodeBlockView(block: MarkdownBlock.CodeBlock) {
    val colors = MentorTheme.colors
    val spacing = MentorTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MentorShapes.sm)
            .background(colors.surfaceMuted)
            .border(1.dp, colors.hairline, MentorShapes.sm)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
    ) {
        if (!block.language.isNullOrBlank()) {
            Text(
                text = block.language.uppercase(Locale.ROOT),
                style = MentorTextStyles.eyebrow,
                color = colors.inkFaint,
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(
            text = block.code,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                lineHeight = 18.sp,
            ),
            color = colors.ink,
            softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun rememberInline(text: String, colors: MentorColors): AnnotatedString {
    val nodes = remember(text) { MarkdownInline.parse(text) }
    return remember(nodes, colors) { buildInlineAnnotated(nodes, colors) }
}

private fun buildInlineAnnotated(
    nodes: List<InlineNode>,
    colors: MentorColors,
): AnnotatedString = buildAnnotatedString {
    appendInlineNodes(nodes, colors)
}

private fun AnnotatedString.Builder.appendInlineNodes(
    nodes: List<InlineNode>,
    colors: MentorColors,
) {
    nodes.forEach { node ->
        when (node) {
            is InlineNode.Text -> append(node.text)
            is InlineNode.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                appendInlineNodes(node.children, colors)
                pop()
            }

            is InlineNode.Italic -> {
                pushStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                appendInlineNodes(node.children, colors)
                pop()
            }

            is InlineNode.Code -> {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = colors.surfaceMuted,
                        color = colors.accent,
                    ),
                ) {
                    append(node.text)
                }
            }

            is InlineNode.Link -> {
                pushStringAnnotation(tag = "URL", annotation = node.url)
                withStyle(
                    SpanStyle(
                        color = colors.accent,
                        textDecoration = TextDecoration.Underline,
                    ),
                ) {
                    append(node.text)
                }
                pop()
            }
        }
    }
}
