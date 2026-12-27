package com.example.badmintonbuddy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A point on the video, as a fraction of its width and height from the top left, before any mirroring. */
data class FramePoint(val x: Float, val y: Float) {
    /** Where the point shows (or was touched) when the video is mirrored. */
    fun mirroredIf(mirrored: Boolean) = if (mirrored) copy(x = 1f - x) else this
}

enum class DrawTool(val label: String, val hint: String) {
    LINE("Line", "Drag on the video to draw a straight line."),
    FREEHAND("Freehand", "Drag on the video to draw."),
    ANGLE("Angle", "Tap three points: one end, the corner, then the other end."),
    CIRCLE("Circle", "Drag from the centre of the circle outwards.")
}

/** Drawing colours; [ClipDrawingStyle] picks the shade for the current display mode. */
enum class DrawColour(val label: String) { YELLOW("Yellow"), RED("Red"), CYAN("Cyan"), WHITE("White") }

/**
 * One drawn shape. [points] holds x, y pairs in 1/10,000ths of the frame's width and height: exact and
 * compact in JSON. Line: two ends. Angle: end, corner, end. Circle: centre and a point on the edge.
 */
@Serializable
data class ClipShape(val tool: DrawTool, val colour: DrawColour, val points: List<Int>) {
    fun framePoints(): List<FramePoint> =
        points.chunked(2).filter { it.size == 2 }.map { (x, y) -> FramePoint(x / SCALE, y / SCALE) }

    val isValid: Boolean
        get() = points.size % 2 == 0 && points.size / 2 in when (tool) {
            DrawTool.LINE, DrawTool.CIRCLE -> 2..2
            DrawTool.ANGLE -> 3..3
            DrawTool.FREEHAND -> 2..ClipReviewRules.MAX_STROKE_POINTS
        }

    companion object {
        private const val SCALE = 10_000f
        // Drags can end a little outside the frame, e.g. a circle's edge.
        private val RANGE = -10_000..20_000

        fun of(tool: DrawTool, colour: DrawColour, points: List<FramePoint>) = ClipShape(
            tool, colour,
            points.flatMap { listOf((it.x * SCALE).roundToInt().coerceIn(RANGE), (it.y * SCALE).roundToInt().coerceIn(RANGE)) }
        )
    }
}

/** Everything drawn on the frame at [frameUs]. */
@Serializable
data class FrameDrawing(val frameUs: Long, val shapes: List<ClipShape>)

@Serializable
data class ClipNote(val id: Long, val atUs: Long, val text: String)

/** A clip's drawings and notes, both in time order. Saved only inside the encrypted clip index. */
@Serializable
data class ClipReview(
    val version: Int = ClipReviewCodec.VERSION,
    val drawings: List<FrameDrawing> = emptyList(),
    val notes: List<ClipNote> = emptyList()
) {
    val isEmpty: Boolean get() = drawings.isEmpty() && notes.isEmpty()
    val shapeCount: Int get() = drawings.sumOf { it.shapes.size }

    fun shapesAt(frameUs: Long, frameDurationUs: Long): List<ClipShape> =
        drawings.filter { FrameTiming.sameFrame(it.frameUs, frameUs, frameDurationUs) }.flatMap { it.shapes }

    fun withShape(frameUs: Long, frameDurationUs: Long, shape: ClipShape): ClipReview {
        val existing = drawings.firstOrNull { FrameTiming.sameFrame(it.frameUs, frameUs, frameDurationUs) }
        val updated = if (existing != null) {
            drawings.map { if (it === existing) it.copy(shapes = it.shapes + shape) else it }
        } else {
            (drawings + FrameDrawing(frameUs, listOf(shape))).sortedBy { it.frameUs }
        }
        return copy(drawings = updated)
    }

    fun withoutLastShapeAt(frameUs: Long, frameDurationUs: Long): ClipReview {
        val existing = drawings.lastOrNull { FrameTiming.sameFrame(it.frameUs, frameUs, frameDurationUs) } ?: return this
        return copy(drawings = drawings.mapNotNull {
            if (it !== existing) it else it.copy(shapes = it.shapes.dropLast(1)).takeIf { d -> d.shapes.isNotEmpty() }
        })
    }

    fun withoutDrawingAt(frameUs: Long, frameDurationUs: Long): ClipReview =
        copy(drawings = drawings.filterNot { FrameTiming.sameFrame(it.frameUs, frameUs, frameDurationUs) })

    fun withNote(atUs: Long, text: String): ClipReview {
        val clean = ClipReviewRules.cleanNote(text)
        if (clean.isEmpty()) return this
        val id = (notes.maxOfOrNull { it.id } ?: 0) + 1
        return copy(notes = (notes + ClipNote(id, atUs.coerceAtLeast(0), clean)).sortedBy { it.atUs })
    }

    /** Changes a note's text; blank text removes the note. */
    fun withNoteText(id: Long, text: String): ClipReview {
        val clean = ClipReviewRules.cleanNote(text)
        return if (clean.isEmpty()) withoutNote(id)
        else copy(notes = notes.map { if (it.id == id) it.copy(text = clean) else it })
    }

    fun withoutNote(id: Long): ClipReview = copy(notes = notes.filterNot { it.id == id })
}

