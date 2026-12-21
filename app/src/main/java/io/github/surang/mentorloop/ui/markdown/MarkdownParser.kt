package io.github.surang.mentorloop.ui.markdown

sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock

    data class Heading(val level: Int, val text: String) : MarkdownBlock

    data class CodeBlock(val language: String?, val code: String) : MarkdownBlock

    data class BulletList(val items: List<String>) : MarkdownBlock

    data class NumberedList(val items: List<String>) : MarkdownBlock

    data class Quote(val text: String) : MarkdownBlock

    data object Divider : MarkdownBlock
}

sealed interface InlineNode {
    data class Text(val text: String) : InlineNode

    data class Bold(val children: List<InlineNode>) : InlineNode

    data class Italic(val children: List<InlineNode>) : InlineNode

    data class Code(val text: String) : InlineNode

    data class Link(val text: String, val url: String) : InlineNode
}

/**
 * Lightweight markdown parser covering the constructs learners actually see in mentor replies:
 * headings, paragraphs, bullet/numbered lists, quotes, dividers, fenced code blocks, inline code,
 * emphasis, and links. Unclosed fences are treated as code until the end of the message so
 * streaming replies stay readable while the model is still typing.
 */
object MarkdownParser {
    private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
    private val BULLET = Regex("^\\s*[-*+]\\s+(.*)$")
    private val NUMBERED = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")

    fun parse(source: String): List<MarkdownBlock> {
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        val paragraphLines = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphLines.isNotEmpty()) {
                val text = paragraphLines.joinToString("\n").trim()
                if (text.isNotEmpty()) {
                    blocks += MarkdownBlock.Paragraph(text)
                }
                paragraphLines.clear()
            }
        }

        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()

            if (trimmed.startsWith("```")) {
                flushParagraph()
                val language = trimmed.removePrefix("```").trim().ifBlank { null }
                val codeLines = mutableListOf<String>()
                index += 1
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    codeLines += lines[index]
                    index += 1
                }
                if (index < lines.size && lines[index].trim().startsWith("```")) {
                    index += 1
                }
                blocks += MarkdownBlock.CodeBlock(
                    language = language,
                    code = codeLines.joinToString("\n").trimEnd('\n'),
                )
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                index += 1
                continue
            }

            val heading = HEADING.matchEntire(trimmed)
            if (heading != null) {
                flushParagraph()
                blocks += MarkdownBlock.Heading(
                    level = heading.groupValues[1].length,
                    text = heading.groupValues[2].trim(),
                )
                index += 1
                continue
            }

            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                flushParagraph()
                blocks += MarkdownBlock.Divider
                index += 1
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                val quoteLines = mutableListOf<String>()
                while (index < lines.size && lines[index].trim().startsWith(">")) {
                    quoteLines += lines[index].trim().removePrefix(">").removePrefix(" ").trimEnd()
                    index += 1
                }
                blocks += MarkdownBlock.Quote(quoteLines.joinToString("\n").trim())
                continue
            }

            val bulletMatch = BULLET.matchEntire(line)
            val numberedMatch = NUMBERED.matchEntire(line)
            if (bulletMatch != null || numberedMatch != null) {
                flushParagraph()
                val ordered = numberedMatch != null
                val items = mutableListOf<String>()
                while (index < lines.size) {
                    val current = lines[index]
                    val bullet = BULLET.matchEntire(current)
                    val numbered = NUMBERED.matchEntire(current)
                    if (ordered && numbered != null) {
                        items += numbered.groupValues[2].trim()
                        index += 1
                    } else if (!ordered && bullet != null) {
                        items += bullet.groupValues[1].trim()
                        index += 1
                    } else {
                        break
                    }
                }
                if (items.isNotEmpty()) {
                    blocks += if (ordered) {
                        MarkdownBlock.NumberedList(items)
                    } else {
                        MarkdownBlock.BulletList(items)
                    }
                }
                continue
            }

            paragraphLines += line.trimEnd()
            index += 1
        }
        flushParagraph()
        return blocks
    }
}

object MarkdownInline {
    fun parse(text: String): List<InlineNode> {
        val nodes = mutableListOf<InlineNode>()
        val textBuffer = StringBuilder()

        fun flushText() {
            if (textBuffer.isNotEmpty()) {
                nodes += InlineNode.Text(textBuffer.toString())
                textBuffer.clear()
            }
        }

        var index = 0
        while (index < text.length) {
            val character = text[index]
            when {
                character == '\\' && index + 1 < text.length -> {
                    textBuffer.append(text[index + 1])
                    index += 2
                }

                character == '`' -> {
                    val closing = text.indexOf('`', index + 1)
                    if (closing > index + 1) {
                        flushText()
                        nodes += InlineNode.Code(text.substring(index + 1, closing))
                        index = closing + 1
                    } else {
                        textBuffer.append(character)
                        index += 1
                    }
                }

                text.startsWith("**", index) || text.startsWith("__", index) -> {
                    val delimiter = text.substring(index, index + 2)
                    val closing = text.indexOf(delimiter, index + 2)
                    if (closing > index + 2) {
                        flushText()
                        nodes += InlineNode.Bold(parse(text.substring(index + 2, closing)))
                        index = closing + 2
                    } else {
                        textBuffer.append(delimiter)
                        index += 2
                    }
                }

                character == '*' || character == '_' -> {
                    val closing = findSingleEmphasisClose(text, index + 1, character)
                    if (closing > index + 1) {
                        flushText()
                        nodes += InlineNode.Italic(parse(text.substring(index + 1, closing)))
                        index = closing + 1
                    } else {
                        textBuffer.append(character)
                        index += 1
                    }
                }

                character == '[' -> {
                    val labelEnd = text.indexOf("](", index + 1)
                    val urlEnd = if (labelEnd >= 0) text.indexOf(')', labelEnd + 2) else -1
                    if (labelEnd > index + 1 && urlEnd > labelEnd + 2) {
                        flushText()
                        nodes += InlineNode.Link(
                            text = text.substring(index + 1, labelEnd),
                            url = text.substring(labelEnd + 2, urlEnd),
                        )
                        index = urlEnd + 1
                    } else {
                        textBuffer.append(character)
                        index += 1
                    }
                }

                else -> {
                    textBuffer.append(character)
                    index += 1
                }
            }
        }
        flushText()
        return nodes
    }

    private fun findSingleEmphasisClose(text: String, start: Int, delimiter: Char): Int {
        if (start >= text.length || text[start].isWhitespace()) return -1
        var index = start
        while (index < text.length) {
            if (text[index] == delimiter) {
                val isDouble = index + 1 < text.length && text[index + 1] == delimiter
                val isEscaped = index > 0 && text[index - 1] == '\\'
                if (!isDouble && !isEscaped) {
                    if (index > start && text[index - 1].isWhitespace()) return -1
                    return index
                }
            }
            index += 1
        }
        return -1
    }
}
