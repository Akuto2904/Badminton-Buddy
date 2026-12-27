package com.example.badmintonbuddy

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Colours and line width for drawings. Every line has a black edge, so it shows on both a bright court
 * and a dark hall; high contrast uses the purest shades and thicker lines.
 */
data class ClipDrawingStyle(val highContrast: Boolean) {
    fun color(colour: DrawColour): Color = if (highContrast) {
        when (colour) {
            DrawColour.YELLOW -> Color(0xFFFFFF00)
            DrawColour.RED -> Color(0xFFFF9E9E)
            DrawColour.CYAN -> Color(0xFF00FFFF)
            DrawColour.WHITE -> Color.White
        }
    } else {
        when (colour) {
            DrawColour.YELLOW -> Color(0xFFFFD600)
            DrawColour.RED -> Color(0xFFFF5252)
            DrawColour.CYAN -> Color(0xFF40E0FF)
            DrawColour.WHITE -> Color.White
        }
    }

    /** Line width as a fraction of the picture's shorter side. */
    val lineWidth: Float get() = if (highContrast) 0.013f else 0.009f

    companion object {
        val EDGE = Color.Black
    }
}

/** Draws [shapes] over the whole draw area. Angle labels stay readable when the picture is mirrored. */
fun DrawScope.drawClipShapes(
    shapes: List<ClipShape>,
    style: ClipDrawingStyle,
    mirrored: Boolean,
    textMeasurer: TextMeasurer
) {
    shapes.forEach { shape ->
        drawClipShape(shape.tool, shape.framePoints(), style.color(shape.colour), style, mirrored, textMeasurer)
    }
}

/** Draws one shape; [points] may still be incomplete while the user is drawing it. */
fun DrawScope.drawClipShape(
    tool: DrawTool,
    points: List<FramePoint>,
    color: Color,
    style: ClipDrawingStyle,
    mirrored: Boolean,
    textMeasurer: TextMeasurer
) {
    if (points.isEmpty()) return
    val width = (size.minDimension * style.lineWidth).coerceAtLeast(2f)
    val edge = width * 2f
    val at = points.map { p -> p.mirroredIf(mirrored).let { Offset(it.x * size.width, it.y * size.height) } }

    if (tool == DrawTool.CIRCLE && at.size >= 2) {
        val radius = hypot(at[1].x - at[0].x, at[1].y - at[0].y)
        drawCircle(ClipDrawingStyle.EDGE, radius, at[0], style = Stroke(edge))
        drawCircle(color, radius, at[0], style = Stroke(width))
        return
    }
    if (at.size >= 2) {
        val path = Path().apply {
            moveTo(at[0].x, at[0].y)
            for (i in 1 until at.size) lineTo(at[i].x, at[i].y)
        }
        drawPath(path, ClipDrawingStyle.EDGE, style = Stroke(edge, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (tool == DrawTool.ANGLE) {
        at.forEach {
            drawCircle(ClipDrawingStyle.EDGE, width * 1.9f, it)
            drawCircle(color, width * 1.3f, it)
        }
        if (points.size == 3) {
            ClipReviewRules.angleDegrees(points[0], points[1], points[2], size.width / size.height)?.let { degrees ->
                drawAngleLabel("${degrees.roundToInt()}°", at, color, textMeasurer)
            }
        }
    }
}

/** The angle in a black box beside its corner, on the side away from the two lines and inside the picture. */
private fun DrawScope.drawAngleLabel(text: String, at: List<Offset>, color: Color, textMeasurer: TextMeasurer) {
    val fontPx = (size.minDimension * 0.055f).coerceAtLeast(12f)
    val layout = textMeasurer.measure(
        text,
        TextStyle(color = color, fontSize = fontPx.toSp(), fontWeight = FontWeight.Bold),
        density = this,
        layoutDirection = layoutDirection
    )
    val pad = fontPx * 0.25f
    val box = Size(layout.size.width + pad * 2, layout.size.height + pad)
    val corner = at[1]
    val middle = Offset((at[0].x + at[2].x) / 2, (at[0].y + at[2].y) / 2)
    val away = corner - middle
    val length = away.getDistance()
    val direction = if (length < 1f) Offset(0f, -1f) else away / length
    val centre = corner + direction * (fontPx * 1.6f)
    val topLeft = Offset(
        (centre.x - box.width / 2).coerceIn(0f, (size.width - box.width).coerceAtLeast(0f)),
        (centre.y - box.height / 2).coerceIn(0f, (size.height - box.height).coerceAtLeast(0f))
    )
    drawRoundRect(ClipDrawingStyle.EDGE, topLeft, box, CornerRadius(pad))
    drawText(layout, topLeft = topLeft + Offset(pad, pad / 2))
}

/** [frame] with its drawings burned in, as shared by "Share still": what the user sees on screen. */
fun composeStill(
    frame: ImageBitmap,
    shapes: List<ClipShape>,
    style: ClipDrawingStyle,
    mirrored: Boolean,
    textMeasurer: TextMeasurer
): ImageBitmap {
    val out = ImageBitmap(frame.width, frame.height)
    CanvasDrawScope().draw(
        Density(1f), LayoutDirection.Ltr, Canvas(out), Size(frame.width.toFloat(), frame.height.toFloat())
    ) {
        if (mirrored) scale(-1f, 1f) { drawImage(frame) } else drawImage(frame)
        drawClipShapes(shapes, style, mirrored, textMeasurer)
    }
    return out
}
