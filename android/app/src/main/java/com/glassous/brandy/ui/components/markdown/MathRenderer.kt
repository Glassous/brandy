package com.glassous.brandy.ui.components.markdown

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal sealed interface MathNode {
    data class Row(val items: List<MathNode>) : MathNode
    data class Symbol(val text: String, val italic: Boolean = false, val bold: Boolean = false) : MathNode
    data class TextRun(val text: String, val bold: Boolean = false, val italic: Boolean = false, val mono: Boolean = false) : MathNode
    data class Space(val em: Float) : MathNode
    data class Frac(val num: MathNode, val den: MathNode) : MathNode
    data class Binom(val top: MathNode, val bottom: MathNode) : MathNode
    data class Sqrt(val index: MathNode?, val radicand: MathNode) : MathNode
    data class Script(val base: MathNode, val sub: MathNode?, val sup: MathNode?) : MathNode
    data class BigOp(val op: String, val sub: MathNode?, val sup: MathNode?, val isTextOp: Boolean) : MathNode
    data class Delimited(val left: String, val content: MathNode, val right: String) : MathNode
    data class Accent(val accent: String, val content: MathNode) : MathNode
    data class OverUnderline(val content: MathNode, val over: Boolean) : MathNode
    data class Matrix(val env: String, val rows: List<List<MathNode>>) : MathNode
    data class Styled(val style: MathFontStyle, val content: MathNode) : MathNode
}

internal enum class MathFontStyle { Roman, Bold, Italic, Monospace, Blackboard, Calligraphic }

private val GREEK_AND_SYMBOLS = mapOf(
    // Lowercase Greek
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
    "epsilon" to "ϵ", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
    "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
    "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
    "omicron" to "ο", "pi" to "π", "varpi" to "ϖ", "rho" to "ρ",
    "varrho" to "ϱ", "sigma" to "σ", "varsigma" to "ς", "tau" to "τ",
    "upsilon" to "υ", "phi" to "ϕ", "varphi" to "φ", "chi" to "χ",
    "psi" to "ψ", "omega" to "ω",
    // Uppercase Greek
    "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
    "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
    "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
    // Operators & relations
    "pm" to "±", "mp" to "∓", "times" to "×", "div" to "÷",
    "cdot" to "·", "cdots" to "⋯", "ldots" to "…", "dots" to "…",
    "vdots" to "⋮", "ddots" to "⋱", "ast" to "∗", "star" to "⋆",
    "circ" to "∘", "bullet" to "•", "oplus" to "⊕", "ominus" to "⊖",
    "otimes" to "⊗", "oslash" to "⊘", "odot" to "⊙",
    "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
    "neq" to "≠", "ne" to "≠", "approx" to "≈", "equiv" to "≡",
    "sim" to "∼", "simeq" to "≃", "cong" to "≅", "propto" to "∝",
    "ll" to "≪", "gg" to "≫", "doteq" to "≐", "asymp" to "≍",
    "perp" to "⊥", "parallel" to "∥", "mid" to "∣", "nmid" to "∤",
    // Logic & sets
    "forall" to "∀", "exists" to "∃", "nexists" to "∄",
    "in" to "∈", "notin" to "∉", "ni" to "∋",
    "subset" to "⊂", "subseteq" to "⊆", "supset" to "⊃", "supseteq" to "⊇",
    "subsetneq" to "⊊", "supsetneq" to "⊋",
    "cup" to "∪", "cap" to "∩", "setminus" to "∖",
    "emptyset" to "∅", "varnothing" to "∅",
    "land" to "∧", "wedge" to "∧", "lor" to "∨", "vee" to "∨",
    "lnot" to "¬", "neg" to "¬", "implies" to "⟹", "impliedby" to "⟸",
    "iff" to "⟺", "therefore" to "∴", "because" to "∵",
    // Arrows
    "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "gets" to "←",
    "leftrightarrow" to "↔", "Rightarrow" to "⇒", "Leftarrow" to "⇐",
    "Leftrightarrow" to "⇔", "mapsto" to "↦", "longmapsto" to "⟼",
    "longrightarrow" to "⟶", "longleftarrow" to "⟵",
    "uparrow" to "↑", "downarrow" to "↓", "updownarrow" to "↕",
    "nearrow" to "↗", "searrow" to "↘", "swarrow" to "↙", "nwarrow" to "↖",
    // Misc
    "infty" to "∞", "partial" to "∂", "nabla" to "∇", "hbar" to "ℏ",
    "ell" to "ℓ", "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ",
    "wp" to "℘", "degree" to "°", "deg" to "°", "angle" to "∠",
    "triangle" to "△", "square" to "□", "blacksquare" to "■",
    "prime" to "′", "dagger" to "†", "ddagger" to "‡",
    "langle" to "⟨", "rangle" to "⟩", "lceil" to "⌈", "rceil" to "⌉",
    "lfloor" to "⌊", "rfloor" to "⌋", "Vert" to "‖",
    // Escaped literals
    "{" to "{", "}" to "}", "%" to "%", "$" to "$", "&" to "&",
    "_" to "_", "#" to "#",
)

