package dev.parth.tasks.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Renders the small subset of inline markdown that Obsidian task lines use:
 *
 *     **bold**  *italic*  `code`  ~~strike~~  [[wiki link]]  [[target|alias]]
 *
 * Everything is parsed into a single [AnnotatedString]; no external library.
 * Unmatched markers are left as plain text.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified
) {
    val styles = MarkdownStyles(
        bold = SpanStyle(fontWeight = FontWeight.SemiBold),
        italic = SpanStyle(fontStyle = FontStyle.Italic),
        strike = SpanStyle(textDecoration = TextDecoration.LineThrough),
        code = SpanStyle(
            fontFamily = FontFamily.Monospace,
            background = MaterialTheme.colorScheme.surfaceVariant,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        wiki = SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline
        )
    )
    val annotated = remember(text, styles) { parseMarkdown(text, styles) }
    Text(text = annotated, modifier = modifier, style = style, color = color)
}

/** True when [text] contains anything [MarkdownText] would render differently. */
fun hasInlineMarkdown(text: String): Boolean =
    text.contains("**") || text.contains("~~") || text.contains('`') || text.contains("[[") ||
        ITALIC.containsMatchIn(text)

private val ITALIC = Regex("""(?<!\*)\*[^*\n]+?\*(?!\*)""")

/** Markers in the order they are tried; longer markers win ties at the same index. */
private val MARKERS = listOf("[[", "**", "~~", "`", "*")

private data class MarkdownStyles(
    val bold: SpanStyle,
    val italic: SpanStyle,
    val strike: SpanStyle,
    val code: SpanStyle,
    val wiki: SpanStyle
)

private data class MarkerHit(val index: Int, val token: String)

private fun parseMarkdown(text: String, styles: MarkdownStyles): AnnotatedString =
    buildAnnotatedString { appendMarkdown(text, styles) }

private fun nextMarker(text: String, from: Int): MarkerHit? {
    var best: MarkerHit? = null
    for (token in MARKERS) {
        val index = text.indexOf(token, from)
        if (index < 0) continue
        val current = best
        if (current == null || index < current.index ||
            (index == current.index && token.length > current.token.length)
        ) {
            best = MarkerHit(index, token)
        }
    }
    return best
}

/**
 * Finds the closing marker for [token]. A single `*` never closes on a star that
 * is part of a `**` pair, so bold is not chopped in half by italic parsing.
 */
private fun closingMarker(text: String, from: Int, token: String): Int {
    if (token != "*") return text.indexOf(token, from)
    var search = from
    while (search < text.length) {
        val index = text.indexOf('*', search)
        if (index < 0) return -1
        val partOfPair = (index > 0 && text[index - 1] == '*') ||
            (index + 1 < text.length && text[index + 1] == '*')
        if (!partOfPair) return index
        search = index + 1
    }
    return -1
}

private fun AnnotatedString.Builder.appendMarkdown(text: String, styles: MarkdownStyles) {
    var cursor = 0
    while (cursor < text.length) {
        val hit = nextMarker(text, cursor)
        if (hit == null) {
            append(text.substring(cursor))
            return
        }
        if (hit.index > cursor) append(text.substring(cursor, hit.index))

        val start = hit.index + hit.token.length
        if (hit.token == "`" || hit.token == "[[") {
            val closeToken = if (hit.token == "`") "`" else "]]"
            val close = text.indexOf(closeToken, start)
            if (close < 0) {
                append(text.substring(hit.index))
                return
            }
            val inner = text.substring(start, close)
            if (hit.token == "`") {
                pushStyle(styles.code)
                append(inner)
                pop()
            } else {
                val target = inner.substringBefore('|').trim()
                val label = inner.substringAfter('|', target).trim().ifEmpty { target }
                pushStyle(styles.wiki)
                append(label)
                pop()
            }
            cursor = close + closeToken.length
        } else {
            val close = closingMarker(text, start, hit.token)
            if (close < 0) {
                // Not a pair: keep the marker literal and move past it.
                append(hit.token)
                cursor = start
            } else {
                val style = when (hit.token) {
                    "**" -> styles.bold
                    "~~" -> styles.strike
                    else -> styles.italic
                }
                pushStyle(style)
                appendMarkdown(text.substring(start, close), styles)
                pop()
                cursor = close + hit.token.length
            }
        }
    }
}
