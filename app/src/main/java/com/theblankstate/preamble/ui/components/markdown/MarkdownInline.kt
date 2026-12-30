package com.theblankstate.preamble.ui.components.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** Colours and metrics the inline renderer needs, resolved once from the theme. */
data class MarkdownInlineStyle(
    val codeBackground: Color,
    val codeColor: Color,
    val linkColor: Color,
    val codeFontSize: TextUnit = 13.sp,
)

/**
 * Converts a single logical line of markdown into a styled [AnnotatedString].
 *
 * Emphasis is parsed recursively, so `**bold with `code` and *italics***` keeps
 * every layer. Unterminated delimiters are rendered as the styled remainder
 * rather than leaking raw asterisks, which is what a half-streamed response
 * looks like. Links become real [LinkAnnotation.Url] annotations so they open on
 * tap and survive being inside a SelectionContainer.
 */
object MarkdownInline {

    private val BARE_URL = Regex("""^(https?://|www\.)[^\s<>()\[\]{}"']+""")
    private val HTML_TAG = Regex("""^</?([A-Za-z][A-Za-z0-9]*)(\s[^<>]*)?/?>""")

    private val ENTITIES = mapOf(
        "&nbsp;" to "\u00A0", "&amp;" to "&", "&lt;" to "<", "&gt;" to ">",
        "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&hellip;" to "…",
        "&mdash;" to "—", "&ndash;" to "–", "&rsquo;" to "’", "&lsquo;" to "‘",
        "&ldquo;" to "“", "&rdquo;" to "”", "&times;" to "×", "&middot;" to "·",
        "&check;" to "✓", "&bull;" to "•",
    )

    fun render(text: String, style: MarkdownInlineStyle): AnnotatedString =
        buildAnnotatedString { appendInline(text, style, depth = 0) }

    private fun AnnotatedString.Builder.appendInline(
        text: String,
        style: MarkdownInlineStyle,
        depth: Int,
    ) {
        // Guard against pathological nesting in malformed input.
        if (depth > 6) {
            append(text)
            return
        }

        var i = 0
        while (i < text.length) {
            val rest = text.length - i

            // ── Backslash escape ──────────────────────────────────────────
            if (text[i] == '\\' && rest > 1 && !text[i + 1].isLetterOrDigit()) {
                append(text[i + 1])
                i += 2
                continue
            }

            // ── HTML entity ───────────────────────────────────────────────
            if (text[i] == '&') {
                val entity = ENTITIES.keys.firstOrNull { text.startsWith(it, i, ignoreCase = true) }
                if (entity != null) {
                    append(ENTITIES.getValue(entity))
                    i += entity.length
                    continue
                }
            }

            // ── Code span: a run of backticks closes on an equal run ───────
            if (text[i] == '`') {
                val run = text.drop(i).takeWhile { it == '`' }.length
                val fence = "`".repeat(run)
                val close = text.indexOf(fence, i + run)
                val inner: String
                if (close > 0) {
                    inner = text.substring(i + run, close)
                    i = close + run
                } else {
                    inner = text.substring(i + run)
                    i = text.length
                }
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = style.codeFontSize,
                        background = style.codeBackground,
                        color = style.codeColor,
                    )
                ) { append(inner.trim(' ')) }
                continue
            }

            // ── Image: rendered as its alt text plus a link to the source ──
            if (text.startsWith("![", i)) {
                val link = readLink(text, i + 1)
                if (link != null) {
                    appendLink(
                        label = link.label.ifBlank { "image" },
                        url = link.url,
                        style = style,
                        prefix = "\uD83D\uDDBC" + " ", // framed picture (an emoji, not text)
                    )
                    i = link.end
                    continue
                }
            }

            // ── Link ──────────────────────────────────────────────────────
            if (text[i] == '[') {
                val link = readLink(text, i)
                if (link != null) {
                    appendLink(link.label, link.url, style)
                    i = link.end
                    continue
                }
            }

            // ── Autolink <https://...> ────────────────────────────────────
            if (text[i] == '<') {
                val close = text.indexOf('>', i + 1)
                val inside = if (close > i) text.substring(i + 1, close) else ""
                if (close > i && (inside.startsWith("http://") || inside.startsWith("https://"))) {
                    appendLink(inside, inside, style)
                    i = close + 1
                    continue
                }
                // Strip inert inline HTML so tags never show up as literal text.
                val tag = HTML_TAG.find(text.substring(i))
                if (tag != null) {
                    if (tag.groupValues[1].lowercase() in setOf("br", "p", "hr")) append(' ')
                    i += tag.value.length
                    continue
                }
            }

            // ── Bare URL ──────────────────────────────────────────────────
            if (text[i] == 'h' || text[i] == 'w') {
                val bare = BARE_URL.find(text.substring(i))
                if (bare != null) {
                    val raw = bare.value.trimEnd('.', ',', ';', ':', '!', '?')
                    val href = if (raw.startsWith("www.")) "https://$raw" else raw
                    appendLink(raw, href, style)
                    i += raw.length
                    continue
                }
            }

