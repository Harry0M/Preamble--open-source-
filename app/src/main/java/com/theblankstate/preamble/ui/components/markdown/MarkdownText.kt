package com.theblankstate.preamble.ui.components.markdown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.theblankstate.preamble.R

/**
 * Renders a markdown string the way an assistant response actually arrives.
 *
 * Everything the chat models emit is covered: headings, paragraphs, nested
 * bullet and numbered lists, task checkboxes, blockquotes, fenced code with a
 * copy action, pipe tables, thematic breaks, inline emphasis and links. Parsing
 * happens once per distinct string and is cached, so recomposition during
 * streaming stays cheap.
 *
 * Wrap the call site in a `SelectionContainer` if the text should be selectable.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    val blocks = remember(text) { MarkdownParser.parse(text) }
    if (blocks.isEmpty()) return

    val inlineStyle = MarkdownInlineStyle(
        codeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        codeColor = MaterialTheme.colorScheme.onSurface,
        linkColor = MaterialTheme.colorScheme.primary,
    )

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        blocks.forEach { block -> MarkdownBlock(block, color, baseStyle, inlineStyle) }
    }
}

@Composable
private fun MarkdownBlock(
    block: MdBlock,
    color: Color,
    baseStyle: TextStyle,
    inline: MarkdownInlineStyle,
) {
    when (block) {
        is MdBlock.Heading -> HeadingBlock(block, color, inline)
        is MdBlock.Paragraph -> Text(
            text = styled(block.text, inline),
            style = baseStyle,
            color = color,
            modifier = Modifier.padding(vertical = 1.dp),
        )
        is MdBlock.Bullet -> ListItemRow(depth = block.depth) {
            BulletGlyph(block.depth, color)
            Text(
                text = styled(block.text, inline),
                style = baseStyle,
                color = color,
                modifier = Modifier.weight(1f),
            )
        }
        is MdBlock.Ordered -> ListItemRow(depth = block.depth) {
            Text(
                text = "${block.marker}.",
                style = baseStyle,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(min = 20.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = styled(block.text, inline),
                style = baseStyle,
                color = color,
                modifier = Modifier.weight(1f),
            )
        }
        is MdBlock.Task -> ListItemRow(depth = block.depth) {
            Icon(
                imageVector = if (block.checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                contentDescription = stringResource(
                    if (block.checked) R.string.task_state_completed else R.string.task_state_not_completed
                ),
                tint = if (block.checked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(17.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = styled(block.text, inline),
                style = baseStyle,
                color = if (block.checked) color.copy(alpha = 0.6f) else color,
                modifier = Modifier.weight(1f),
            )
        }
        is MdBlock.Quote -> QuoteBlock(block, color, baseStyle, inline)
        is MdBlock.Code -> CodeBlock(block)
        is MdBlock.Table -> TableBlock(block, color, baseStyle, inline)
        MdBlock.Divider -> HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            thickness = 0.8.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        MdBlock.Gap -> Spacer(Modifier.height(7.dp))
    }
}

@Composable
private fun HeadingBlock(block: MdBlock.Heading, color: Color, inline: MarkdownInlineStyle) {
    val typography = MaterialTheme.typography
    val style = when (block.level) {
        1 -> typography.headlineSmall
        2 -> typography.titleLarge
        3 -> typography.titleMedium
        else -> typography.titleSmall
    }
    Text(
        text = styled(block.text, inline),
        style = style,
        fontWeight = if (block.level <= 2) FontWeight.Bold else FontWeight.SemiBold,
        color = color,
        modifier = Modifier.padding(
            top = if (block.level <= 2) 8.dp else 5.dp,
            bottom = 2.dp,
        ),
    )
}

@Composable
private fun ListItemRow(
    depth: Int,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 4.dp + (depth.coerceIn(0, 4) * 16).dp,
                top = 2.dp,
                bottom = 2.dp,
            ),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

@Composable
private fun BulletGlyph(depth: Int, color: Color) {
    // Depth is conveyed by glyph as well as indent so nesting survives wrapping.
    val glyph = when (depth % 3) {
        0 -> "•"
        1 -> "◦"
        else -> "▪"
    }
    Text(
        text = glyph,
        color = if (depth == 0) MaterialTheme.colorScheme.primary else color.copy(alpha = 0.65f),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.widthIn(min = 16.dp),
    )
}

@Composable
private fun QuoteBlock(
    block: MdBlock.Quote,
    color: Color,
    baseStyle: TextStyle,
    inline: MarkdownInlineStyle,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .heightIn(min = 20.dp)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    RoundedCornerShape(2.dp),
                ),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            block.blocks.forEach { nested ->
                MarkdownBlock(
                    block = nested,
                    color = color.copy(alpha = 0.85f),
                    baseStyle = baseStyle.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                    inline = inline,
                )
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = block.language?.uppercase().orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.weight(1f),
                )
                CopyAction(
                    label = stringResource(R.string.action_copy_code),
                    onCopy = { copyToClipboard(context, "Code", block.code) },
                )
            }
            Text(
                text = block.code,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun CopyAction(label: String, onCopy: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onCopy),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = label,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.action_copy),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

/**
 * Pipe tables. Up to four columns render as a real grid sized by content weight.
 * Wider tables stack each row into a label/value card, which stays readable on a
 * phone instead of squeezing six columns into 360dp.
 */
