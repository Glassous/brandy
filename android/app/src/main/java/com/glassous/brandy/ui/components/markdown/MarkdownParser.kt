package com.glassous.brandy.ui.components.markdown

private const val MAX_NESTING_DEPTH = 16

private val ATX_HEADING = Regex("""^ {0,3}(#{1,6})(?:[ \t]+(.*?))?(?:[ \t]+#+[ \t]*)?$""")
private val FENCE_OPEN = Regex("""^ {0,3}(`{3,}|~{3,})([^`]*)$""")
private val HORIZONTAL_RULE = Regex("""^ {0,3}(?:(?:\*[ \t]*){3,}|(?:-[ \t]*){3,}|(?:_[ \t]*){3,})$""")
private val ORDERED_ITEM = Regex("""^(\s*)(\d{1,9})[.)][ \t]+(.*)$""")
private val BULLET_ITEM = Regex("""^(\s*)([-*+])[ \t]+(.*)$""")
private val TASK_PREFIX = Regex("""^\[([ xX])][ \t]+(.*)$""")
private val SETEXT_UNDERLINE = Regex("""^ {0,3}(=+|-+)[ \t]*$""")
private val BLOCK_QUOTE = Regex("""^ {0,3}> ?(.*)$""")
private val TABLE_DELIM_CELL = Regex("""^:?-{3,}:?$""")
private val BARE_URL = Regex("""https?://[^\s<>()]+[^\s<>().,;:!?"']""")

private val QUICK_MARKER_REGEX = Regex(
    """(?m)^ {0,3}#{1,6}[ \t]|^ {0,3}(`{3,}|~{3,})|^ {0,3}>[ \t]?|^ {0,3}[-*+][ \t]+\S|^ {0,3}\d+[.)][ \t]+\S|^ {0,3}(?:---+|___+|\*\*\*+)[ \t]*$|\$\$|\\\[|\\\(|`|~~|\*\*|__|\[[^]\n]+]\([^)\n]+\)|!\[[^]\n]*]\([^)\n]+\)|^[^\n]*\|[^\n]*\n[ \t]*\|?[ \t]*:?-{3,}:?[ \t]*\|""",
)
private val SIMPLE_ITALIC_REGEX = Regex("""(?<!\*)\*(?!\s|\*)([^*\n]+?)(?<!\s|\*)\*(?!\*)""")
private val SIMPLE_INLINE_MATH_REGEX = Regex("""(?<!\\|\$)\$(?!\s|\$)([^$\n]+?)(?<!\s|\$)\$(?!\d)""")

internal fun looksLikeMarkdownOrMath(text: String): Boolean {
    if (text.isEmpty()) return false
    if (QUICK_MARKER_REGEX.containsMatchIn(text)) return true
    if (SIMPLE_ITALIC_REGEX.containsMatchIn(text)) return true
    val mathMatch = SIMPLE_INLINE_MATH_REGEX.find(text)
    if (mathMatch != null && isPlausibleInlineMath(mathMatch.groupValues[1])) return true
    return false
}

internal fun parseMarkdown(source: String): List<MarkdownBlock> {
    if (source.isEmpty()) return emptyList()
    val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')
    return parseBlocks(lines, depth = 0)
}

