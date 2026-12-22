package com.glassous.brandy.ui.components.preview.viewers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Xml
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

// --- Pure Kotlin OOXML Models & Parsers (Zero Apache POI bloat!) ---

internal sealed interface DocxBlock {
    data class Paragraph(
        val text: AnnotatedString,
        val headingLevel: Int = 0,
        val isListItem: Boolean = false,
    ) : DocxBlock

    data class Table(val rows: List<List<String>>) : DocxBlock
    data class EmbeddedImage(val bitmap: Bitmap) : DocxBlock
}

internal data class XlsxSheet(val name: String, val rows: List<List<String>>)
internal data class PptxSlide(val index: Int, val texts: List<String>, val images: List<Bitmap>)

internal fun parseDocxBlocks(file: File): List<DocxBlock> {
    val blocks = mutableListOf<DocxBlock>()
    ZipFile(file).use { zip ->
        val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
        val docEntry = zip.getEntry("word/document.xml") ?: return emptyList()
        zip.getInputStream(docEntry).use { input ->
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(input, "UTF-8")
            }
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = localTag(parser.name)
                    when (tag) {
                        "p" -> parseDocxParagraph(parser, zip, rels, blocks)
                        "tbl" -> {
                            val rows = parseDocxTable(parser)
                            if (rows.isNotEmpty()) blocks.add(DocxBlock.Table(rows))
                        }
                    }
                }
                event = parser.next()
            }
        }
    }
    return blocks
}

private fun localTag(raw: String?): String = raw?.substringAfterLast(':') ?: ""

private fun parseRelationships(zip: ZipFile, relsPath: String): Map<String, String> {
    val entry = zip.getEntry(relsPath) ?: return emptyMap()
    val map = mutableMapOf<String, String>()
    zip.getInputStream(entry).use { input ->
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(input, "UTF-8")
        }
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && localTag(parser.name) == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) map[id] = target
            }
            ev = parser.next()
        }
    }
    return map
}

private fun parseDocxParagraph(
    parser: XmlPullParser,
    zip: ZipFile,
    rels: Map<String, String>,
    out: MutableList<DocxBlock>,
) {
    var headingLevel = 0
    var isList = false
    val builder = AnnotatedString.Builder()
    var inRun = false
    var bold = false
    var italic = false
    var underline = false
    val images = mutableListOf<Bitmap>()

    var depth = 1
    while (depth > 0) {
        val ev = parser.next()
        if (ev == XmlPullParser.END_DOCUMENT) break
        when (ev) {
            XmlPullParser.START_TAG -> {
                depth++
                when (localTag(parser.name)) {
                    "pStyle" -> {
                        val v = attrAnyNs(parser, "val").lowercase()
                        headingLevel = when {
                            v.startsWith("heading1") || v == "1" || v == "title" -> 1
                            v.startsWith("heading2") || v == "2" || v == "subtitle" -> 2
                            v.startsWith("heading3") || v == "3" -> 3
                            v.startsWith("heading") -> 4
                            else -> headingLevel
                        }
                    }
                    "numPr" -> isList = true
                    "r" -> {
                        inRun = true
                        bold = false
                        italic = false
                        underline = false
                    }
                    "b" -> if (inRun && attrAnyNs(parser, "val") != "0" && attrAnyNs(parser, "val") != "false") bold = true
                    "i" -> if (inRun && attrAnyNs(parser, "val") != "0" && attrAnyNs(parser, "val") != "false") italic = true
                    "u" -> if (inRun && attrAnyNs(parser, "val") != "none") underline = true
                    "br" -> builder.append('\n')
                    "tab" -> builder.append("    ")
                    "blip" -> {
                        val embedId = attrAnyNs(parser, "embed")
                        val target = rels[embedId]
                        if (!target.isNullOrBlank()) {
                            val zipPath = if (target.startsWith("/")) target.trimStart('/') else "word/${target.removePrefix("../")}"
                            zip.getEntry(zipPath)?.let { ze ->
                                runCatching {
                                    zip.getInputStream(ze).use(BitmapFactory::decodeStream)
                                }.getOrNull()?.let { images.add(it) }
                            }
                        }
                    }
                    "t" -> {
                        val text = parser.nextText()
                        depth-- // nextText consumes END_TAG
                        if (text.isNotEmpty()) {
                            val start = builder.length
                            builder.append(text)
                            if (bold || italic || underline) {
                                builder.addStyle(
                                    SpanStyle(
                                        fontWeight = if (bold) FontWeight.Bold else null,
                                        fontStyle = if (italic) FontStyle.Italic else null,
                                        textDecoration = if (underline) TextDecoration.Underline else null,
                                    ),
                                    start,
                                    builder.length,
                                )
                            }
                        }
                    }
                }
            }
            XmlPullParser.END_TAG -> {
                if (localTag(parser.name) == "r") inRun = false
                depth--
            }
        }
    }

    val built = builder.toAnnotatedString()
    if (built.text.isNotBlank()) {
        out.add(DocxBlock.Paragraph(built, headingLevel = headingLevel, isListItem = isList))
    }
    images.forEach { out.add(DocxBlock.EmbeddedImage(it)) }
}