private val BIG_OPS = mapOf(
    "sum" to ("∑" to false),
    "prod" to ("∏" to false),
    "coprod" to ("∐" to false),
    "int" to ("∫" to false),
    "iint" to ("∬" to false),
    "iiint" to ("∭" to false),
    "oint" to ("∮" to false),
    "bigcup" to ("⋃" to false),
    "bigcap" to ("⋂" to false),
    "bigoplus" to ("⨁" to false),
    "bigotimes" to ("⨂" to false),
    "lim" to ("lim" to true),
    "limsup" to ("lim sup" to true),
    "liminf" to ("lim inf" to true),
    "max" to ("max" to true),
    "min" to ("min" to true),
    "sup" to ("sup" to true),
    "inf" to ("inf" to true),
    "arg" to ("arg" to true),
    "argmin" to ("arg min" to true),
    "argmax" to ("arg max" to true),
)

private val NAMED_FUNCTIONS = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan",
    "sinh", "cosh", "tanh", "coth", "log", "ln", "lg", "exp", "det", "dim",
    "ker", "rank", "tr", "gcd", "lcm", "mod", "bmod", "pmod", "sgn", "deg",
)

private val BLACKBOARD_MAP = mapOf(
    'N' to "ℕ", 'Z' to "ℤ", 'Q' to "ℚ", 'R' to "ℝ", 'C' to "ℂ", 'P' to "ℙ", 'E' to "𝔼", 'F' to "𝔽",
)

private val SUPERSCRIPT_UNICODE = mapOf(
    '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
    '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
    '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
    'n' to 'ⁿ', 'i' to 'ⁱ',
)

private val SUBSCRIPT_UNICODE = mapOf(
    '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
    '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
    '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
    'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'j' to 'ⱼ', 'k' to 'ₖ',
    'm' to 'ₘ', 'n' to 'ₙ', 'o' to 'ₒ', 'p' to 'ₚ', 'r' to 'ᵣ',
    's' to 'ₛ', 't' to 'ₜ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ',
)

private class LatexParser(private val src: String) {
    private var pos = 0

    fun parse(): MathNode = parseSequence(stopAt = emptySet())

    private fun skipSpaces() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun parseSequence(stopAt: Set<String>): MathNode {
        val items = mutableListOf<MathNode>()
        while (pos < src.length) {
            skipSpaces()
            if (pos >= src.length) break
            val ch = src[pos]
            if (ch == '}' && "}" in stopAt) break
            if (ch == ']' && "]" in stopAt) break
            if (ch == '&' && "&" in stopAt) break
            if (src.startsWith("""\\""", pos) && """\\""" in stopAt) break
            if (src.startsWith("""\right""", pos) && """\right""" in stopAt) break
            if (src.startsWith("""\end""", pos) && """\end""" in stopAt) break

            val atom = parseAtom() ?: break
            var sub: MathNode? = null
            var sup: MathNode? = null
            while (pos < src.length) {
                skipSpaces()
                when {
                    pos < src.length && src[pos] == '_' && sub == null -> {
                        pos++
                        sub = parseSingleArg()
                    }
                    pos < src.length && src[pos] == '^' && sup == null -> {
                        pos++
                        sup = parseSingleArg()
                    }
                    else -> break
                }
            }
            if (sub != null || sup != null) {
                if (atom is MathNode.BigOp) {
                    items.add(atom.copy(sub = sub ?: atom.sub, sup = sup ?: atom.sup))
                } else {
                    items.add(MathNode.Script(atom, sub, sup))
                }
            } else {
                items.add(atom)
            }
        }
        return when (items.size) {
            0 -> MathNode.Row(emptyList())
            1 -> items[0]
            else -> MathNode.Row(items)
        }
    }