object ClipReviewRules {
    const val MAX_NOTE_LENGTH = 500
    const val MAX_NOTES = 200
    const val MAX_SHAPES = 500
    const val MAX_STROKE_POINTS = 300
    /** Points closer than this (as a fraction of the frame) add nothing visible to a stroke. */
    private const val MIN_POINT_GAP = 0.004f

    fun cleanNote(text: String): String = text.trim().take(MAX_NOTE_LENGTH)

    /** Thins a freehand stroke, always keeping its two ends. */
    fun thinStroke(points: List<FramePoint>): List<FramePoint> {
        if (points.size <= 2) return points
        val kept = mutableListOf(points.first())
        for (i in 1 until points.lastIndex) {
            val last = kept.last()
            if (hypot(points[i].x - last.x, points[i].y - last.y) >= MIN_POINT_GAP) kept += points[i]
        }
        kept += points.last()
        if (kept.size <= MAX_STROKE_POINTS) return kept
        return List(MAX_STROKE_POINTS) { i -> kept[(i.toLong() * kept.lastIndex / (MAX_STROKE_POINTS - 1)).toInt()] }
    }

    /** The finished shape, or null if the gesture was too small to be one (e.g. a tap with the line tool). */
    fun shapeFrom(tool: DrawTool, colour: DrawColour, points: List<FramePoint>): ClipShape? {
        val used = if (tool == DrawTool.FREEHAND) thinStroke(points) else points
        if (used.size < 2) return null
        val extent = used.maxOf { hypot(it.x - used.first().x, it.y - used.first().y) }
        if (extent < 0.01f) return null
        return ClipShape.of(tool, colour, used).takeIf { it.isValid }
    }

    /**
     * Angle at [corner] in degrees (0–180), or null if a point sits on the corner. [aspect] is the
     * video's width ÷ height: points are fractions of each side, so they must be squared up first.
     */
    fun angleDegrees(a: FramePoint, corner: FramePoint, b: FramePoint, aspect: Float): Float? {
        val ax = (a.x - corner.x) * aspect
        val ay = a.y - corner.y
        val bx = (b.x - corner.x) * aspect
        val by = b.y - corner.y
        if (hypot(ax, ay) < 1e-4f || hypot(bx, by) < 1e-4f) return null
        val turn = abs(atan2(ay, ax) - atan2(by, bx)) * 180f / PI.toFloat()
        return if (turn > 180f) 360f - turn else turn
    }
}

/** What was read back for a clip. */
sealed interface StoredReview {
    data class Ready(val review: ClipReview) : StoredReview
    /** Saved by a newer app version, or damaged. The stored data is left alone rather than overwritten. */
    data class Locked(val message: String) : StoredReview
}

/**
 * Reads and writes the review stored with each clip. The index keeps it as raw JSON, so one review this
 * version can't read never makes the clip list itself unreadable.
 */