            // ── Strikethrough ─────────────────────────────────────────────
            if (text.startsWith("~~", i)) {
                val span = readDelimited(text, i, "~~")
                withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                    appendInline(span.content, style, depth + 1)
                }
                i = span.end
                continue
            }

            // ── Bold + italic ─────────────────────────────────────────────
            if (text.startsWith("***", i) || text.startsWith("___", i)) {
                val delim = text.substring(i, i + 3)
                val span = readDelimited(text, i, delim)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                    appendInline(span.content, style, depth + 1)
                }
                i = span.end
                continue
            }

            // ── Bold ──────────────────────────────────────────────────────
            if (text.startsWith("**", i) || text.startsWith("__", i)) {
                val delim = text.substring(i, i + 2)
                val span = readDelimited(text, i, delim)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    appendInline(span.content, style, depth + 1)
                }
                i = span.end
                continue
            }

            // ── Italic ────────────────────────────────────────────────────
            val char = text[i]
            if (char == '*' || char == '_') {
                // `snake_case_name` must not become italics, so `_` only opens an
                // emphasis run at a word boundary.
                val boundaryOk = char == '*' || (i == 0 || !text[i - 1].isLetterOrDigit())
                val opensRun = rest > 1 && !text[i + 1].isWhitespace() && boundaryOk
                if (opensRun) {
                    val close = findClosing(text, i + 1, char)
                    if (close > i + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            appendInline(text.substring(i + 1, close), style, depth + 1)
                        }
                        i = close + 1
                        continue
                    }
                }
                // A lone delimiter: drop it when it is clearly orphaned, otherwise
                // keep it (maths, filenames, emphasis the model never closed).
                val orphan = i == text.length - 1 ||
                    text[i + 1].isWhitespace() ||
                    (i > 0 && text[i - 1].isWhitespace() && char == '*')
                if (!orphan) append(char)
                i++
                continue
            }

            append(char)
            i++
        }
    }

    private fun AnnotatedString.Builder.appendLink(
        label: String,
        url: String,
        style: MarkdownInlineStyle,
        prefix: String = "",
    ) {
        val annotation = LinkAnnotation.Url(
            url = url,
            styles = TextLinkStyles(
                style = SpanStyle(
                    color = style.linkColor,
                    textDecoration = TextDecoration.Underline,
                ),
            ),
        )
        withLink(annotation) {
            if (prefix.isNotEmpty()) append(prefix)
            appendInline(label, style, depth = 5)
        }
    }

    private class Delimited(val content: String, val end: Int)

    /**
     * Reads `delim`...`delim`. When the closing delimiter never arrives the rest
     * of the line is treated as the span's content so streaming text still gets
     * styled instead of showing raw markers.
     */
    private fun readDelimited(text: String, start: Int, delim: String): Delimited {
        val from = start + delim.length
        val close = text.indexOf(delim, from)
        return if (close > from) {
            Delimited(text.substring(from, close), close + delim.length)
        } else {
            Delimited(text.substring(from), text.length)
        }
    }

    /** Finds the matching single-char emphasis delimiter, skipping escapes. */
    private fun findClosing(text: String, from: Int, delim: Char): Int {
        var i = from
        while (i < text.length) {
            if (text[i] == '\\') { i += 2; continue }
            if (text[i] == delim) {
                // `_` must also close on a word boundary to protect snake_case.
                if (delim == '*') return i
                val nextIsWord = i + 1 < text.length && text[i + 1].isLetterOrDigit()
                if (!nextIsWord) return i
            }
            i++
        }
        return -1
    }

    private class Link(val label: String, val url: String, val end: Int)

    /**
     * Parses `[label](url "title")` starting at the `[`. Returns null when the
     * construct is incomplete so the caller can fall back to literal text.
     */
    private fun readLink(text: String, start: Int): Link? {
        if (start >= text.length || text[start] != '[') return null
        var i = start + 1
        var nesting = 1
        val label = StringBuilder()
        while (i < text.length && nesting > 0) {
            when {
                text[i] == '\\' && i + 1 < text.length -> { label.append(text[i + 1]); i += 2; continue }
                text[i] == '[' -> { nesting++; label.append('[') }
                text[i] == ']' -> { nesting--; if (nesting > 0) label.append(']') }
                else -> label.append(text[i])
            }
            i++
        }
        if (nesting > 0) return null
        if (i >= text.length || text[i] != '(') return null
        i++
        val target = StringBuilder()
        var parens = 1
        while (i < text.length && parens > 0) {
            when {
                text[i] == '\\' && i + 1 < text.length -> { target.append(text[i + 1]); i += 2; continue }
                text[i] == '(' -> { parens++; target.append('(') }
                text[i] == ')' -> { parens--; if (parens > 0) target.append(')') }
                else -> target.append(text[i])
            }
            i++
        }
        if (parens > 0) return null

        // Drop an optional title: [label](https://host "title")
        val url = target.toString().trim().substringBefore(" \"").trim()
        if (url.isEmpty()) return null
        return Link(label.toString(), normalizeUrl(url), i)
    }

    /** Makes bare hosts and `www.` links openable without inventing a scheme. */
    private fun normalizeUrl(url: String): String = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("www.") -> "https://$url"
        url.startsWith("mailto:") || url.startsWith("tel:") -> url
        url.contains('@') && !url.contains('/') -> "mailto:$url"
        url.startsWith("/") || url.startsWith("#") -> url
        else -> "https://$url"
    }
}
