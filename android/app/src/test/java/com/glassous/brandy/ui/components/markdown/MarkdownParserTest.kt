package com.glassous.brandy.ui.components.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun detectsPlainChatMessagesVsMarkdownOrMath() {
        assertFalse(looksLikeMarkdownOrMath("你好，明天见！"))
        assertFalse(looksLikeMarkdownOrMath("价格是 \$100 和 \$200"))
        assertFalse(looksLikeMarkdownOrMath("2 * 3 = 6"))
        assertTrue(looksLikeMarkdownOrMath("# 标题"))
        assertTrue(looksLikeMarkdownOrMath("这是 **粗体**"))
        assertTrue(looksLikeMarkdownOrMath("行内公式 \$E = mc^2\$ 很有用"))
        assertTrue(looksLikeMarkdownOrMath("```kotlin\nval a = 1\n```"))
        assertTrue(looksLikeMarkdownOrMath("A | B\n--- | ---\n1 | 2"))
        assertTrue(looksLikeMarkdownOrMath("- [x] 已完成"))
    }

    @Test
    fun parsesHeadingsCodeMathTableQuoteAndLists() {
        val sample = """
            # 一级标题
            
            普通段落包含 **粗体**、*斜体*、~~删除线~~、`code` 和 [Brandy](https://example.com)。
            
            ```kotlin
            fun greet() = println("hi")
            ```
            
            $$
            \int_0^\infty e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}
            $$
            
            | 名称 | 分数 | 备注 |
            | :--- | :---: | ---: |
            | Alice | 100 | `ok\|fine` |
            | Bob | 95 | 良好 |
            
            > 引用第一行
            > > 嵌套引用
            
            - [x] 完成解析器
            - [ ] 添加样式
            
            1. 第一项
            2. 第二项
            
            ---
        """.trimIndent()

        val blocks = parseMarkdown(sample)
        assertEquals(9, blocks.size)

        val heading = blocks[0] as MarkdownBlock.Heading
        assertEquals(1, heading.level)

        val para = blocks[1] as MarkdownBlock.Paragraph
        assertTrue(para.inlines.any { it is MarkdownInline.Bold })
        assertTrue(para.inlines.any { it is MarkdownInline.Italic })
        assertTrue(para.inlines.any { it is MarkdownInline.Strikethrough })
        assertTrue(para.inlines.any { it is MarkdownInline.InlineCode && it.code == "code" })
        assertTrue(para.inlines.any { it is MarkdownInline.Link && it.url == "https://example.com" })

        val code = blocks[2] as MarkdownBlock.CodeBlock
        assertEquals("kotlin", code.language)
        assertEquals("fun greet() = println(\"hi\")", code.code)

        val math = blocks[3] as MarkdownBlock.MathBlock
        assertTrue(math.latex.contains("""\frac{\sqrt{\pi}}{2}"""))

        val table = blocks[4] as MarkdownBlock.Table
        assertEquals(listOf(TableAlign.Start, TableAlign.Center, TableAlign.End), table.alignments)
        assertEquals(3, table.headers.size)
        assertEquals(2, table.rows.size)
        val firstRowRemark = table.rows[0][2].single() as MarkdownInline.InlineCode
        assertEquals("ok|fine", firstRowRemark.code)

        val quote = blocks[5] as MarkdownBlock.BlockQuote
        assertTrue(quote.blocks.any { it is MarkdownBlock.BlockQuote })

        val taskList = blocks[6] as MarkdownBlock.BulletList
        assertEquals(listOf(true, false), taskList.items.map { it.checked })

        val ordered = blocks[7] as MarkdownBlock.OrderedList
        assertEquals(1, ordered.start)
        assertEquals(2, ordered.items.size)

        assertTrue(blocks[8] is MarkdownBlock.HorizontalRule)
    }

    @Test
    fun parsesUnclosedCodeFenceAndBracketMath() {
        val blocks = parseMarkdown("```python\nprint(1)\n\n\\[\nx^2 + y^2 = z^2\n\\]")
        assertEquals(1, blocks.size)
        val code = blocks[0] as MarkdownBlock.CodeBlock
        assertEquals("python", code.language)
        assertTrue(code.code.contains("print(1)"))

        val mathBlocks = parseMarkdown("""\[x^2 + y^2 = z^2\]""")
        assertEquals(1, mathBlocks.size)
        val math = mathBlocks[0] as MarkdownBlock.MathBlock
        assertEquals("x^2 + y^2 = z^2", math.latex)
    }

    @Test
    fun parsesLatexStructuresWithoutError() {
        val fracAst = parseLatex("""\frac{\sqrt[3]{x} + \alpha}{\beta_i^2}""")
        assertTrue(fracAst.isStructural())
        assertTrue(fracAst is MathNode.Frac)

        val matrixAst = parseLatex("""\begin{pmatrix} a & b \\ c & d \end{pmatrix}""") as MathNode.Matrix
        assertEquals("pmatrix", matrixAst.env)
        assertEquals(2, matrixAst.rows.size)
        assertEquals(2, matrixAst.rows[0].size)

        val simpleAst = parseLatex("""x^2 + 1""")
        assertFalse(simpleAst.isStructural())
    }
}