    private fun parseSingleArg(): MathNode {
        skipSpaces()
        if (pos >= src.length) return MathNode.Row(emptyList())
        if (src[pos] == '{') {
            pos++
            val inner = parseSequence(setOf("}"))
            if (pos < src.length && src[pos] == '}') pos++
            return inner
        }
        return parseAtom() ?: MathNode.Row(emptyList())
    }

    private fun parseOptionalBracketArg(): MathNode? {
        skipSpaces()
        if (pos >= src.length || src[pos] != '[') return null
        pos++
        val inner = parseSequence(setOf("]"))
        if (pos < src.length && src[pos] == ']') pos++
        return inner
    }

    private fun readCommandName(): String {
        if (pos >= src.length) return ""
        val first = src[pos]
        if (!first.isLetter()) {
            pos++
            return first.toString()
        }
        val start = pos
        while (pos < src.length && src[pos].isLetter()) pos++
        return src.substring(start, pos)
    }

    private fun readRawBraceArg(): String {
        skipSpaces()
        if (pos >= src.length || src[pos] != '{') return ""
        pos++
        val start = pos
        var depth = 1
        while (pos < src.length && depth > 0) {
            when (src[pos]) {
                '\\' -> pos += 2
                '{' -> { depth++; pos++ }
                '}' -> { depth--; if (depth > 0) pos++ }
                else -> pos++
            }
        }
        val result = src.substring(start, minOf(pos, src.length))
        if (pos < src.length && src[pos] == '}') pos++
        return result
    }

    private fun parseDelimiterToken(): String {
        skipSpaces()
        if (pos >= src.length) return ""
        if (src[pos] == '\\') {
            pos++
            val name = readCommandName()
            return when (name) {
                "{" -> "{"
                "}" -> "}"
                "|", "Vert" -> "‖"
                "langle" -> "⟨"
                "rangle" -> "⟩"
                "lfloor" -> "⌊"
                "rfloor" -> "⌋"
                "lceil" -> "⌈"
                "rceil" -> "⌉"
                "." -> ""
                else -> GREEK_AND_SYMBOLS[name] ?: name
            }
        }
        val ch = src[pos++]
        return if (ch == '.') "" else ch.toString()
    }

    private fun parseAtom(): MathNode? {
        skipSpaces()
        if (pos >= src.length) return null
        val ch = src[pos]
        if (ch == '{') {
            pos++
            val inner = parseSequence(setOf("}"))
            if (pos < src.length && src[pos] == '}') pos++
            return inner
        }
        if (ch == '\\') {
            pos++
            val cmd = readCommandName()
            return when (cmd) {
                "" -> null
                ",", ":", " " -> MathNode.Space(0.18f)
                ";" -> MathNode.Space(0.28f)
                "!" -> MathNode.Space(0f)
                "quad" -> MathNode.Space(0.9f)
                "qquad" -> MathNode.Space(1.6f)
                "\\" -> MathNode.Space(0.4f)
                "frac", "dfrac", "tfrac", "cfrac" -> {
                    val num = parseSingleArg()
                    val den = parseSingleArg()
                    MathNode.Frac(num, den)
                }
                "binom", "dbinom", "tbinom" -> {
                    val top = parseSingleArg()
                    val bottom = parseSingleArg()
                    MathNode.Binom(top, bottom)
                }
                "sqrt" -> {
                    val index = parseOptionalBracketArg()
                    val radicand = parseSingleArg()
                    MathNode.Sqrt(index, radicand)
                }
                "left" -> {
                    val left = parseDelimiterToken()
                    val content = parseSequence(setOf("""\right"""))
                    val right = if (src.startsWith("""\right""", pos)) {
                        pos += 6
                        parseDelimiterToken()
                    } else ""
                    MathNode.Delimited(left, content, right)
                }
                "right" -> MathNode.Row(emptyList())
                "text", "textrm", "textup", "mbox" -> MathNode.TextRun(readRawBraceArg())
                "operatorname" -> MathNode.TextRun(readRawBraceArg())
                "mathrm" -> MathNode.Styled(MathFontStyle.Roman, parseSingleArg())
                "mathbf", "boldsymbol", "bm" -> MathNode.Styled(MathFontStyle.Bold, parseSingleArg())
                "mathit" -> MathNode.Styled(MathFontStyle.Italic, parseSingleArg())
                "mathtt" -> MathNode.Styled(MathFontStyle.Monospace, parseSingleArg())
                "mathbb" -> MathNode.Styled(MathFontStyle.Blackboard, parseSingleArg())
                "mathcal", "mathscr", "mathfrak" -> MathNode.Styled(MathFontStyle.Calligraphic, parseSingleArg())
                "hat", "widehat" -> MathNode.Accent("̂", parseSingleArg())
                "tilde", "widetilde" -> MathNode.Accent("̃", parseSingleArg())
                "bar" -> MathNode.Accent("¯", parseSingleArg())
                "vec", "overrightarrow" -> MathNode.Accent("→", parseSingleArg())
                "dot" -> MathNode.Accent("˙", parseSingleArg())
                "ddot" -> MathNode.Accent("¨", parseSingleArg())
                "overline" -> MathNode.OverUnderline(parseSingleArg(), over = true)
                "underline" -> MathNode.OverUnderline(parseSingleArg(), over = false)
                "begin" -> parseEnvironment()
                "displaystyle", "textstyle", "scriptstyle", "limits", "nolimits", "big", "Big", "bigg", "Bigg" -> parseAtom()
                in BIG_OPS -> {
                    val (sym, isText) = BIG_OPS.getValue(cmd)
                    MathNode.BigOp(sym, null, null, isText)
                }
                in NAMED_FUNCTIONS -> MathNode.TextRun(cmd)
                in GREEK_AND_SYMBOLS -> MathNode.Symbol(GREEK_AND_SYMBOLS.getValue(cmd), italic = cmd[0].isLowerCase() && GREEK_AND_SYMBOLS.getValue(cmd)[0] in 'α'..'ω')
                else -> MathNode.Symbol("\\$cmd", italic = false)
            }
        }
        pos++
        return when {
            ch.isLetter() -> MathNode.Symbol(ch.toString(), italic = true)
            ch == '-' -> MathNode.Symbol("−", italic = false)
            ch == '*' -> MathNode.Symbol("∗", italic = false)
            ch == '\'' -> MathNode.Symbol("′", italic = false)
            else -> MathNode.Symbol(ch.toString(), italic = false)
        }
    }