private fun parseBlocks(lines: List<String>, depth: Int): List<MarkdownBlock> {
    if (depth >= MAX_NESTING_DEPTH) {
        val text = lines.joinToString("\n").trim()
        return if (text.isEmpty()) emptyList() else listOf(MarkdownBlock.Paragraph(parseInlines(text)))
    }
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) {
            i++
            continue
        }

        // Fenced code block
        val fenceMatch = FENCE_OPEN.find(line)
        if (fenceMatch != null) {
            val fenceToken = fenceMatch.groupValues[1]
            val fenceChar = fenceToken[0]
            val fenceLen = fenceToken.length
            val lang = fenceMatch.groupValues[2].trim().substringBefore(' ').substringBefore('\t')
            i++
            val codeLines = mutableListOf<String>()
            while (i < lines.size) {
                val candidate = lines[i].trimStart()
                val isClosing = candidate.length >= fenceLen &&
                    candidate.takeWhile { it == fenceChar }.length >= fenceLen &&
                    candidate.dropWhile { it == fenceChar }.isBlank()
                if (isClosing) {
                    i++
                    break
                }
                codeLines.add(lines[i])
                i++
            }
            blocks.add(MarkdownBlock.CodeBlock(code = codeLines.joinToString("\n"), language = lang))
            continue
        }

        // Display math block: $$ ... $$
        val trimmed = line.trimStart()
        if (trimmed.startsWith("$$")) {
            val afterOpen = trimmed.removePrefix("$$")
            val closeIdx = afterOpen.indexOf("$$")
            if (closeIdx >= 0 && afterOpen.substring(closeIdx + 2).isBlank()) {
                val latex = afterOpen.substring(0, closeIdx).trim()
                blocks.add(MarkdownBlock.MathBlock(latex))
                i++
                continue
            }
            val mathLines = mutableListOf<String>()
            if (afterOpen.isNotEmpty()) mathLines.add(afterOpen)
            i++
            var closed = false
            while (i < lines.size) {
                val curr = lines[i]
                val endIdx = curr.indexOf("$$")
                if (endIdx >= 0) {
                    val before = curr.substring(0, endIdx)
                    if (before.isNotEmpty()) mathLines.add(before)
                    i++
                    closed = true
                    break
                }
                mathLines.add(curr)
                i++
            }
            if (closed || mathLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
                continue
            }
        }

        // Display math block: \[ ... \]
        if (trimmed.startsWith("""\[""")) {
            val afterOpen = trimmed.removePrefix("""\[""")
            val closeIdx = afterOpen.indexOf("""\]""")
            if (closeIdx >= 0 && afterOpen.substring(closeIdx + 2).isBlank()) {
                blocks.add(MarkdownBlock.MathBlock(afterOpen.substring(0, closeIdx).trim()))
                i++
                continue
            }
            val mathLines = mutableListOf<String>()
            if (afterOpen.isNotEmpty()) mathLines.add(afterOpen)
            i++
            while (i < lines.size) {
                val curr = lines[i]
                val endIdx = curr.indexOf("""\]""")
                if (endIdx >= 0) {
                    val before = curr.substring(0, endIdx)
                    if (before.isNotEmpty()) mathLines.add(before)
                    i++
                    break
                }
                mathLines.add(curr)
                i++
            }
            blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
            continue
        }

        // ATX Heading
        val headingMatch = ATX_HEADING.find(line)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val raw = headingMatch.groupValues[2].trim()
            blocks.add(MarkdownBlock.Heading(level, parseInlines(raw)))
            i++
            continue
        }

        // Horizontal rule
        if (HORIZONTAL_RULE.matches(line)) {
            blocks.add(MarkdownBlock.HorizontalRule)
            i++
            continue
        }

        // Block quote
        if (BLOCK_QUOTE.matches(line)) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size) {
                val qMatch = BLOCK_QUOTE.find(lines[i])
                if (qMatch != null) {
                    quoteLines.add(qMatch.groupValues[1])
                    i++
                } else {
                    break
                }
            }
            blocks.add(MarkdownBlock.BlockQuote(parseBlocks(quoteLines, depth + 1)))
            continue
        }

        // GFM Table
        if (i + 1 < lines.size && isTableDelimiter(lines[i + 1]) && line.contains('|')) {
            val alignments = parseTableAlignments(lines[i + 1])
            val headerCells = splitTableRow(line)
            if (headerCells.isNotEmpty() && alignments.isNotEmpty()) {
                val colCount = maxOf(headerCells.size, alignments.size)
                val normalizedHeaders = (0 until colCount).map { idx ->
                    parseInlines(headerCells.getOrNull(idx).orEmpty().trim())
                }
                val normalizedAligns = (0 until colCount).map { idx ->
                    alignments.getOrNull(idx) ?: TableAlign.Start
                }
                i += 2
                val bodyRows = mutableListOf<List<List<MarkdownInline>>>()
                while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                    if (FENCE_OPEN.matches(lines[i]) || BLOCK_QUOTE.matches(lines[i])) break
                    val cells = splitTableRow(lines[i])
                    bodyRows.add((0 until colCount).map { idx ->
                        parseInlines(cells.getOrNull(idx).orEmpty().trim())
                    })
                    i++
                }
                blocks.add(MarkdownBlock.Table(normalizedHeaders, normalizedAligns, bodyRows))
                continue
            }
        }

        // Bullet / task list
        val bulletMatch = BULLET_ITEM.find(line)
        if (bulletMatch != null) {
            val (list, nextIndex) = parseList(lines, i, ordered = false, depth = depth)
            blocks.add(list)
            i = nextIndex
            continue
        }

        // Ordered list
        val orderedMatch = ORDERED_ITEM.find(line)
        if (orderedMatch != null) {
            val (list, nextIndex) = parseList(lines, i, ordered = true, depth = depth)
            blocks.add(list)
            i = nextIndex
            continue
        }

        // Setext heading check for single line paragraph
        if (i + 1 < lines.size) {
            val nextSetext = SETEXT_UNDERLINE.find(lines[i + 1])
            if (nextSetext != null && line.isNotBlank()) {
                val level = if (nextSetext.groupValues[1].startsWith('=')) 1 else 2
                blocks.add(MarkdownBlock.Heading(level, parseInlines(line.trim())))
                i += 2
                continue
            }
        }

        // Paragraph
        val paraLines = mutableListOf<String>()
        while (i < lines.size) {
            val curr = lines[i]
            if (curr.isBlank()) break
            if (paraLines.isNotEmpty() && isBlockStarter(lines, i)) break
            paraLines.add(curr)
            i++
        }
        if (paraLines.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(parseParagraphInlines(paraLines)))
        } else {
            // Defensive guarantee to always advance
            i++
        }
    }
    return blocks
}

