package com.theblankstate.preamble.ui.components.markdown

/**
 * Pure, Compose-free block model for a parsed markdown document.
 *
 * The AI chat renders assistant messages from these blocks instead of guessing
 * line-by-line at draw time. Keeping the model and the parser free of Android
 * types makes both unit-testable and lets the renderer stay a thin mapping from
 * block -> composable.
 */
sealed interface MdBlock {

    /** `#`..`######` ATX heading, or a `===` setext underline promoted to level 1. */
    data class Heading(val level: Int, val text: String) : MdBlock

    /** Ordinary prose. [text] may still contain inline markdown. */
    data class Paragraph(val text: String) : MdBlock

    /** `-` / `*` / `+` / `•` list item. [depth] is 0 for top level. */
    data class Bullet(val depth: Int, val text: String) : MdBlock

    /** `1.` / `2)` list item. [marker] preserves the author's own numbering. */
    data class Ordered(val depth: Int, val marker: String, val text: String) : MdBlock

    /** `- [ ]` / `- [x]` GitHub-style task list item. */
    data class Task(val depth: Int, val checked: Boolean, val text: String) : MdBlock

    /** `>` blockquote. Content is parsed recursively so lists and code nest correctly. */
    data class Quote(val blocks: List<MdBlock>) : MdBlock

    /**
     * Fenced code. [language] is the info string when present.
     * [closed] is false when the fence was still open at end of input, which is
     * the normal case while a response is streaming in.
     */
    data class Code(val language: String?, val code: String, val closed: Boolean = true) : MdBlock

    /** GitHub-flavoured pipe table. */
    data class Table(
        val header: List<String>,
        val alignments: List<MdAlign>,
        val rows: List<List<String>>,
    ) : MdBlock

    /** `---`, `***` or `___` thematic break. */
    data object Divider : MdBlock

    /** A deliberate paragraph gap. Collapsed runs of blank lines produce one of these. */
    data object Gap : MdBlock
}

/** Column alignment declared by a table's delimiter row. */
enum class MdAlign { START, CENTER, END }
