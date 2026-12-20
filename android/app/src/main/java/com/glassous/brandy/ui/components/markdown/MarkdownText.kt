package com.glassous.brandy.ui.components.markdown

import android.content.ClipData
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.glassous.brandy.ui.icons.BrandyIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onSurface,
    compact: Boolean = false,
) {
    val blocks = remember(text) { parseMarkdown(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
    ) {
        blocks.forEach { block ->
            MarkdownBlockView(
                block = block,
                textStyle = textStyle,
                color = color,
                compact = compact,
                depth = 0,
            )
        }
    }
}

@Composable
private fun MarkdownBlockView(
    block: MarkdownBlock,
    textStyle: TextStyle,
    color: Color,
    compact: Boolean,
    depth: Int,
) {
    val colors = MaterialTheme.colorScheme
    when (block) {
        is MarkdownBlock.Heading -> {
            val scale = if (compact) {
                when (block.level) {
                    1 -> 1.28f
                    2 -> 1.18f
                    3 -> 1.10f
                    else -> 1.03f
                }
            } else {
                when (block.level) {
                    1 -> 1.65f
                    2 -> 1.40f
                    3 -> 1.22f
                    4 -> 1.10f
                    else -> 1.02f
                }
            }
            val baseSize = if (textStyle.fontSize.isSpecified) textStyle.fontSize else 15.sp
            val baseLine = if (textStyle.lineHeight.isSpecified) textStyle.lineHeight else baseSize * 1.4f
            val headingStyle = textStyle.copy(
                fontSize = baseSize * scale,
                fontWeight = FontWeight.Bold,
                lineHeight = baseLine * scale.coerceAtMost(1.45f),
            )
            Column(modifier = Modifier.fillMaxWidth().padding(top = if (compact) 2.dp else 6.dp)) {
                MarkdownInlineText(block.inlines, headingStyle, color)
                if (!compact && block.level <= 2) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
        is MarkdownBlock.Paragraph -> {
            val onlyImage = block.inlines.singleOrNull() as? MarkdownInline.Image
            if (onlyImage != null) {
                MarkdownImageView(onlyImage, compact)
            } else {
                MarkdownInlineText(block.inlines, textStyle, color)
            }
        }
        is MarkdownBlock.CodeBlock -> MarkdownCodeBlock(
            code = block.code,
            language = block.language,
            compact = compact,
        )
        is MarkdownBlock.MathBlock -> MarkdownMathBlock(
            latex = block.latex,
            color = color,
            compact = compact,
        )
        is MarkdownBlock.BlockQuote -> {
            val barColor = colors.primary
            val bgColor = colors.surface.copy(alpha = if (compact) 0.42f else 0.72f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .drawBehind {
                        drawLine(
                            color = barColor,
                            start = Offset(1.5.dp.toPx(), 6.dp.toPx()),
                            end = Offset(1.5.dp.toPx(), size.height - 6.dp.toPx()),
                            strokeWidth = 3.dp.toPx(),
                        )
                    }
                    .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            ) {
                block.blocks.forEach { inner ->
                    MarkdownBlockView(
                        block = inner,
                        textStyle = textStyle,
                        color = color.copy(alpha = 0.86f),
                        compact = compact,
                        depth = depth + 1,
                    )
                }
            }
        }
        is MarkdownBlock.BulletList -> {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
                block.items.forEach { item ->
                    ListItemRow(
                        marker = if (item.checked != null) null else when (depth % 3) {
                            0 -> "•"
                            1 -> "◦"
                            else -> "▪"
                        },
                        checked = item.checked,
                        item = item,
                        textStyle = textStyle,
                        color = color,
                        compact = compact,
                        depth = depth + 1,
                    )
                }
            }
        }
        is MarkdownBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
                block.items.forEachIndexed { index, item ->
                    ListItemRow(
                        marker = "${block.start + index}.",
                        checked = item.checked,
                        item = item,
                        textStyle = textStyle,
                        color = color,
                        compact = compact,
                        depth = depth + 1,
                    )
                }
            }
        }
        is MarkdownBlock.Table -> MarkdownTableView(
            table = block,
            textStyle = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = color,
        )
        MarkdownBlock.HorizontalRule -> HorizontalDivider(
            modifier = Modifier.padding(vertical = if (compact) 4.dp else 8.dp),
            color = colors.outlineVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun ListItemRow(
    marker: String?,
    checked: Boolean?,
    item: MarkdownListItem,
    textStyle: TextStyle,
    color: Color,
    compact: Boolean,
    depth: Int,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .width(if (marker != null && marker.length > 2) 26.dp else 20.dp)
                .padding(top = if (checked != null) 3.dp else 0.dp),
            contentAlignment = if (checked != null) Alignment.TopCenter else Alignment.TopStart,
        ) {
            when {
                checked == true -> Box(
                    Modifier
                        .size(16.dp)
                        .background(colors.primary, RoundedCornerShape(4.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(BrandyIcons.Check, contentDescription = "已完成", tint = colors.onPrimary, modifier = Modifier.size(12.dp))
                }
                checked == false -> Box(
                    Modifier
                        .size(16.dp)
                        .border(1.5.dp, colors.outline, RoundedCornerShape(4.dp)),
                )
                else -> Text(
                    text = marker.orEmpty(),
                    style = textStyle,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp),
        ) {
            item.blocks.forEach { child ->
                MarkdownBlockView(child, textStyle, color, compact, depth)
            }
        }
    }
}

@Composable
internal fun MarkdownCodeBlock(
    code: String,
    language: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val containerColor = if (isDark) Color(0xFF1A1C23) else Color(0xFFF3F4F8)
    val headerColor = if (isDark) Color(0xFF232630) else Color(0xFFE9ECF2)
    val borderColor = colors.outlineVariant.copy(alpha = if (isDark) 0.35f else 0.55f)
    val highlighted = remember(code, language, isDark) { highlightCode(code, language, isDark) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .border(0.5.dp, borderColor, RoundedCornerShape(14.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerColor)
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language.ifBlank { "code" }.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = colors.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(ClipData.newPlainText(language.ifBlank { "代码" }, code)),
                            )
                            copied = true
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AnimatedContent(copied, label = "codeCopyState") { done ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (done) BrandyIcons.Check else BrandyIcons.Copy,
                            contentDescription = if (done) "已复制" else "复制代码",
                            modifier = Modifier.size(14.dp),
                            tint = if (done) colors.primary else colors.onSurfaceVariant,
                        )
                        Text(
                            text = if (done) "已复制" else "复制",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (done) colors.primary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        SelectionContainer {
            Text(
                text = highlighted,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = if (compact) 12.5.sp else 13.5.sp,
                    lineHeight = if (compact) 18.sp else 20.sp,
                ),
            )
        }
    }
}

@Composable
private fun MarkdownMathBlock(
    latex: String,
    color: Color,
    compact: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface.copy(alpha = if (compact) 0.52f else if (isDark) 0.45f else 0.78f))
            .border(0.5.dp, colors.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("LaTeX 公式", latex)))
                    copied = true
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = if (compact) 12.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            MathExpression(
                latex = latex,
                color = color,
                fontSize = if (compact) 16.sp else 18.sp,
                displayMode = true,
            )
        }
        if (copied) {
            Text(
                text = "已复制 LaTeX",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

private class MeasuredTableGrid {
    var colWidths: IntArray = IntArray(0)
    var rowHeights: IntArray = IntArray(0)
}

@Composable
private fun MarkdownTableView(
    table: MarkdownBlock.Table,
    textStyle: TextStyle,
    color: Color,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val borderColor = colors.outlineVariant.copy(alpha = if (isDark) 0.42f else 0.6f)
    val headerBg = colors.surfaceContainerHigh.copy(alpha = 0.9f)
    val zebraBg = colors.onSurface.copy(alpha = 0.04f)
    val colCount = table.headers.size
    val allRows = remember(table) { listOf(table.headers) + table.rows }
    val grid = remember(allRows) { MeasuredTableGrid() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(0.75.dp, borderColor, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState()),
    ) {
        Layout(
            modifier = Modifier.drawBehind {
                val cw = grid.colWidths
                val rh = grid.rowHeights
                if (cw.isEmpty() || rh.isEmpty()) return@drawBehind
                val totalW = size.width
                var y = 0f
                for (r in rh.indices) {
                    val h = rh[r].toFloat()
                    when {
                        r == 0 -> drawRect(headerBg, Offset(0f, y), androidx.compose.ui.geometry.Size(totalW, h))
                        r % 2 == 0 -> drawRect(zebraBg, Offset(0f, y), androidx.compose.ui.geometry.Size(totalW, h))
                    }
                    if (r > 0) {
                        drawLine(borderColor, Offset(0f, y), Offset(totalW, y), 0.75.dp.toPx())
                    }
                    y += h
                }
                var x = 0f
                for (c in cw.indices) {
                    if (c > 0) {
                        drawLine(borderColor.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, size.height), 0.5.dp.toPx())
                    }
                    x += cw[c].toFloat()
                }
            },
            content = {
                allRows.forEachIndexed { rowIndex, row ->
                    val isHeader = rowIndex == 0
                    row.forEachIndexed { colIndex, cellInlines ->
                        val align = table.alignments.getOrNull(colIndex) ?: TableAlign.Start
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            MarkdownInlineText(
                                inlines = cellInlines,
                                textStyle = textStyle.copy(
                                    fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                    textAlign = when (align) {
                                        TableAlign.Start -> TextAlign.Start
                                        TableAlign.Center -> TextAlign.Center
                                        TableAlign.End -> TextAlign.End
                                    },
                                ),
                                color = color,
                            )
                        }
                    }
                }
            },
        ) { measurables, _ ->
            if (colCount == 0 || allRows.isEmpty()) return@Layout layout(0, 0) {}
            val rowCount = allRows.size
            val colWidths = IntArray(colCount)
            val maxCellWidth = 260.dp.roundToPx()
            val loose = Constraints(minWidth = 0, maxWidth = maxCellWidth, minHeight = 0, maxHeight = Constraints.Infinity)

            val placeables = Array(rowCount) { r ->
                Array(colCount) { c ->
                    val p = measurables[r * colCount + c].measure(loose)
                    colWidths[c] = maxOf(colWidths[c], p.width)
                    p
                }
            }
            val rowHeights = IntArray(rowCount) { r ->
                placeables[r].maxOf { it.height }
            }
            grid.colWidths = colWidths
            grid.rowHeights = rowHeights
            layout(colWidths.sum(), rowHeights.sum()) {
                var y = 0
                for (r in 0 until rowCount) {
                    var x = 0
                    for (c in 0 until colCount) {
                        val p = placeables[r][c]
                        val align = table.alignments.getOrNull(c) ?: TableAlign.Start
                        val dx = when (align) {
                            TableAlign.Start -> 0
                            TableAlign.Center -> (colWidths[c] - p.width) / 2
                            TableAlign.End -> colWidths[c] - p.width
                        }
                        val dy = (rowHeights[r] - p.height) / 2
                        p.placeRelative(x + dx, y + dy)
                        x += colWidths[c]
                    }
                    y += rowHeights[r]
                }
            }
        }
    }
}

@Composable
private fun MarkdownImageView(image: MarkdownInline.Image, compact: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = image.url,
            contentDescription = image.alt,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = if (compact) 220.dp else 360.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        if (image.alt.isNotBlank()) {
            Text(
                text = image.alt,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MarkdownInlineText(
    inlines: List<MarkdownInline>,
    textStyle: TextStyle,
    color: Color,
) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val inlineCodeBg = colors.surfaceContainerHighest.copy(alpha = 0.72f)
    val linkColor = colors.primary
    val fontSize = if (textStyle.fontSize.isSpecified) textStyle.fontSize else 15.sp

    val inlineContentMap = remember(inlines, color, fontSize) {
        mutableMapOf<String, InlineTextContent>().also { map ->
            collectStructuralInlineMath(inlines) { id, latex ->
                val ast = parseLatex(latex)
                val (emWidth, emHeight) = estimateMathEmSize(ast)
                map[id] = InlineTextContent(
                    placeholder = Placeholder(
                        width = fontSize * emWidth.coerceIn(1.2f, 16f),
                        height = fontSize * emHeight.coerceIn(1.4f, 4.2f),
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                    ),
                ) {
                    Box(Modifier.horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                        MathExpression(latex, color, fontSize * 0.92f, displayMode = false)
                    }
                }
            }
        }
    }

    val annotated = remember(inlines, color, inlineCodeBg, linkColor, inlineContentMap) {
        var mathCounter = 0
        buildAnnotatedString {
            fun appendNodes(nodes: List<MarkdownInline>) {
                nodes.forEach { node ->
                    when (node) {
                        is MarkdownInline.Text -> append(node.value)
                        MarkdownInline.LineBreak -> append("\n")
                        is MarkdownInline.Bold -> {
                            pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                            appendNodes(node.children)
                            pop()
                        }
                        is MarkdownInline.Italic -> {
                            pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                            appendNodes(node.children)
                            pop()
                        }
                        is MarkdownInline.Strikethrough -> {
                            pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = color.copy(alpha = 0.72f)))
                            appendNodes(node.children)
                            pop()
                        }
                        is MarkdownInline.InlineCode -> {
                            pushStyle(SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = inlineCodeBg,
                                color = colors.onSurface,
                                fontSize = fontSize * 0.90f,
                            ))
                            append(" ${node.code} ")
                            pop()
                        }
                        is MarkdownInline.InlineMath -> {
                            if (hasStructuralLatex(node.latex)) {
                                val id = "math_${mathCounter++}"
                                if (id in inlineContentMap) {
                                    appendInlineContent(id, "$${node.latex}$")
                                } else {
                                    append(formatSimpleInlineMath(node.latex, color))
                                }
                            } else {
                                append(formatSimpleInlineMath(node.latex, color))
                            }
                        }
                        is MarkdownInline.Link -> {
                            val link = LinkAnnotation.Url(
                                url = node.url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                                linkInteractionListener = {
                                    if (node.url.startsWith("http://") || node.url.startsWith("https://")) {
                                        try { uriHandler.openUri(node.url) } catch (_: IllegalArgumentException) { }
                                    }
                                },
                            )
                            pushLink(link)
                            appendNodes(node.label)
                            pop()
                        }
                        is MarkdownInline.Image -> {
                            append(node.alt.ifBlank { "[图片]" })
                        }
                    }
                }
            }
            appendNodes(inlines)
        }
    }

    Text(
        text = annotated,
        style = textStyle,
        color = color,
        inlineContent = inlineContentMap,
    )
}

private fun collectStructuralInlineMath(
    inlines: List<MarkdownInline>,
    counter: IntArray = intArrayOf(0),
    onFound: (String, String) -> Unit,
) {
    inlines.forEach { node ->
        when (node) {
            is MarkdownInline.InlineMath -> {
                if (hasStructuralLatex(node.latex)) {
                    onFound("math_${counter[0]++}", node.latex)
                }
            }
            is MarkdownInline.Bold -> collectStructuralInlineMath(node.children, counter, onFound)
            is MarkdownInline.Italic -> collectStructuralInlineMath(node.children, counter, onFound)
            is MarkdownInline.Strikethrough -> collectStructuralInlineMath(node.children, counter, onFound)
            is MarkdownInline.Link -> collectStructuralInlineMath(node.label, counter, onFound)
            else -> Unit
        }
    }
}

private fun estimateMathEmSize(node: MathNode): Pair<Float, Float> = when (node) {
    is MathNode.Row -> {
        var w = 0f
        var h = 1.25f
        node.items.forEach { child ->
            val (cw, ch) = estimateMathEmSize(child)
            w += cw
            if (ch > h) h = ch
        }
        w.coerceAtLeast(0.6f) to h
    }
    is MathNode.Symbol -> (node.text.length * 0.62f + if (node.text in setOf("=", "+", "−", "×", "÷", "≤", "≥", "≠", "→")) 0.35f else 0f) to 1.25f
    is MathNode.TextRun -> (node.text.length * 0.56f) to 1.25f
    is MathNode.Space -> node.em to 1.0f
    is MathNode.Frac -> {
        val (nw, nh) = estimateMathEmSize(node.num)
        val (dw, dh) = estimateMathEmSize(node.den)
        (maxOf(nw, dw) * 0.86f + 0.65f) to ((nh + dh) * 0.82f + 0.35f)
    }
    is MathNode.Binom -> {
        val (tw, th) = estimateMathEmSize(node.top)
        val (bw, bh) = estimateMathEmSize(node.bottom)
        (maxOf(tw, bw) * 0.86f + 1.0f) to ((th + bh) * 0.82f + 0.3f)
    }
    is MathNode.Sqrt -> {
        val (rw, rh) = estimateMathEmSize(node.radicand)
        val idxW = node.index?.let { estimateMathEmSize(it).first * 0.6f } ?: 0f
        (rw + 0.9f + idxW) to (rh + 0.35f)
    }
    is MathNode.Script -> {
        val (bw, bh) = estimateMathEmSize(node.base)
        val sw = maxOf(node.sub?.let { estimateMathEmSize(it).first * 0.72f } ?: 0f, node.sup?.let { estimateMathEmSize(it).first * 0.72f } ?: 0f)
        val extraH = if (node.sub != null && node.sup != null) 0.65f else 0.32f
        (bw + sw + 0.1f) to (bh + extraH)
    }
    is MathNode.BigOp -> {
        val opW = if (node.isTextOp) node.op.length * 0.58f else 1.05f
        val subW = node.sub?.let { estimateMathEmSize(it).first * 0.68f } ?: 0f
        val supW = node.sup?.let { estimateMathEmSize(it).first * 0.68f } ?: 0f
        (opW + maxOf(subW, supW) + 0.2f) to 1.85f
    }
    is MathNode.Delimited -> {
        val (cw, ch) = estimateMathEmSize(node.content)
        (cw + (if (node.left.isNotEmpty()) 0.45f else 0f) + (if (node.right.isNotEmpty()) 0.45f else 0f)) to ch
    }
    is MathNode.Accent -> {
        val (cw, ch) = estimateMathEmSize(node.content)
        cw to (ch + 0.38f)
    }
    is MathNode.OverUnderline -> {
        val (cw, ch) = estimateMathEmSize(node.content)
        cw to (ch + 0.2f)
    }
    is MathNode.Matrix -> {
        val cols = node.rows.maxOfOrNull { it.size } ?: 1
        val colW = FloatArray(cols)
        var totalH = 0f
        node.rows.forEach { row ->
            var rowH = 1.2f
            row.forEachIndexed { c, cell ->
                val (cw, ch) = estimateMathEmSize(cell)
                if (cw > colW[c]) colW[c] = cw
                if (ch > rowH) rowH = ch
            }
            totalH += rowH
        }
        (colW.sum() + (cols - 1) * 0.7f + 1.1f) to (totalH + 0.3f)
    }
    is MathNode.Styled -> estimateMathEmSize(node.content)
}