private fun isBlockStarter(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    val trimmed = line.trimStart()
    return FENCE_OPEN.matches(line) ||
        ATX_HEADING.matches(line) ||
        HORIZONTAL_RULE.matches(line) ||
        BLOCK_QUOTE.matches(line) ||
        BULLET_ITEM.matches(line) ||
        ORDERED_ITEM.matches(line) ||
        trimmed.startsWith("$$") ||
        trimmed.startsWith("""\[""") ||
        (index + 1 < lines.size && isTableDelimiter(lines[index + 1]) && line.contains('|'))
}

private fun parseList(
    lines: List<String>,
    startIndex: Int,
    ordered: Boolean,
    depth: Int,
): Pair<MarkdownBlock, Int> {
    val firstMatch = if (ordered) ORDERED_ITEM.find(lines[startIndex])!! else BULLET_ITEM.find(lines[startIndex])!!
    val baseIndent = firstMatch.groupValues[1].length
    val startNumber = if (ordered) firstMatch.groupValues[2].toIntOrNull() ?: 1 else 1
    val items = mutableListOf<MarkdownListItem>()
    var i = startIndex

    while (i < lines.size) {
        val line = lines[i]
        if (line.isBlank()) break
        val match = if (ordered) ORDERED_ITEM.find(line) else BULLET_ITEM.find(line)
        if (match == null || match.groupValues[1].length != baseIndent) break

        val contentIndent = if (ordered) {
            match.groupValues[1].length + match.groupValues[2].length + 2
        } else {
            match.groupValues[1].length + 2
        }
        val firstLineText = match.groupValues[3]
        var checked: Boolean? = null
        val itemLines = mutableListOf<String>()
        val taskMatch = TASK_PREFIX.find(firstLineText)
        if (!ordered && taskMatch != null) {
            checked = taskMatch.groupValues[1].equals("x", ignoreCase = true)
            itemLines.add(taskMatch.groupValues[2])
        } else {
            itemLines.add(firstLineText)
        }
        i++

        while (i < lines.size) {
            val next = lines[i]
            if (next.isBlank()) {
                val peek = lines.getOrNull(i + 1)
                if (peek != null && leadingSpaces(peek) >= contentIndent) {
                    itemLines.add("")
                    i++
                    continue
                }
                break
            }
            val nextMatch = if (ordered) ORDERED_ITEM.find(next) else BULLET_ITEM.find(next)
            if (nextMatch != null && nextMatch.groupValues[1].length == baseIndent) break
            val otherListMatch = if (ordered) BULLET_ITEM.find(next) else ORDERED_ITEM.find(next)
            if (otherListMatch != null && otherListMatch.groupValues[1].length <= baseIndent) break
            if (leadingSpaces(next) >= baseIndent + 2) {
                val strip = minOf(contentIndent, leadingSpaces(next))
                itemLines.add(next.drop(strip))
                i++
            } else if (!isBlockStarter(lines, i)) {
                itemLines.add(next.trimStart())
                i++
            } else {
                break
            }
        }
        val parsedBlocks = parseBlocks(itemLines, depth + 1)
        items.add(MarkdownListItem(checked, parsedBlocks))
    }

    val block = if (ordered) MarkdownBlock.OrderedList(startNumber, items) else MarkdownBlock.BulletList(items)
    return block to i
}

