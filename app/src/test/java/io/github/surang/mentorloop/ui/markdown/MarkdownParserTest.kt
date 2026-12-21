package io.github.surang.mentorloop.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun parsesHeadingsParagraphsListsQuotesAndDividers() {
        val source = """
            # 今日建议

            先看 **条件概率**，再做题。

            - 例题 1
            - 例题 2

            1. 先复习
            2. 再练习

            > 卡住很正常

            ---

            最后一段
        """.trimIndent()

        val blocks = MarkdownParser.parse(source)

        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "今日建议"),
                MarkdownBlock.Paragraph("先看 **条件概率**，再做题。"),
                MarkdownBlock.BulletList(listOf("例题 1", "例题 2")),
                MarkdownBlock.NumberedList(listOf("先复习", "再练习")),
                MarkdownBlock.Quote("卡住很正常"),
                MarkdownBlock.Divider,
                MarkdownBlock.Paragraph("最后一段"),
            ),
            blocks,
        )
    }

    @Test
    fun parsesFencedCodeBlockWithLanguageAndUnclosedFence() {
        val closed = """
            看这段代码：

            ```kotlin
            fun main() {
                println("hi")
            }
            ```

            结束。
        """.trimIndent()
        val blocks = MarkdownParser.parse(closed)

        assertEquals(3, blocks.size)
        assertEquals(MarkdownBlock.Paragraph("看这段代码："), blocks[0])
        assertEquals(
            MarkdownBlock.CodeBlock(
                language = "kotlin",
                code = "fun main() {\n    println(\"hi\")\n}",
            ),
            blocks[1],
        )
        assertEquals(MarkdownBlock.Paragraph("结束。"), blocks[2])

        val streaming = MarkdownParser.parse("```python\nprint(1)\nprint(2)")
        assertEquals(
            listOf(MarkdownBlock.CodeBlock("python", "print(1)\nprint(2)")),
            streaming,
        )
    }

    @Test
    fun parsesInlineFormattingAndLinks() {
        val nodes = MarkdownInline.parse("先看 `code` 和 **重点** 以及 *斜体*，见 [文档](https://example.test/doc)。")

        assertEquals(
            listOf(
                InlineNode.Text("先看 "),
                InlineNode.Code("code"),
                InlineNode.Text(" 和 "),
                InlineNode.Bold(listOf(InlineNode.Text("重点"))),
                InlineNode.Text(" 以及 "),
                InlineNode.Italic(listOf(InlineNode.Text("斜体"))),
                InlineNode.Text("，见 "),
                InlineNode.Link("文档", "https://example.test/doc"),
                InlineNode.Text("。"),
            ),
            nodes,
        )
    }

    @Test
    fun handlesEscapesAndUnmatchedMarkersLiterally() {
        val nodes = MarkdownInline.parse("a \\*literal\\* and `unclosed and **open")

        val flat = nodes.joinToString("") { node ->
            when (node) {
                is InlineNode.Text -> node.text
                is InlineNode.Code -> node.text
                else -> node.toString()
            }
        }
        assertTrue(flat.contains("*literal*"))
        assertTrue(flat.contains("`unclosed"))
        assertTrue(flat.contains("**open"))
    }

    @Test
    fun emptySourceProducesNoBlocks() {
        assertEquals(emptyList<MarkdownBlock>(), MarkdownParser.parse(""))
        assertEquals(emptyList<MarkdownBlock>(), MarkdownParser.parse("   \n\n  "))
    }
}