object ClipReviewCodec {
    /** Raise when the stored shape changes in a way older versions would misread. */
    const val VERSION = 1
    const val NEWER_MESSAGE = "This clip's drawings and notes were saved by a newer version of the app. Update the app to see them."
    const val DAMAGED_MESSAGE = "This clip's drawings and notes couldn't be read. The video itself is fine."

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(review: ClipReview): JsonElement? =
        if (review.isEmpty) null else json.encodeToJsonElement(ClipReview.serializer(), review.copy(version = VERSION))

    fun decode(stored: JsonElement?): StoredReview {
        if (stored == null) return StoredReview.Ready(ClipReview())
        val version = runCatching { (stored as JsonObject)["version"]?.jsonPrimitive?.intOrNull }.getOrNull()
            ?: return StoredReview.Locked(DAMAGED_MESSAGE)
        if (version > VERSION) return StoredReview.Locked(NEWER_MESSAGE)
        return runCatching { json.decodeFromJsonElement(ClipReview.serializer(), stored) }.fold(
            onSuccess = { StoredReview.Ready(tidy(it)) },
            onFailure = { StoredReview.Locked(DAMAGED_MESSAGE) }
        )
    }

    /** Drops shapes that can't be drawn and puts everything in time order. */
    private fun tidy(review: ClipReview) = ClipReview(
        drawings = review.drawings
            .map { d -> d.copy(shapes = d.shapes.filter { it.isValid }) }
            .filter { it.shapes.isNotEmpty() }
            .sortedBy { it.frameUs },
        notes = review.notes.filter { it.text.isNotBlank() }.distinctBy { it.id }.sortedBy { it.atUs }
    )
}

/**
 * Edits one clip's review, with undo for drawings. Undo reverses this session's changes one at a time
 * (including Clear), then goes on removing shapes from the frame on screen.
 */
class ReviewEditor(initial: ClipReview, private val onChange: (ClipReview) -> Unit) {
    var review: ClipReview = initial
        private set
    private class Step(val before: List<FrameDrawing>, val frameUs: Long)
    private val steps = ArrayDeque<Step>()

    private fun commit(next: ClipReview): Boolean {
        if (next == review) return false
        review = next
        onChange(next)
        return true
    }

    private fun commitDrawing(next: ClipReview, frameUs: Long) {
        val before = review.drawings
        if (commit(next)) {
            steps.addLast(Step(before, frameUs))
            if (steps.size > MAX_UNDO) steps.removeFirst()
        }
    }

    /** False when the clip already has as many shapes as it can hold. */
    fun addShape(frameUs: Long, frameDurationUs: Long, shape: ClipShape): Boolean {
        if (review.shapeCount >= ClipReviewRules.MAX_SHAPES) return false
        commitDrawing(review.withShape(frameUs, frameDurationUs, shape), frameUs)
        return true
    }

    fun clearFrame(frameUs: Long, frameDurationUs: Long) =
        commitDrawing(review.withoutDrawingAt(frameUs, frameDurationUs), frameUs)

    fun canUndo(frameUs: Long, frameDurationUs: Long): Boolean =
        steps.isNotEmpty() || review.shapesAt(frameUs, frameDurationUs).isNotEmpty()

    /** Undoes the last drawing change and returns the frame it was on, so the player can show it. */
    fun undo(frameUs: Long, frameDurationUs: Long): Long? {
        val step = steps.removeLastOrNull()
        if (step != null) {
            commit(review.copy(drawings = step.before))
            return step.frameUs
        }
        return if (commit(review.withoutLastShapeAt(frameUs, frameDurationUs))) frameUs else null
    }

    fun addNote(atUs: Long, text: String): Boolean =
        review.notes.size < ClipReviewRules.MAX_NOTES && commit(review.withNote(atUs, text))

    fun editNote(id: Long, text: String) = commit(review.withNoteText(id, text))
    fun deleteNote(id: Long) = commit(review.withoutNote(id))

    private companion object {
        const val MAX_UNDO = 100
    }
}