private fun leadingSpaces(line: String): Int = line.takeWhile { it == ' ' }.length

private fun isTableDelimiter(line: String): Boolean {
    if (!line.contains('|') && !line.contains('-')) return false
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { TABLE_DELIM_CELL.matches(it.trim()) }
}

private fun parseTableAlignments(line: String): List<TableAlign> =
    splitTableRow(line).map { raw ->
        val cell = raw.trim()
        val left = cell.startsWith(':')
        val right = cell.endsWith(':')
        when {
            left && right -> TableAlign.Center
            right -> TableAlign.End
            else -> TableAlign.Start
        }
    }

internal fun splitTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith('|')) trimmed = trimmed.substring(1)
    if (trimmed.endsWith('|') && !trimmed.endsWith("""\|""")) trimmed = trimmed.dropLast(1)
    if (trimmed.isEmpty()) return emptyList()
    val cells = mutableListOf<String>()
    val buf = StringBuilder()
    var inCode = false
    var i = 0
    while (i < trimmed.length) {
        val ch = trimmed[i]
        if (ch == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
            buf.append('|')
            i += 2
            continue
        }
        if (ch == '`') {
            inCode = !inCode
            buf.append(ch)
            i++
            continue
        }
        if (ch == '|' && !inCode) {
            cells.add(buf.toString())
            buf.setLength(0)
            i++
            continue
        }
        buf.append(ch)
        i++
    }
    cells.add(buf.toString())
    return cells
}

private fun parseParagraphInlines(lines: List<String>): List<MarkdownInline> {
    val result = mutableListOf<MarkdownInline>()
    lines.forEachIndexed { idx, rawLine ->
        val clean = if (idx < lines.lastIndex) {
            when {
                rawLine.endsWith("  ") -> rawLine.trimEnd()
                rawLine.endsWith("\\") -> rawLine.dropLast(1)
                else -> rawLine
            }
        } else {
            rawLine
        }
        result.addAll(parseInlines(clean))
        if (idx < lines.lastIndex) result.add(MarkdownInline.LineBreak)
    }
    return mergeAdjacentText(result)
}

