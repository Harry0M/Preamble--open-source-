package com.theblankstate.preamble.ui.components.markdown

/**
 * Line-oriented markdown block parser tuned for LLM output.
 *
 * It is deliberately forgiving rather than spec-exact: assistant responses arrive
 * token by token, so every construct has to render sensibly while still
 * incomplete (an unterminated code fence, a table whose delimiter row has not
 * arrived yet, a bullet whose text landed on the next line). Anything it cannot
 * classify degrades to a paragraph instead of being dropped.
 */
object MarkdownParser {

    private val ORPHAN_BULLET = Regex("""^[-*+•◦○▪‣–—]$""")
    private val ORPHAN_NUMBER = Regex("""^\(?\d{1,3}[.)]$""")
    private val BULLET_ITEM = Regex("""^[-*+•◦○▪‣]\s+(.*)$""")
    private val GLYPH_BULLET = Regex("""^[•◦○▪‣]\s*(.*)$""")
    private val ORDERED_ITEM = Regex("""^\(?(\d{1,3})[.)]\s+(.*)$""")
    // The trailing `\]` must stay escaped: Android's ICU engine rejects a bracket
    // that closes nothing, even though the JVM accepts it.
    private val TASK_ITEM = Regex("""^[-*+]\s+\[([ xX✓])\]\s*(.*)$""")
    private val THEMATIC_BREAK = Regex("""^(?:-{3,}|\*{3,}|_{3,})$""")
    private val SETEXT_H1 = Regex("""^={3,}$""")
    private val FENCE = Regex("""^(`{3,}|~{3,})\s*(.*)$""")
    private val TABLE_DELIMITER = Regex("""^\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)*\|?$""")

    fun parse(raw: String): List<MdBlock> {
        if (raw.isBlank()) return emptyList()
        val lines = joinOrphanMarkers(raw.replace("\t", "    ").lines())
        val indentUnit = detectIndentUnit(lines)
        val blocks = mutableListOf<MdBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // ── Fenced code ────────────────────────────────────────────────
            val fence = FENCE.matchEntire(trimmed)
            if (fence != null) {
                val marker = fence.groupValues[1]
                val fenceChar = marker.first()
                val language = fence.groupValues[2].trim()
                    .substringBefore(' ')
                    .takeIf { it.isNotBlank() && !it.startsWith("{") }
                val body = mutableListOf<String>()
                var closed = false
                i++
                while (i < lines.size) {
                    val candidate = lines[i].trim()
                    val isClosing = candidate.length >= marker.length &&
                        candidate.all { it == fenceChar }
                    if (isClosing) {
                        closed = true
                        i++
                        break
                    }
                    body += lines[i]
                    i++
                }
                blocks += MdBlock.Code(
                    language = language,
                    code = body.joinToString("\n").trimEnd(),
                    closed = closed,
                )
                continue
            }

            // ── Blank line ─────────────────────────────────────────────────
            if (trimmed.isEmpty()) {
                if (blocks.isNotEmpty() && blocks.last() !is MdBlock.Gap) blocks += MdBlock.Gap
                i++
                continue
            }

            // ── Setext H1 underline promotes the paragraph above it ────────
            if (SETEXT_H1.matches(trimmed)) {
                val previous = blocks.lastOrNull()
                if (previous is MdBlock.Paragraph) {
                    blocks[blocks.lastIndex] = MdBlock.Heading(1, previous.text)
                    i++
                    continue
                }
            }

            // ── Thematic break ─────────────────────────────────────────────
            if (THEMATIC_BREAK.matches(trimmed)) {
                blocks += MdBlock.Divider
                i++
                continue
            }

            // ── Table: a pipe row immediately followed by a delimiter row ──
            if (trimmed.contains('|')) {
                val next = lines.getOrNull(i + 1)?.trim()
                if (next != null && next.contains('-') && TABLE_DELIMITER.matches(next)) {
                    val header = splitRow(trimmed)
                    val alignments = splitRow(next).map { cell ->
                        val startsColon = cell.startsWith(":")
                        val endsColon = cell.endsWith(":")
                        when {
                            startsColon && endsColon -> MdAlign.CENTER
                            endsColon -> MdAlign.END
                            else -> MdAlign.START
                        }
                    }
                    val rows = mutableListOf<List<String>>()
                    i += 2
                    while (i < lines.size) {
                        val rowLine = lines[i].trim()
                        if (rowLine.isEmpty() || !rowLine.contains('|')) break
                        if (TABLE_DELIMITER.matches(rowLine)) { i++; continue }
                        rows += splitRow(rowLine).let { cells ->
                            // Pad or trim so every row matches the header width.
                            when {
                                cells.size < header.size -> cells + List(header.size - cells.size) { "" }
                                cells.size > header.size -> cells.take(header.size)
                                else -> cells
                            }
                        }
                        i++
                    }
                    blocks += MdBlock.Table(header, alignments, rows)
                    continue
                }
            }

            // ── ATX heading ────────────────────────────────────────────────
            if (trimmed.startsWith("#")) {
                val hashes = trimmed.takeWhile { it == '#' }.length
                val rest = trimmed.drop(hashes)
                // "#hashtag" is not a heading; a heading needs a space or nothing after the hashes.
                if (hashes in 1..6 && (rest.isEmpty() || rest.first().isWhitespace())) {
                    val text = rest.trim().trimEnd('#').trimEnd()
                    blocks += MdBlock.Heading(hashes.coerceAtMost(6), text)
                    i++
                    continue
                }
            }

            // ── Blockquote: gather the whole run, then parse it recursively ─
            if (trimmed.startsWith(">")) {
                val inner = mutableListOf<String>()
                while (i < lines.size) {
                    val quoted = lines[i].trimStart()
                    if (!quoted.startsWith(">")) {
                        // A blank line ends the quote; a plain line is a lazy continuation.
                        if (lines[i].isBlank()) break
                        inner += quoted
                        i++
                        continue
                    }
                    inner += quoted.removePrefix(">").removePrefix(" ")
                    i++
                }
                val nested = parse(inner.joinToString("\n"))
                blocks += MdBlock.Quote(nested.dropLastWhile { it is MdBlock.Gap })
                continue
            }

            val indent = line.length - line.trimStart().length
            val depth = (indent / indentUnit).coerceIn(0, 4)

            // ── Task list item (checked before plain bullets) ──────────────
            val task = TASK_ITEM.matchEntire(trimmed)
            if (task != null) {
                val mark = task.groupValues[1].trim().lowercase()
                blocks += MdBlock.Task(
                    depth = depth,
                    checked = mark == "x" || mark == "✓",
                    text = task.groupValues[2].trim(),
                )
                i++
                continue
            }

            // ── Bullet item ────────────────────────────────────────────────
            val bullet = BULLET_ITEM.matchEntire(trimmed) ?: GLYPH_BULLET.matchEntire(trimmed)
            if (bullet != null) {
                blocks += MdBlock.Bullet(depth, bullet.groupValues[1].trim())
                i++
                continue
            }

            // ── Ordered item ───────────────────────────────────────────────
            val ordered = ORDERED_ITEM.matchEntire(trimmed)
            if (ordered != null) {
                blocks += MdBlock.Ordered(depth, ordered.groupValues[1], ordered.groupValues[2].trim())
                i++
                continue
            }

            // ── Paragraph: merge soft-wrapped continuation lines ───────────
            val paragraph = StringBuilder(trimmed)
            i++
            while (i < lines.size && isLazyContinuation(lines[i], indentUnit)) {
                paragraph.append(' ').append(lines[i].trim())
                i++
            }
            blocks += MdBlock.Paragraph(paragraph.toString())
        }