    private fun parseEnvironment(): MathNode {
        val env = readRawBraceArg().trim()
        val rows = mutableListOf<List<MathNode>>()
        var currentRow = mutableListOf<MathNode>()
        // Consume optional column spec for array environment
        if (env == "array") {
            readRawBraceArg()
        }
        while (pos < src.length) {
            skipSpaces()
            if (src.startsWith("""\end""", pos)) {
                pos += 4
                readRawBraceArg()
                break
            }
            val cell = parseSequence(setOf("&", """\\""", """\end"""))
            currentRow.add(cell)
            skipSpaces()
            when {
                pos < src.length && src[pos] == '&' -> pos++
                src.startsWith("""\\""", pos) -> {
                    pos += 2
                    // Skip optional vertical spacing like \\[4pt]
                    skipSpaces()
                    if (pos < src.length && src[pos] == '[') {
                        val end = src.indexOf(']', pos + 1)
                        if (end > pos) pos = end + 1
                    }
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                }
            }
        }
        if (currentRow.isNotEmpty()) rows.add(currentRow)
        return MathNode.Matrix(env, rows)
    }
}

internal fun parseLatex(latex: String): MathNode = LatexParser(latex.trim()).parse()

internal fun MathNode.isStructural(): Boolean = when (this) {
    is MathNode.Frac, is MathNode.Binom, is MathNode.Sqrt, is MathNode.Matrix, is MathNode.OverUnderline, is MathNode.Accent -> true
    is MathNode.BigOp -> sub != null || sup != null
    is MathNode.Script -> (sub != null && !sub.isSimpleScript(SUPERSCRIPT_UNICODE, SUBSCRIPT_UNICODE, isSup = false)) ||
        (sup != null && !sup.isSimpleScript(SUPERSCRIPT_UNICODE, SUBSCRIPT_UNICODE, isSup = true)) ||
        base.isStructural()
    is MathNode.Delimited -> content.isStructural()
    is MathNode.Styled -> content.isStructural()
    is MathNode.Row -> items.any { it.isStructural() }
    is MathNode.Symbol, is MathNode.TextRun, is MathNode.Space -> false
}

private fun MathNode.isSimpleScript(
    supMap: Map<Char, Char>,
    subMap: Map<Char, Char>,
    isSup: Boolean,
): Boolean {
    val map = if (isSup) supMap else subMap
    val text = flatPlainText() ?: return false
    return text.isNotEmpty() && text.all { it in map }
}