@Composable
private fun TableBlock(
    block: MdBlock.Table,
    color: Color,
    baseStyle: TextStyle,
    inline: MarkdownInlineStyle,
) {
    if (block.header.isEmpty()) return
    if (block.header.size > 4) {
        StackedTable(block, color, baseStyle, inline)
        return
    }

    val weights = remember(block) { columnWeights(block) }
    val outline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val cellStyle = baseStyle.copy(fontSize = 13.sp, lineHeight = 18.sp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.Transparent,
        border = BorderStroke(0.9.dp, outline),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            ) {
                block.header.forEachIndexed { index, cell ->
                    TableCell(
                        text = cell,
                        weight = weights[index],
                        align = block.alignments.getOrElse(index) { MdAlign.START },
                        style = cellStyle,
                        color = color,
                        bold = true,
                        inline = inline,
                    )
                }
            }
            block.rows.forEachIndexed { rowIndex, row ->
                HorizontalDivider(thickness = 0.7.dp, color = outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (rowIndex % 2 == 1) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
                            } else {
                                Color.Transparent
                            }
                        ),
                ) {
                    row.forEachIndexed { index, cell ->
                        TableCell(
                            text = cell,
                            weight = weights.getOrElse(index) { 1f },
                            align = block.alignments.getOrElse(index) { MdAlign.START },
                            style = cellStyle,
                            color = color,
                            bold = false,
                            inline = inline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TableCell(
    text: String,
    weight: Float,
    align: MdAlign,
    style: TextStyle,
    color: Color,
    bold: Boolean,
    inline: MarkdownInlineStyle,
) {
    Text(
        text = styled(text, inline),
        style = style,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        color = color,
        textAlign = when (align) {
            MdAlign.START -> TextAlign.Start
            MdAlign.CENTER -> TextAlign.Center
            MdAlign.END -> TextAlign.End
        },
        modifier = Modifier
            .weight(weight)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

@Composable
private fun StackedTable(
    block: MdBlock.Table,
    color: Color,
    baseStyle: TextStyle,
    inline: MarkdownInlineStyle,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        block.rows.forEach { row ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    block.header.forEachIndexed { index, label ->
                        val value = row.getOrNull(index).orEmpty()
                        if (value.isBlank()) return@forEachIndexed
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(0.38f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = styled(value, inline),
                                style = baseStyle.copy(fontSize = 13.sp),
                                color = color,
                                modifier = Modifier.weight(0.62f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Distributes width by the longest cell in each column so a narrow "Qty" column
 * does not get the same share as a wide "Description" one.
 */
private fun columnWeights(table: MdBlock.Table): List<Float> {
    val widths = table.header.indices.map { index ->
        val longest = (listOf(table.header[index]) + table.rows.mapNotNull { it.getOrNull(index) })
            .maxOfOrNull { it.length } ?: 1
        longest.coerceIn(3, 40).toFloat()
    }
    val total = widths.sum().takeIf { it > 0f } ?: 1f
    // Clamp so no column collapses below a readable share of the row.
    val minShare = 0.5f / table.header.size
    return widths.map { (it / total).coerceAtLeast(minShare) }
}

/** Caches the inline parse of one logical line across recompositions. */
@Composable
private fun styled(text: String, style: MarkdownInlineStyle): AnnotatedString =
    remember(text, style) { MarkdownInline.render(text, style) }

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, context.getString(R.string.copied_toast), Toast.LENGTH_SHORT).show()
}
