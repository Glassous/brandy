package com.glassous.brandy.ui.components.markdown

internal enum class TableAlign { Start, Center, End }

internal data class MarkdownListItem(
    val checked: Boolean?,
    val blocks: List<MarkdownBlock>,
)

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val inlines: List<MarkdownInline>) : MarkdownBlock
    data class Paragraph(val inlines: List<MarkdownInline>) : MarkdownBlock
    data class CodeBlock(val code: String, val language: String) : MarkdownBlock
    data class MathBlock(val latex: String) : MarkdownBlock
    data class BlockQuote(val blocks: List<MarkdownBlock>) : MarkdownBlock
    data class BulletList(val items: List<MarkdownListItem>) : MarkdownBlock
    data class OrderedList(val start: Int, val items: List<MarkdownListItem>) : MarkdownBlock
    data class Table(
        val headers: List<List<MarkdownInline>>,
        val alignments: List<TableAlign>,
        val rows: List<List<List<MarkdownInline>>>,
    ) : MarkdownBlock
    data object HorizontalRule : MarkdownBlock
}

internal sealed interface MarkdownInline {
    data class Text(val value: String) : MarkdownInline
    data class Bold(val children: List<MarkdownInline>) : MarkdownInline
    data class Italic(val children: List<MarkdownInline>) : MarkdownInline
    data class Strikethrough(val children: List<MarkdownInline>) : MarkdownInline
    data class InlineCode(val code: String) : MarkdownInline
    data class InlineMath(val latex: String) : MarkdownInline
    data class Link(val label: List<MarkdownInline>, val url: String) : MarkdownInline
    data class Image(val alt: String, val url: String) : MarkdownInline
    data object LineBreak : MarkdownInline
}