private fun MathNode.flatPlainText(): String? = when (this) {
    is MathNode.Symbol -> text
    is MathNode.TextRun -> text
    is MathNode.Row -> {
        val parts = items.map { it.flatPlainText() ?: return null }
        parts.joinToString("")
    }
    is MathNode.Space -> " "
    else -> null
}

internal fun formatSimpleInlineMath(latex: String, baseColor: Color): AnnotatedString {
    val node = parseLatex(latex)
    return buildAnnotatedString {
        appendInlineMathNode(node, baseColor, MathFontStyle.Italic)
    }
}

private fun AnnotatedString.Builder.appendInlineMathNode(
    node: MathNode,
    color: Color,
    inherited: MathFontStyle,
) {
    when (node) {
        is MathNode.Row -> node.items.forEach { appendInlineMathNode(it, color, inherited) }
        is MathNode.Space -> if (node.em > 0f) append(" ")
        is MathNode.Symbol -> {
            val mapped = if (inherited == MathFontStyle.Blackboard) {
                node.text.map { BLACKBOARD_MAP[it] ?: it.toString() }.joinToString("")
            } else node.text
            val style = SpanStyle(
                color = color,
                fontStyle = if (node.italic && inherited != MathFontStyle.Roman) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (node.bold || inherited == MathFontStyle.Bold) FontWeight.Bold else FontWeight.Normal,
                fontFamily = if (inherited == MathFontStyle.Roman || inherited == MathFontStyle.Monospace) {
                    if (inherited == MathFontStyle.Monospace) FontFamily.Monospace else FontFamily.Serif
                } else FontFamily.Serif,
            )
            pushStyle(style)
            append(mapped)
            pop()
        }
        is MathNode.TextRun -> {
            pushStyle(SpanStyle(
                color = color,
                fontWeight = if (node.bold || inherited == MathFontStyle.Bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (node.italic) FontStyle.Italic else FontStyle.Normal,
                fontFamily = if (node.mono) FontFamily.Monospace else FontFamily.SansSerif,
            ))
            append(node.text)
            pop()
        }
        is MathNode.Styled -> appendInlineMathNode(node.content, color, node.style)
        is MathNode.Script -> {
            appendInlineMathNode(node.base, color, inherited)
            node.sub?.let { sub ->
                val raw = sub.flatPlainText()
                if (raw != null && raw.all { it in SUBSCRIPT_UNICODE }) {
                    append(raw.map { SUBSCRIPT_UNICODE[it]!! }.joinToString(""))
                } else {
                    append("_")
                    appendInlineMathNode(sub, color, inherited)
                }
            }
            node.sup?.let { sup ->
                val raw = sup.flatPlainText()
                if (raw != null && raw.all { it in SUPERSCRIPT_UNICODE }) {
                    append(raw.map { SUPERSCRIPT_UNICODE[it]!! }.joinToString(""))
                } else {
                    append("^")
                    appendInlineMathNode(sup, color, inherited)
                }
            }
        }
        is MathNode.BigOp -> {
            pushStyle(SpanStyle(color = color, fontFamily = if (node.isTextOp) FontFamily.SansSerif else FontFamily.Serif))
            append(node.op)
            pop()
        }
        is MathNode.Delimited -> {
            append(node.left)
            appendInlineMathNode(node.content, color, inherited)
            append(node.right)
        }
        is MathNode.Frac -> {
            append("(")
            appendInlineMathNode(node.num, color, inherited)
            append(")/(")
            appendInlineMathNode(node.den, color, inherited)
            append(")")
        }
        is MathNode.Binom -> {
            append("C(")
            appendInlineMathNode(node.top, color, inherited)
            append(", ")
            appendInlineMathNode(node.bottom, color, inherited)
            append(")")
        }
        is MathNode.Sqrt -> {
            node.index?.let {
                val raw = it.flatPlainText()
                if (raw != null && raw.all { c -> c in SUPERSCRIPT_UNICODE }) {
                    append(raw.map { c -> SUPERSCRIPT_UNICODE[c]!! }.joinToString(""))
                }
            }
            append("√(")
            appendInlineMathNode(node.radicand, color, inherited)
            append(")")
        }
        is MathNode.Accent -> {
            appendInlineMathNode(node.content, color, inherited)
            append(node.accent)
        }
        is MathNode.OverUnderline -> appendInlineMathNode(node.content, color, inherited)
        is MathNode.Matrix -> {
            append("[")
            node.rows.forEachIndexed { r, row ->
                if (r > 0) append("; ")
                row.forEachIndexed { c, cell ->
                    if (c > 0) append(", ")
                    appendInlineMathNode(cell, color, inherited)
                }
            }
            append("]")
        }
    }
}

@Composable
internal fun MathExpression(
    latex: String,
    color: Color,
    fontSize: TextUnit,
    displayMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val ast = remember(latex) { parseLatex(latex) }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        RenderMathNode(ast, color, fontSize, displayMode, inheritedStyle = MathFontStyle.Italic)
    }
}