        return blocks.dropLastWhile { it is MdBlock.Gap }
    }

    /**
     * True when [line] continues the paragraph above rather than starting a new
     * block. Keeping this conservative is what stops a list or heading that
     * follows a paragraph from being swallowed into it.
     */
    private fun isLazyContinuation(line: String, indentUnit: Int): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("#") || trimmed.startsWith(">")) return false
        if (FENCE.matchEntire(trimmed) != null) return false
        if (THEMATIC_BREAK.matches(trimmed) || SETEXT_H1.matches(trimmed)) return false
        if (trimmed.contains('|')) return false
        if (TASK_ITEM.matchEntire(trimmed) != null) return false
        if (BULLET_ITEM.matchEntire(trimmed) != null) return false
        if (GLYPH_BULLET.matchEntire(trimmed) != null) return false
        if (ORDERED_ITEM.matchEntire(trimmed) != null) return false
        // An indented line after a paragraph is usually wrapped prose, but a
        // deeply indented one is more likely preformatted — leave it alone.
        val indent = line.length - line.trimStart().length
        return indent < indentUnit * 2
    }

    /**
     * LLMs indent nested lists with either two or four spaces. Pick whichever
     * this document actually uses so depth is computed consistently.
     */
    private fun detectIndentUnit(lines: List<String>): Int {
        val smallest = lines
            .filter { it.isNotBlank() }
            .map { it.length - it.trimStart().length }
            .filter { it > 0 }
            .minOrNull() ?: return 2
        return if (smallest >= 3) 4 else 2
    }

    /**
     * Repairs the common streaming artefact where a list marker and its text get
     * split across two lines ("-\n  Buy milk" and "1.\n  Call mum").
     */
    private fun joinOrphanMarkers(lines: List<String>): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val current = lines[i].trimEnd()
            val trimmed = current.trim()
            val next = lines.getOrNull(i + 1)
            if (next != null && next.isNotBlank()) {
                val indent = current.takeWhile { it == ' ' }
                if (ORPHAN_BULLET.matches(trimmed)) {
                    out += "$indent- ${next.trim()}"
                    i += 2
                    continue
                }
                if (ORPHAN_NUMBER.matches(trimmed)) {
                    out += "$indent$trimmed ${next.trim()}"
                    i += 2
                    continue
                }
            }
            out += current
            i++
        }
        return out
    }

    /** Splits a pipe-table row, honouring `\|` escapes and optional edge pipes. */
    private fun splitRow(row: String): List<String> {
        val body = row.trim().removePrefix("|").removeSuffix("|")
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var i = 0
        while (i < body.length) {
            val c = body[i]
            when {
                c == '\\' && i + 1 < body.length && body[i + 1] == '|' -> {
                    cell.append('|')
                    i += 2
                }
                c == '|' -> {
                    cells += cell.toString().trim()
                    cell.clear()
                    i++
                }
                else -> {
                    cell.append(c)
                    i++
                }
            }
        }
        cells += cell.toString().trim()
        return cells
    }
}
