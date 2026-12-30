package com.example.badmintonbuddy

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp

const val SHARE_CARD_WIDTH = 1080
const val SHARE_CARD_HEIGHT = 1350

/**
 * Draws result cards off-screen. The colours and sizes are fixed, so a card looks the same whatever the
 * phone's theme, text size or screen, and stays readable in light and dark chats.
 */
internal object ShareCardImage {
    private val Background = Color(0xFF00382B)
    private val Panel = Color(0xFF004D3B)
    private val Accent = Color(0xFFFFE14D)
    private val Line = Color(0xFF2F7A63)

    private const val MARGIN = 80f
    private const val CONTENT_WIDTH = SHARE_CARD_WIDTH - 2 * MARGIN
    private const val PANEL_PADDING = 40f
    private const val PANEL_TOP = 590f
    private const val PANEL_BOTTOM = 1210f

    /** One unit is one pixel, so the phone's own density and text size don't matter. */
    private val pixels = Density(density = 1f, fontScale = 1f)

    fun render(card: ShareCard, measurer: TextMeasurer): ImageBitmap {
        val bitmap = ImageBitmap(SHARE_CARD_WIDTH, SHARE_CARD_HEIGHT)
        val size = Size(SHARE_CARD_WIDTH.toFloat(), SHARE_CARD_HEIGHT.toFloat())
        CanvasDrawScope().draw(pixels, LayoutDirection.Ltr, Canvas(bitmap), size) { drawCard(card, measurer) }
        return bitmap
    }

    private fun DrawScope.drawCard(card: ShareCard, measurer: TextMeasurer) {
        drawRect(Background)
        drawRect(Accent, size = Size(size.width, 16f))

        text(measurer, card.title.uppercase(), MARGIN, 80f, CONTENT_WIDTH, 48f, Accent, FontWeight.Bold)
        text(measurer, card.date, MARGIN, 148f, CONTENT_WIDTH, 40f, Color.White)
        text(measurer, card.headline, MARGIN, 220f, CONTENT_WIDTH, 190f, Color.White, FontWeight.Black)
        text(measurer, card.subhead, MARGIN, 455f, CONTENT_WIDTH, 72f, Accent, FontWeight.Bold)

        drawRect(Panel, Offset(MARGIN, PANEL_TOP), Size(CONTENT_WIDTH, PANEL_BOTTOM - PANEL_TOP))
        val rowHeight = (PANEL_BOTTOM - PANEL_TOP) / card.rows.size.coerceAtLeast(4)
        card.rows.forEachIndexed { index, row ->
            val top = PANEL_TOP + index * rowHeight
            if (index > 0) drawLine(Line, Offset(MARGIN, top), Offset(MARGIN + CONTENT_WIDTH, top), 3f)
            row(measurer, row, top, rowHeight)
        }

        text(measurer, SHARE_APP_NAME, MARGIN, 1250f, CONTENT_WIDTH, 48f, Color.White, FontWeight.Bold)
    }

    private fun DrawScope.row(measurer: TextMeasurer, row: ShareRow, top: Float, height: Float) {
        val left = MARGIN + PANEL_PADDING
        val width = CONTENT_WIDTH - 2 * PANEL_PADDING
        val labelWidth = 240f
        val label = fit(measurer, row.label, labelWidth, height, 42f, Color.White, FontWeight.Normal, 1, TextAlign.Start)
        val value = fit(
            measurer, row.value, width - labelWidth, height - 16f, 50f, Color.White, FontWeight.Bold, 2, TextAlign.End
        )
        drawText(label, topLeft = Offset(left, top + (height - label.size.height) / 2))
        drawText(value, topLeft = Offset(left + labelWidth, top + (height - value.size.height) / 2))
    }

    private fun DrawScope.text(
        measurer: TextMeasurer, text: String, x: Float, y: Float, width: Float, fontSize: Float, color: Color,
        weight: FontWeight = FontWeight.Normal
    ) {
        val layout = fit(measurer, text, width, Float.MAX_VALUE, fontSize, color, weight, 1, TextAlign.Start)
        // Text that had to shrink stays centred where the full-size line would be.
        val fullHeight = measure(measurer, "0", width, fontSize, color, weight, 1, TextAlign.Start).size.height
        drawText(layout, topLeft = Offset(x, y + (fullHeight - layout.size.height) / 2))
    }

    /** Shrinks the text until it fits (long names); below 40% of its size it is cut off with "…". */
    private fun fit(
        measurer: TextMeasurer, text: String, width: Float, height: Float, fontSize: Float, color: Color,
        weight: FontWeight, maxLines: Int, align: TextAlign
    ): TextLayoutResult {
        var size = fontSize
        while (true) {
            val layout = measure(measurer, text, width, size, color, weight, maxLines, align)
            if (!layout.hasVisualOverflow && layout.size.height <= height || size <= fontSize * 0.4f) return layout
            size *= 0.92f
        }
    }

    private fun measure(
        measurer: TextMeasurer, text: String, width: Float, fontSize: Float, color: Color, weight: FontWeight,
        maxLines: Int, align: TextAlign
    ): TextLayoutResult = measurer.measure(
        text = text,
        style = TextStyle(color = color, fontSize = fontSize.sp, fontWeight = weight, textAlign = align),
        overflow = TextOverflow.Ellipsis,
        softWrap = maxLines > 1,
        maxLines = maxLines,
        constraints = Constraints(minWidth = width.toInt(), maxWidth = width.toInt()),
        layoutDirection = LayoutDirection.Ltr,
        density = pixels
    )
}