@Composable
private fun RenderMathNode(
    node: MathNode,
    color: Color,
    fontSize: TextUnit,
    displayMode: Boolean,
    inheritedStyle: MathFontStyle,
) {
    val density = LocalDensity.current
    when (node) {
        is MathNode.Row -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                node.items.forEach { child ->
                    RenderMathNode(child, color, fontSize, displayMode, inheritedStyle)
                }
            }
        }
        is MathNode.Space -> {
            val widthDp = with(density) { (fontSize.toPx() * node.em).toDp() }
            if (widthDp > 0.dp) Spacer(Modifier.width(widthDp))
        }
        is MathNode.Symbol -> {
            val text = if (inheritedStyle == MathFontStyle.Blackboard) {
                node.text.map { BLACKBOARD_MAP[it] ?: it.toString() }.joinToString("")
            } else node.text
            val padH = if (text in setOf("=", "≠", "≤", "≥", "≈", "≡", "→", "←", "↔", "⇒", "⇐", "⇔", "+", "−", "×", "÷", "±", "∈", "∉", "⊂", "⊆", "∪", "∩")) 2.5.dp else 0.dp
            Text(
                text = text,
                color = color,
                fontSize = fontSize,
                fontFamily = FontFamily.Serif,
                fontStyle = if (node.italic && inheritedStyle != MathFontStyle.Roman) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (node.bold || inheritedStyle == MathFontStyle.Bold) FontWeight.Bold else FontWeight.Normal,
                modifier = if (padH > 0.dp) Modifier.padding(horizontal = padH) else Modifier,
                softWrap = false,
            )
        }
        is MathNode.TextRun -> {
            Text(
                text = node.text,
                color = color,
                fontSize = fontSize * 0.94f,
                fontFamily = if (node.mono) FontFamily.Monospace else FontFamily.SansSerif,
                fontWeight = if (node.bold || inheritedStyle == MathFontStyle.Bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (node.italic) FontStyle.Italic else FontStyle.Normal,
                softWrap = false,
            )
        }
        is MathNode.Styled -> RenderMathNode(node.content, color, fontSize, displayMode, node.style)
        is MathNode.Frac -> {
            val innerSize = fontSize * if (displayMode) 0.88f else 0.78f
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 2.dp).width(IntrinsicSize.Max),
            ) {
                Box(Modifier.padding(horizontal = 3.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                    RenderMathNode(node.num, color, innerSize, displayMode = false, inheritedStyle)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(color.copy(alpha = 0.88f)))
                Box(Modifier.padding(horizontal = 3.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                    RenderMathNode(node.den, color, innerSize, displayMode = false, inheritedStyle)
                }
            }
        }
        is MathNode.Binom -> {
            val innerSize = fontSize * 0.82f
            MathBracketed(left = "(", right = ")", color = color) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 2.dp)) {
                    RenderMathNode(node.top, color, innerSize, displayMode = false, inheritedStyle)
                    Spacer(Modifier.height(2.dp))
                    RenderMathNode(node.bottom, color, innerSize, displayMode = false, inheritedStyle)
                }
            }
        }
        is MathNode.Sqrt -> {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(IntrinsicSize.Min)) {
                if (node.index != null) {
                    Box(Modifier.align(Alignment.Top).padding(top = 1.dp, end = 1.dp)) {
                        RenderMathNode(node.index, color, fontSize * 0.56f, displayMode = false, inheritedStyle)
                    }
                }
                Canvas(Modifier.width(10.dp).fillMaxHeight().padding(top = 1.dp, bottom = 1.dp)) {
                    val stroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val path = Path().apply {
                        moveTo(0f, size.height * 0.62f)
                        lineTo(size.width * 0.30f, size.height * 0.55f)
                        lineTo(size.width * 0.62f, size.height * 0.96f)
                        lineTo(size.width, 0f)
                    }
                    drawPath(path, color = color, style = stroke)
                }
                Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                    Box(Modifier.fillMaxWidth().height(1.25.dp).background(color))
                    Box(Modifier.padding(start = 2.dp, end = 3.dp, top = 2.dp)) {
                        RenderMathNode(node.radicand, color, fontSize, displayMode, inheritedStyle)
                    }
                }
            }
        }
        is MathNode.Script -> {
            val scriptSize = fontSize * 0.68f
            val shiftDp = with(density) { (fontSize.toPx() * 0.30f).toDp() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RenderMathNode(node.base, color, fontSize, displayMode, inheritedStyle)
                if (node.sub != null && node.sup != null) {
                    Column(verticalArrangement = Arrangement.spacedBy((-1).dp), horizontalAlignment = Alignment.Start) {
                        Box(Modifier.offset(y = (-1).dp)) {
                            RenderMathNode(node.sup, color, scriptSize, displayMode = false, inheritedStyle)
                        }
                        Box(Modifier.offset(y = 1.dp)) {
                            RenderMathNode(node.sub, color, scriptSize, displayMode = false, inheritedStyle)
                        }
                    }
                } else if (node.sup != null) {
                    Box(Modifier.offset(y = -shiftDp)) {
                        RenderMathNode(node.sup, color, scriptSize, displayMode = false, inheritedStyle)
                    }
                } else if (node.sub != null) {
                    Box(Modifier.offset(y = shiftDp * 0.72f)) {
                        RenderMathNode(node.sub, color, scriptSize, displayMode = false, inheritedStyle)
                    }
                }
            }
        }
        is MathNode.BigOp -> {
            val limitSize = fontSize * 0.64f
            if (displayMode) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 3.dp)) {
                    if (node.sup != null) {
                        RenderMathNode(node.sup, color, limitSize, displayMode = false, inheritedStyle)
                    }
                    Text(
                        text = node.op,
                        color = color,
                        fontSize = if (node.isTextOp) fontSize * 0.92f else fontSize * 1.48f,
                        fontFamily = if (node.isTextOp) FontFamily.SansSerif else FontFamily.Serif,
                        fontWeight = if (node.isTextOp) FontWeight.Medium else FontWeight.Normal,
                        lineHeight = fontSize * 1.2f,
                        softWrap = false,
                    )
                    if (node.sub != null) {
                        RenderMathNode(node.sub, color, limitSize, displayMode = false, inheritedStyle)
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 1.dp)) {
                    Text(
                        text = node.op,
                        color = color,
                        fontSize = if (node.isTextOp) fontSize * 0.92f else fontSize * 1.2f,
                        fontFamily = if (node.isTextOp) FontFamily.SansSerif else FontFamily.Serif,
                        softWrap = false,
                    )
                    if (node.sub != null || node.sup != null) {
                        Column(horizontalAlignment = Alignment.Start) {
                            node.sup?.let { RenderMathNode(it, color, limitSize, displayMode = false, inheritedStyle) }
                            node.sub?.let { RenderMathNode(it, color, limitSize, displayMode = false, inheritedStyle) }
                        }
                    }
                }
            }
        }
        is MathNode.Delimited -> {
            MathBracketed(node.left, node.right, color) {
                RenderMathNode(node.content, color, fontSize, displayMode, inheritedStyle)
            }
        }
        is MathNode.Accent -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(node.accent, color = color, fontSize = fontSize * 0.65f, lineHeight = fontSize * 0.45f)
                RenderMathNode(node.content, color, fontSize, displayMode, inheritedStyle)
            }
        }
        is MathNode.OverUnderline -> {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(IntrinsicSize.Max)) {
                if (node.over) Box(Modifier.fillMaxWidth().height(1.dp).background(color))
                Box(Modifier.padding(vertical = 1.dp)) {
                    RenderMathNode(node.content, color, fontSize, displayMode, inheritedStyle)
                }
                if (!node.over) Box(Modifier.fillMaxWidth().height(1.dp).background(color))
            }
        }
        is MathNode.Matrix -> {
            val (leftDelim, rightDelim) = when (node.env) {
                "pmatrix" -> "(" to ")"
                "bmatrix" -> "[" to "]"
                "Bmatrix" -> "{" to "}"
                "vmatrix" -> "|" to "|"
                "Vmatrix" -> "‖" to "‖"
                "cases" -> "{" to ""
                else -> "" to ""
            }
            val alignStart = node.env in setOf("cases", "aligned", "align", "align*", "gather", "equation", "equation*")
            MathBracketed(leftDelim, rightDelim, color) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    horizontalAlignment = if (alignStart) Alignment.Start else Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    node.rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (alignStart) 4.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            row.forEach { cell ->
                                RenderMathNode(cell, color, fontSize * if (node.rows.size > 2) 0.9f else 0.95f, displayMode, inheritedStyle)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MathBracketed(
    left: String,
    right: String,
    color: Color,
    content: @Composable () -> Unit,
) {
    if (left.isEmpty() && right.isEmpty()) {
        content()
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(IntrinsicSize.Min)) {
        if (left.isNotEmpty()) DelimiterGlyph(left, isLeft = true, color = color)
        Box(Modifier.padding(horizontal = 2.dp), contentAlignment = Alignment.Center) { content() }
        if (right.isNotEmpty()) DelimiterGlyph(right, isLeft = false, color = color)
    }
}

@Composable
private fun DelimiterGlyph(symbol: String, isLeft: Boolean, color: Color) {
    Canvas(Modifier.width(if (symbol == "‖") 7.dp else 6.dp).fillMaxHeight().padding(vertical = 1.dp)) {
        val stroke = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        when (symbol) {
            "(" -> drawPath(Path().apply {
                moveTo(w * 0.85f, 0f)
                quadraticTo(w * 0.05f, h * 0.5f, w * 0.85f, h)
            }, color, style = stroke)
            ")" -> drawPath(Path().apply {
                moveTo(w * 0.15f, 0f)
                quadraticTo(w * 0.95f, h * 0.5f, w * 0.15f, h)
            }, color, style = stroke)
            "[" -> drawPath(Path().apply {
                moveTo(w * 0.9f, 0f); lineTo(w * 0.2f, 0f); lineTo(w * 0.2f, h); lineTo(w * 0.9f, h)
            }, color, style = stroke)
            "]" -> drawPath(Path().apply {
                moveTo(w * 0.1f, 0f); lineTo(w * 0.8f, 0f); lineTo(w * 0.8f, h); lineTo(w * 0.1f, h)
            }, color, style = stroke)
            "|" -> drawLine(color, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 1.25.dp.toPx())
            "‖" -> {
                drawLine(color, Offset(w * 0.3f, 0f), Offset(w * 0.3f, h), strokeWidth = 1.15.dp.toPx())
                drawLine(color, Offset(w * 0.7f, 0f), Offset(w * 0.7f, h), strokeWidth = 1.15.dp.toPx())
            }
            "{" -> drawPath(Path().apply {
                moveTo(w * 0.9f, 0f)
                quadraticTo(w * 0.45f, 0f, w * 0.45f, h * 0.36f)
                quadraticTo(w * 0.45f, h * 0.5f, w * 0.1f, h * 0.5f)
                quadraticTo(w * 0.45f, h * 0.5f, w * 0.45f, h * 0.64f)
                quadraticTo(w * 0.45f, h, w * 0.9f, h)
            }, color, style = stroke)
            "}" -> drawPath(Path().apply {
                moveTo(w * 0.1f, 0f)
                quadraticTo(w * 0.55f, 0f, w * 0.55f, h * 0.36f)
                quadraticTo(w * 0.55f, h * 0.5f, w * 0.9f, h * 0.5f)
                quadraticTo(w * 0.55f, h * 0.5f, w * 0.55f, h * 0.64f)
                quadraticTo(w * 0.55f, h, w * 0.1f, h)
            }, color, style = stroke)
            "⟨" -> drawPath(Path().apply {
                moveTo(w * 0.85f, 0f); lineTo(w * 0.15f, h * 0.5f); lineTo(w * 0.85f, h)
            }, color, style = stroke)
            "⟩" -> drawPath(Path().apply {
                moveTo(w * 0.15f, 0f); lineTo(w * 0.85f, h * 0.5f); lineTo(w * 0.15f, h)
            }, color, style = stroke)
            else -> if (isLeft) drawLine(color, Offset(w * 0.5f, 0f), Offset(w * 0.5f, h), strokeWidth = 1.2.dp.toPx())
        }
    }
}

internal fun hasStructuralLatex(latex: String): Boolean = parseLatex(latex).isStructural()