private fun parseDocxTable(parser: XmlPullParser): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    var currentCell = StringBuilder()
    var inCell = false
    var depth = 1
    while (depth > 0) {
        val ev = parser.next()
        if (ev == XmlPullParser.END_DOCUMENT) break
        when (ev) {
            XmlPullParser.START_TAG -> {
                depth++
                when (localTag(parser.name)) {
                    "tr" -> currentRow = mutableListOf()
                    "tc" -> {
                        inCell = true
                        currentCell = StringBuilder()
                    }
                    "t" -> if (inCell) {
                        currentCell.append(parser.nextText())
                        depth--
                    }
                }
            }
            XmlPullParser.END_TAG -> {
                when (localTag(parser.name)) {
                    "tc" -> {
                        inCell = false
                        currentRow.add(currentCell.toString().trim())
                    }
                    "tr" -> if (currentRow.isNotEmpty()) rows.add(currentRow.toList())
                }
                depth--
            }
        }
    }
    return rows
}

internal fun parseXlsxSheets(file: File, maxRowsPerSheet: Int = 400): List<XlsxSheet> {
    ZipFile(file).use { zip ->
        val sharedStrings = mutableListOf<String>()
        zip.getEntry("xl/sharedStrings.xml")?.let { ze ->
            zip.getInputStream(ze).use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(input, "UTF-8")
                }
                var ev = parser.eventType
                var cur: StringBuilder? = null
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> when (localTag(parser.name)) {
                            "si" -> cur = StringBuilder()
                            "t" -> cur?.append(parser.nextText())
                        }
                        XmlPullParser.END_TAG -> if (localTag(parser.name) == "si") {
                            sharedStrings.add(cur?.toString().orEmpty())
                            cur = null
                        }
                    }
                    ev = parser.next()
                }
            }
        }

        val rels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
        val sheetTargets = mutableListOf<Pair<String, String>>()
        zip.getEntry("xl/workbook.xml")?.let { ze ->
            zip.getInputStream(ze).use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(input, "UTF-8")
                }
                var ev = parser.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && localTag(parser.name) == "sheet") {
                        val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                        val rId = attrAnyNs(parser, "id")
                        val target = rels[rId]
                        if (!target.isNullOrBlank()) {
                            val path = if (target.startsWith("/")) target.trimStart('/') else "xl/${target.removePrefix("/")}"
                            sheetTargets.add(name to path)
                        }
                    }
                    ev = parser.next()
                }
            }
        }

        if (sheetTargets.isEmpty()) {
            // 回退直接找 xl/worksheets/sheet1.xml
            val fallback = zip.getEntry("xl/worksheets/sheet1.xml")
            if (fallback != null) sheetTargets.add("Sheet1" to fallback.name)
        }

        return sheetTargets.mapNotNull { (name, path) ->
            val ze = zip.getEntry(path) ?: return@mapNotNull null
            val rows = zip.getInputStream(ze).use { parseWorksheetXml(it, sharedStrings, maxRowsPerSheet) }
            XlsxSheet(name, rows)
        }
    }
}

private fun parseWorksheetXml(input: InputStream, sharedStrings: List<String>, maxRows: Int): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val parser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(input, "UTF-8")
    }
    var currentRow: MutableList<String>? = null
    var cellType = ""
    var cellCol = -1
    var cellValue = StringBuilder()

    var ev = parser.eventType
    while (ev != XmlPullParser.END_DOCUMENT) {
        when (ev) {
            XmlPullParser.START_TAG -> when (localTag(parser.name)) {
                "row" -> {
                    if (rows.size >= maxRows) break
                    currentRow = mutableListOf()
                }
                "c" -> {
                    cellType = parser.getAttributeValue(null, "t").orEmpty()
                    cellCol = columnIndexFromCellRef(parser.getAttributeValue(null, "r").orEmpty())
                    cellValue = StringBuilder()
                }
                "v", "t" -> cellValue.append(parser.nextText())
            }
            XmlPullParser.END_TAG -> when (localTag(parser.name)) {
                "c" -> {
                    val r = currentRow
                    if (r != null) {
                        val raw = cellValue.toString()
                        val resolved = if (cellType == "s") {
                            raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                        } else {
                            raw
                        }
                        if (cellCol >= 0) {
                            while (r.size < cellCol) r.add("")
                            if (r.size == cellCol) r.add(resolved) else r[cellCol] = resolved
                        } else {
                            r.add(resolved)
                        }
                    }
                }
                "row" -> {
                    val r = currentRow
                    if (r != null && r.any { it.isNotBlank() }) rows.add(r.toList())
                    currentRow = null
                }
            }
        }
        ev = parser.next()
    }
    return rows
}

