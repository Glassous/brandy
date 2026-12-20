package com.glassous.brandy.ui.components.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle

private val C_STYLE_LANGUAGES = setOf(
    "kt", "kotlin", "java", "js", "jsx", "ts", "tsx", "javascript", "typescript",
    "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "csharp", "go", "golang", "rs", "rust",
    "swift", "dart", "php", "scala", "groovy", "css", "scss", "json", "jsonc",
)

private val HASH_COMMENT_LANGUAGES = setOf(
    "py", "python", "sh", "bash", "zsh", "shell", "yaml", "yml", "toml", "ini", "conf",
    "properties", "ps1", "powershell", "rb", "ruby", "r", "makefile", "dockerfile",
)

private val COMMON_KEYWORDS = setOf(
    "abstract", "as", "async", "await", "break", "by", "case", "catch", "class", "companion",
    "const", "constructor", "continue", "data", "def", "default", "defer", "do", "echo", "elif",
    "else", "enum", "export", "extends", "extern", "false", "final", "finally", "fn", "for",
    "from", "fun", "func", "function", "get", "go", "if", "impl", "implements", "import", "in",
    "init", "inline", "interface", "internal", "is", "lambda", "lateinit", "let", "loop", "match",
    "mod", "mut", "namespace", "new", "nil", "none", "None", "not", "null", "object", "open",
    "operator", "or", "override", "package", "pass", "private", "protected", "pub", "public",
    "range", "readonly", "return", "sealed", "select", "self", "set", "static", "struct", "super",
    "suspend", "switch", "this", "throw", "throws", "trait", "true", "True", "False", "try",
    "type", "typealias", "typeof", "undefined", "unsafe", "use", "using", "val", "var", "void",
    "when", "where", "while", "with", "yield", "SELECT", "FROM", "WHERE", "INSERT", "INTO",
    "UPDATE", "DELETE", "CREATE", "TABLE", "INDEX", "JOIN", "LEFT", "RIGHT", "INNER", "ON",
    "AND", "OR", "NOT", "ORDER", "BY", "GROUP", "LIMIT", "AS", "VALUES", "SET", "DROP", "ALTER",
)

private data class SyntaxPalette(
    val text: Color,
    val keyword: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val type: Color,
    val annotation: Color,
    val tag: Color,
)

private val DarkSyntax = SyntaxPalette(
    text = Color(0xFFE2E6F0),
    keyword = Color(0xFFC792EA),
    string = Color(0xFF9CCC65),
    number = Color(0xFFF78C6C),
    comment = Color(0xFF7D8597),
    type = Color(0xFF82AAFF),
    annotation = Color(0xFFFFCB6B),
    tag = Color(0xFF64B5F6),
)

private val LightSyntax = SyntaxPalette(
    text = Color(0xFF1F2328),
    keyword = Color(0xFF8250DF),
    string = Color(0xFF1A7F37),
    number = Color(0xFFBC4C00),
    comment = Color(0xFF6E7781),
    type = Color(0xFF0550AE),
    annotation = Color(0xFF9A6700),
    tag = Color(0xFF116329),
)

internal fun highlightCode(code: String, language: String, isDark: Boolean): AnnotatedString {
    val lang = language.lowercase()
    val palette = if (isDark) DarkSyntax else LightSyntax
    if (lang.isBlank() || lang == "text" || lang == "txt" || lang == "plain") {
        return AnnotatedString(code, spanStyle = SpanStyle(color = palette.text))
    }
    val hasCStyle = lang in C_STYLE_LANGUAGES
    val hasHashComment = lang in HASH_COMMENT_LANGUAGES
    val isSql = lang == "sql"
    val isMarkup = lang in setOf("html", "htm", "xml", "svg")
    val isJson = lang == "json" || lang == "jsonc"

    return buildAnnotatedString {
        append(code)
        addStyle(SpanStyle(color = palette.text), 0, code.length)

        var i = 0
        val n = code.length
        while (i < n) {
            val ch = code[i]

            // Line comments
            if (hasCStyle && ch == '/' && i + 1 < n && code[i + 1] == '/') {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            if (isSql && ch == '-' && i + 1 < n && code[i + 1] == '-') {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }
            if (hasHashComment && ch == '#') {
                val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }

            // Block comments /* ... */
            if ((hasCStyle || isSql) && ch == '/' && i + 1 < n && code[i + 1] == '*') {
                val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }

            // XML/HTML comments <!-- ... -->
            if (isMarkup && code.startsWith("<!--", i)) {
                val end = code.indexOf("-->", i + 4).let { if (it < 0) n else it + 3 }
                addStyle(SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic), i, end)
                i = end
                continue
            }

            // XML/HTML tags
            if (isMarkup && ch == '<') {
                var j = i + 1
                if (j < n && code[j] == '/') j++
                val tagStart = j
                while (j < n && (code[j].isLetterOrDigit() || code[j] in "-_:")) j++
                if (j > tagStart) {
                    addStyle(SpanStyle(color = palette.tag), tagStart, j)
                }
                i = j
                continue
            }

            // Strings (double, single, backtick templates)
            if (ch == '"' || ch == '\'' || (ch == '`' && hasCStyle)) {
                val isTriple = (ch == '"' || ch == '\'') && i + 2 < n && code[i + 1] == ch && code[i + 2] == ch
                val end = if (isTriple) {
                    code.indexOf(ch.toString().repeat(3), i + 3).let { if (it < 0) n else it + 3 }
                } else {
                    var j = i + 1
                    while (j < n) {
                        if (code[j] == '\\') { j += 2; continue }
                        if (code[j] == ch) { j++; break }
                        if (code[j] == '\n' && ch != '`') break
                        j++
                    }
                    minOf(j, n)
                }
                val isJsonKey = if (isJson && ch == '"') {
                    var k = end
                    while (k < n && code[k] in " \t") k++
                    k < n && code[k] == ':'
                } else false
                addStyle(SpanStyle(color = if (isJsonKey) palette.type else palette.string), i, end)
                i = end
                continue
            }

            // Annotations / decorators (@Override, @Composable)
            if (ch == '@' && i + 1 < n && code[i + 1].isLetter()) {
                var j = i + 2
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                addStyle(SpanStyle(color = palette.annotation), i, j)
                i = j
                continue
            }

            // Numbers
            if (ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit() && code[i - 1] != '_')) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] in "._")) j++
                addStyle(SpanStyle(color = palette.number), i, j)
                i = j
                continue
            }

            // Identifiers / keywords / PascalCase types
            if (ch.isLetter() || ch == '_') {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                val word = code.substring(i, j)
                when {
                    word in COMMON_KEYWORDS || (isSql && word.uppercase() in COMMON_KEYWORDS) ->
                        addStyle(SpanStyle(color = palette.keyword), i, j)
                    word[0].isUpperCase() && word.any { it.isLowerCase() } ->
                        addStyle(SpanStyle(color = palette.type), i, j)
                }
                i = j
                continue
            }

            i++
        }
    }
}