internal fun parseInlines(input: String, depth: Int = 0): List<MarkdownInline> {
    if (input.isEmpty()) return emptyList()
    if (depth >= MAX_NESTING_DEPTH) return listOf(MarkdownInline.Text(input))
    val out = mutableListOf<MarkdownInline>()
    val textBuf = StringBuilder()

    fun flushText() {
        if (textBuf.isNotEmpty()) {
            out.add(MarkdownInline.Text(textBuf.toString()))
            textBuf.setLength(0)
        }
    }

    var i = 0
    while (i < input.length) {
        val ch = input[i]

        // Inline math: \( ... \)
        if (ch == '\\' && i + 1 < input.length && input[i + 1] == '(') {
            val close = input.indexOf("""\)""", startIndex = i + 2)
            if (close > i + 2) {
                flushText()
                out.add(MarkdownInline.InlineMath(input.substring(i + 2, close).trim()))
                i = close + 2
                continue
            }
        }

        // Backslash escape
        if (ch == '\\' && i + 1 < input.length && input[i + 1] in ESCAPABLE_CHARS) {
            textBuf.append(input[i + 1])
            i += 2
            continue
        }

        // Inline code span (supports multi-backtick fences)
        if (ch == '`') {
            var tickCount = 0
            while (i + tickCount < input.length && input[i + tickCount] == '`') tickCount++
            val closing = "`".repeat(tickCount)
            val closeIdx = findClosingBackticks(input, i + tickCount, tickCount)
            if (closeIdx >= 0) {
                flushText()
                val raw = input.substring(i + tickCount, closeIdx)
                val trimmedCode = if (raw.length >= 2 && raw.startsWith(' ') && raw.endsWith(' ') && raw.any { it != ' ' }) {
                    raw.substring(1, raw.length - 1)
                } else {
                    raw
                }
                out.add(MarkdownInline.InlineCode(trimmedCode))
                i = closeIdx + tickCount
                continue
            }
            textBuf.append(closing)
            i += tickCount
            continue
        }

        // Inline math: $ ... $ (reject $$ which belongs to block math)
        if (ch == '$' && (i + 1 >= input.length || input[i + 1] != '$')) {
            val prevIsDollar = i > 0 && input[i - 1] == '$'
            if (!prevIsDollar && i + 1 < input.length && !input[i + 1].isWhitespace()) {
                val closeIdx = findClosingInlineMath(input, i + 1)
                if (closeIdx > i + 1) {
                    val expr = input.substring(i + 1, closeIdx)
                    if (isPlausibleInlineMath(expr)) {
                        flushText()
                        out.add(MarkdownInline.InlineMath(expr.trim()))
                        i = closeIdx + 1
                        continue
                    }
                }
            }
        }

        // Image: ![alt](url)
        if (ch == '!' && i + 1 < input.length && input[i + 1] == '[') {
            val parsed = parseBracketedLink(input, i + 1)
            if (parsed != null) {
                flushText()
                out.add(MarkdownInline.Image(alt = parsed.label, url = parsed.url))
                i = parsed.endIndex
                continue
            }
        }

        // Link: [label](url)
        if (ch == '[') {
            val parsed = parseBracketedLink(input, i)
            if (parsed != null) {
                flushText()
                out.add(MarkdownInline.Link(label = parseInlines(parsed.label, depth + 1), url = parsed.url))
                i = parsed.endIndex
                continue
            }
        }

        // Angle-bracket autolink: <https://...>
        if (ch == '<') {
            val close = input.indexOf('>', i + 1)
            if (close > i + 1) {
                val inside = input.substring(i + 1, close)
                if (inside.startsWith("http://") || inside.startsWith("https://")) {
                    flushText()
                    out.add(MarkdownInline.Link(listOf(MarkdownInline.Text(inside)), inside))
                    i = close + 1
                    continue
                }
            }
        }

        // Bare autolink
        if (ch == 'h' && (input.startsWith("https://", i) || input.startsWith("http://", i))) {
            val match = BARE_URL.find(input, i)
            if (match != null && match.range.first == i) {
                val url = match.value
                flushText()
                out.add(MarkdownInline.Link(listOf(MarkdownInline.Text(url)), url))
                i = match.range.last + 1
                continue
            }
        }

        // Strikethrough: ~~text~~
        if (ch == '~' && i + 1 < input.length && input[i + 1] == '~') {
            val close = input.indexOf("~~", i + 2)
            if (close > i + 2) {
                flushText()
                out.add(MarkdownInline.Strikethrough(parseInlines(input.substring(i + 2, close), depth + 1)))
                i = close + 2
                continue
            }
        }

        // Emphasis / strong: ***, **, *, ___, __, _
        if (ch == '*' || ch == '_') {
            val run = countRun(input, i, ch)
            val prevChar = input.getOrNull(i - 1)
            val nextChar = input.getOrNull(i + run)
            val validWordBoundary = ch == '*' || prevChar == null || !prevChar.isLetterOrDigit()
            if (validWordBoundary && nextChar != null && !nextChar.isWhitespace()) {
                if (run >= 3) {
                    val close = findClosingMarker(input, i + 3, ch.toString().repeat(3), requireWordBoundary = ch == '_')
                    if (close > i + 3) {
                        flushText()
                        val inner = parseInlines(input.substring(i + 3, close), depth + 1)
                        out.add(MarkdownInline.Bold(listOf(MarkdownInline.Italic(inner))))
                        i = close + 3
                        continue
                    }
                }
                if (run >= 2) {
                    val close = findClosingMarker(input, i + 2, ch.toString().repeat(2), requireWordBoundary = ch == '_')
                    if (close > i + 2) {
                        flushText()
                        out.add(MarkdownInline.Bold(parseInlines(input.substring(i + 2, close), depth + 1)))
                        i = close + 2
                        continue
                    }
                }
                if (run == 1) {
                    val close = findClosingSingleMarker(input, i + 1, ch, requireWordBoundary = ch == '_')
                    if (close > i + 1) {
                        flushText()
                        out.add(MarkdownInline.Italic(parseInlines(input.substring(i + 1, close), depth + 1)))
                        i = close + 1
                        continue
                    }
                }
            }
        }

        textBuf.append(ch)
        i++
    }
    flushText()
    return mergeAdjacentText(out)
}

private val ESCAPABLE_CHARS = setOf('\\', '`', '*', '_', '{', '}', '[', ']', '(', ')', '#', '+', '-', '.', '!', '|', '~', '$')

private data class ParsedLink(val label: String, val url: String, val endIndex: Int)