internal fun columnIndexFromCellRef(ref: String): Int {
    if (ref.isBlank()) return -1
    var col = 0
    var found = false
    for (ch in ref) {
        if (ch in 'A'..'Z') {
            col = col * 26 + (ch - 'A' + 1)
            found = true
        } else if (ch in 'a'..'z') {
            col = col * 26 + (ch - 'a' + 1)
            found = true
        } else break
    }
    return if (found) col - 1 else -1
}

internal fun excelColumnLabel(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.insert(0, ('A' + (n % 26)))
        n = (n / 26) - 1
    }
    return sb.toString()
}

internal fun parsePptxSlides(file: File): List<PptxSlide> {
    val slides = mutableListOf<PptxSlide>()
    ZipFile(file).use { zip ->
        val slideEntries = zip.entries().asSequence()
            .filter { it.name.matches(Regex("""ppt/slides/slide\d+\.xml""")) }
            .sortedBy { it.name.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: 0 }
            .toList()

        slideEntries.forEachIndexed { idx, ze ->
            val texts = mutableListOf<String>()
            val images = mutableListOf<Bitmap>()
            val relsPath = "ppt/slides/_rels/${ze.name.substringAfterLast('/')}.rels"
            val rels = parseRelationships(zip, relsPath)

            zip.getInputStream(ze).use { input ->
                val parser = Xml.newPullParser().apply {
                    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                    setInput(input, "UTF-8")
                }
                var ev = parser.eventType
                var curPara = StringBuilder()
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> when (localTag(parser.name)) {
                            "p" -> curPara = StringBuilder()
                            "t" -> curPara.append(parser.nextText())
                            "blip" -> {
                                val embed = attrAnyNs(parser, "embed")
                                val target = rels[embed]
                                if (!target.isNullOrBlank()) {
                                    val path = "ppt/${target.removePrefix("../")}"
                                    zip.getEntry(path)?.let { imgEntry ->
                                        runCatching {
                                            zip.getInputStream(imgEntry).use(BitmapFactory::decodeStream)
                                        }.getOrNull()?.let { images.add(it) }
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> if (localTag(parser.name) == "p") {
                            val line = curPara.toString().trim()
                            if (line.isNotEmpty()) texts.add(line)
                        }
                    }
                    ev = parser.next()
                }
            }
            slides.add(PptxSlide(idx + 1, texts, images))
        }
    }
    return slides
}

private fun attrAnyNs(parser: XmlPullParser, localName: String): String {
    for (i in 0 until parser.attributeCount) {
        if (localTag(parser.getAttributeName(i)) == localName) {
            return parser.getAttributeValue(i).orEmpty()
        }
    }
    return ""
}

// --- Compose Viewers ---

@Composable
internal fun DocxPreviewViewer(
    file: File,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var blocks by remember(file) { mutableStateOf<List<DocxBlock>?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            runCatching { parseDocxBlocks(file) }
                .onSuccess { blocks = it }
                .onFailure { error = "DOCX 解析失败：${it.message ?: "文件损坏"}" }
        }
    }
    val colors = MaterialTheme.colorScheme
    when {
        error != null -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error)
        }
        blocks == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        blocks!!.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("文档内容为空", color = colors.onSurfaceVariant)
        }
        else -> SelectionContainer {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 24.dp, start = 20.dp, end = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(blocks!!) { block ->
                    when (block) {
                        is DocxBlock.Paragraph -> {
                            val style = when (block.headingLevel) {
                                1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                                2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                else -> MaterialTheme.typography.bodyLarge
                            }
                            val text = if (block.isListItem) {
                                buildAnnotatedString { append("• "); append(block.text) }
                            } else block.text
                            Text(text = text, style = style, color = colors.onSurface)
                        }
                        is DocxBlock.EmbeddedImage -> {
                            Image(
                                bitmap = block.bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium),
                            )
                        }
                        is DocxBlock.Table -> {
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                Column(
                                    Modifier
                                        .clip(MaterialTheme.shapes.medium)
                                        .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.medium),
                                ) {
                                    block.rows.forEachIndexed { rIdx, row ->
                                        Row(
                                            Modifier.background(
                                                if (rIdx == 0) colors.surfaceContainerHigh else if (rIdx % 2 == 0) colors.surfaceContainerLow else colors.surface,
                                            ),
                                        ) {
                                            row.forEach { cell ->
                                                Text(
                                                    text = cell,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                                    modifier = Modifier.widthIn(min = 84.dp, max = 220.dp).padding(10.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun XlsxPreviewViewer(
    file: File,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var sheets by remember(file) { mutableStateOf<List<XlsxSheet>?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    var selectedSheet by remember(file) { mutableIntStateOf(0) }
    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            runCatching { parseXlsxSheets(file) }
                .onSuccess { sheets = it }
                .onFailure { error = "XLSX 解析失败：${it.message ?: "文件损坏"}" }
        }
    }
    val colors = MaterialTheme.colorScheme
    when {
        error != null -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error)
        }
        sheets == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        sheets!!.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("工作簿为空", color = colors.onSurfaceVariant)
        }
        else -> {
            val active = sheets!![selectedSheet.coerceIn(0, sheets!!.lastIndex)]
            val colCount = remember(active) { active.rows.maxOfOrNull { it.size } ?: 0 }
            Column(Modifier.fillMaxSize().padding(top = topPadding)) {
                if (sheets!!.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(sheets!!) { idx, sheet ->
                            FilterChip(
                                selected = idx == selectedSheet,
                                onClick = { selectedSheet = idx },
                                label = { Text(sheet.name) },
                            )
                        }
                    }
                }
                if (active.rows.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("此工作表为空", color = colors.onSurfaceVariant)
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .horizontalScroll(rememberScrollState())
                            .verticalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, bottom = bottomPadding + 24.dp),
                    ) {
                        Column(
                            Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.medium),
                        ) {
                            // Excel 字母列头行
                            Row(Modifier.background(colors.surfaceContainerHighest)) {
                                Text(
                                    "#",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.widthIn(min = 42.dp).padding(8.dp),
                                )
                                for (c in 0 until colCount) {
                                    Text(
                                        excelColumnLabel(c),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primary,
                                        modifier = Modifier.widthIn(min = 96.dp, max = 220.dp).padding(8.dp),
                                    )
                                }
                            }
                            active.rows.forEachIndexed { rIdx, row ->
                                Row(
                                    Modifier.background(
                                        when {
                                            rIdx == 0 -> colors.secondaryContainer.copy(alpha = 0.45f)
                                            rIdx % 2 == 0 -> colors.surfaceContainerLow
                                            else -> colors.surface
                                        },
                                    ),
                                ) {
                                    Text(
                                        "${rIdx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant,
                                        modifier = Modifier.widthIn(min = 42.dp).padding(8.dp),
                                    )
                                    for (c in 0 until colCount) {
                                        Text(
                                            text = row.getOrNull(c).orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (rIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(min = 96.dp, max = 220.dp).padding(8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PptxPreviewViewer(
    file: File,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var slides by remember(file) { mutableStateOf<List<PptxSlide>?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        withContext(Dispatchers.IO) {
            runCatching { parsePptxSlides(file) }
                .onSuccess { slides = it }
                .onFailure { error = "PPTX 解析失败：${it.message ?: "文件损坏"}" }
        }
    }
    val colors = MaterialTheme.colorScheme
    when {
        error != null -> Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(error.orEmpty(), color = colors.error)
        }
        slides == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        slides!!.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("演示文稿没有可展示的幻灯片", color = colors.onSurfaceVariant)
        }
        else -> {
            val pagerState = rememberPagerState { slides!!.size }
            Box(modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding + 64.dp, start = 16.dp, end = 16.dp),
                    pageSpacing = 14.dp,
                ) { page ->
                    val slide = slides!![page]
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        SelectionContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "第 ${slide.index} 页",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                slide.texts.forEachIndexed { idx, line ->
                                    Text(
                                        text = line,
                                        style = if (idx == 0) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                        color = colors.onSurface,
                                    )
                                }
                                slide.images.forEach { bmp ->
                                    Spacer(Modifier.height(4.dp))
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
                                    )
                                }
                                if (slide.texts.isEmpty() && slide.images.isEmpty()) {
                                    Text("（空白幻灯片）", color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHighest.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${slides!!.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}