private fun parseBracketedLink(input: String, openBracketIndex: Int): ParsedLink? {
    var depth = 0
    var i = openBracketIndex
    while (i < input.length) {
        when (input[i]) {
            '\\' -> i += 2
            '[' -> { depth++; i++ }
            ']' -> {
                depth--
                if (depth == 0) break
                i++
            }
            else -> i++
        }
    }
    if (depth != 0 || i + 1 >= input.length || input[i + 1] != '(') return null
    val label = input.substring(openBracketIndex + 1, i)
    var parenDepth = 0
    var j = i + 1
    while (j < input.length) {
        when (input[j]) {
            '\\' -> j += 2
            '(' -> { parenDepth++; j++ }
            ')' -> {
                parenDepth--
                if (parenDepth == 0) break
                j++
            }
            else -> j++
        }
    }
    if (parenDepth != 0) return null
    val rawDest = input.substring(i + 2, j).trim()
    val url = rawDest.removePrefix("<").removeSuffix(">").substringBefore(' ').trim()
    return ParsedLink(label = label, url = url, endIndex = j + 1)
}

private fun findClosingBackticks(input: String, start: Int, count: Int): Int {
    var i = start
    while (i < input.length) {
        if (input[i] == '`') {
            val run = countRun(input, i, '`')
            if (run == count) return i
            i += run
        } else {
            i++
        }
    }
    return -1
}

private fun findClosingInlineMath(input: String, start: Int): Int {
    var i = start
    while (i < input.length) {
        when (input[i]) {
            '\\' -> i += 2
            '$' -> {
                val prev = input[i - 1]
                val next = input.getOrNull(i + 1)
                if (!prev.isWhitespace() && next != '$' && (next == null || !next.isDigit())) {
                    return i
                }
                return -1
            }
            '\n' -> return -1
            else -> i++
        }
    }
    return -1
}

private fun isPlausibleInlineMath(expr: String): Boolean {
    val trimmed = expr.trim()
    if (trimmed.isEmpty()) return false
    if (trimmed.any { it in "\\^_=+*/{}<>±×÷∑∫√∞αβγδεζηθλμπρστφω" }) return true
    if (trimmed.length in 1..4 && trimmed.all { it.isLetter() }) return true
    if (trimmed.all { it.isLetterOrDigit() || it in "()[].,-'" } && trimmed.any { it.isLetter() }) return true
    return false
}

private fun countRun(input: String, start: Int, ch: Char): Int {
    var count = 0
    while (start + count < input.length && input[start + count] == ch) count++
    return count
}

private fun findClosingMarker(input: String, start: Int, marker: String, requireWordBoundary: Boolean): Int {
    var i = start
    while (i <= input.length - marker.length) {
        if (input[i] == '\\') { i += 2; continue }
        if (input[i] == '`') {
            val run = countRun(input, i, '`')
            val end = findClosingBackticks(input, i + run, run)
            i = if (end >= 0) end + run else i + run
            continue
        }
        if (input.startsWith(marker, i)) {
            val prev = input[i - 1]
            val next = input.getOrNull(i + marker.length)
            if (!prev.isWhitespace() && (!requireWordBoundary || next == null || !next.isLetterOrDigit())) {
                return i
            }
        }
        i++
    }
    return -1
}

private fun findClosingSingleMarker(input: String, start: Int, ch: Char, requireWordBoundary: Boolean): Int {
    var i = start
    while (i < input.length) {
        if (input[i] == '\\') { i += 2; continue }
        if (input[i] == '`') {
            val run = countRun(input, i, '`')
            val end = findClosingBackticks(input, i + run, run)
            i = if (end >= 0) end + run else i + run
            continue
        }
        if (input[i] == ch) {
            val run = countRun(input, i, ch)
            if (run >= 2) {
                i += run
                continue
            }
            val prev = input[i - 1]
            val next = input.getOrNull(i + 1)
            if (!prev.isWhitespace() && (!requireWordBoundary || next == null || !next.isLetterOrDigit())) {
                return i
            }
        }
        i++
    }
    return -1
}

private fun mergeAdjacentText(items: List<MarkdownInline>): List<MarkdownInline> {
    if (items.size <= 1) return items
    val out = mutableListOf<MarkdownInline>()
    for (item in items) {
        if (item is MarkdownInline.Text && out.lastOrNull() is MarkdownInline.Text) {
            val prev = out.removeAt(out.lastIndex) as MarkdownInline.Text
            out.add(MarkdownInline.Text(prev.value + item.value))
        } else {
            out.add(item)
        }
    }
    return out
}
