package com.example.badmintonbuddy

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class ClipReviewTest {
    private val frame = 33_333L
    private val line = ClipShape.of(DrawTool.LINE, DrawColour.RED, listOf(FramePoint(0.1f, 0.2f), FramePoint(0.5f, 0.9f)))
    private val angle = ClipShape.of(
        DrawTool.ANGLE, DrawColour.CYAN, listOf(FramePoint(0f, 0f), FramePoint(0.5f, 0.5f), FramePoint(1f, 0f))
    )
    private val review = ClipReview()
        .withShape(500_000, frame, angle)
        .withShape(100_000, frame, line)
        .withNote(200_000, "  Elbow drops \"early\" – näher ran  ")

    private fun ready(json: String) = assertIs<StoredReview.Ready>(ClipReviewCodec.decode(Json.parseToJsonElement(json))).review

    // ---------- storage ----------

    @Test
    fun everyToolAndColourSurvivesSavingAndLoading() {
        var full = review
        DrawTool.entries.forEachIndexed { i, tool ->
            val points = List(if (tool == DrawTool.ANGLE) 3 else 2) { FramePoint(0.123f * (it + 1), 0.217f * (it + 1)) }
            full = full.withShape(i * 1_000_000L, frame, ClipShape.of(tool, DrawColour.entries[i], points))
        }
        assertEquals(StoredReview.Ready(full), ClipReviewCodec.decode(ClipReviewCodec.encode(full)))
    }

    @Test
    fun storedFormatIsVersionedAndStable() {
        // Changing this text breaks reviews already on phones: raise VERSION and add a migration instead.
        val stored = """{"version":1,"drawings":[{"frameUs":100000,"shapes":[{"tool":"LINE","colour":"RED",""" +
            """"points":[1000,2000,5000,9000]}]}],"notes":[{"id":1,"atUs":200000,"text":"Late"}]}"""
        val expected = ClipReview().withShape(100_000, frame, line).withNote(200_000, "Late")
        assertEquals(stored, ClipReviewCodec.encode(expected).toString())
        assertEquals(expected, ready(stored))
    }

    @Test
    fun anEmptyReviewStoresNothing() {
        assertNull(ClipReviewCodec.encode(ClipReview()))
        assertEquals(StoredReview.Ready(ClipReview()), ClipReviewCodec.decode(null))
    }

    @Test
    fun newerOrDamagedReviewsAreLockedRatherThanLost() {
        val newer = ClipReviewCodec.decode(Json.parseToJsonElement("""{"version":2,"drawings":"something new"}"""))
        assertEquals(StoredReview.Locked(ClipReviewCodec.NEWER_MESSAGE), newer)
        listOf("""{"drawings":[]}""", "[]", "7", """{"version":1,"drawings":[{"frameUs":0,"shapes":[{"tool":"STAR"}]}]}""").forEach {
            assertEquals(StoredReview.Locked(ClipReviewCodec.DAMAGED_MESSAGE), ClipReviewCodec.decode(Json.parseToJsonElement(it)), it)
        }
    }

    @Test
    fun shapesThatCannotBeDrawnAreDroppedOnLoad() {
        val loaded = ready(
            """{"version":1,"later":true,"drawings":[
                {"frameUs":900,"shapes":[{"tool":"ANGLE","colour":"RED","points":[1,2,3,4]}]},
                {"frameUs":800,"shapes":[{"tool":"LINE","colour":"RED","points":[1,2,3]},{"tool":"LINE","colour":"RED","points":[1,2,3,4]}]}
            ]}"""
        )
        assertEquals(listOf(800L), loaded.drawings.map { it.frameUs })
        assertEquals(1, loaded.shapeCount)
    }

    @Test
    fun oneUnreadableReviewDoesNotHideTheClipList() {
        val index = """[{"id":"a","title":"A","createdAtMillis":1,"review":{"version":99,"x":[1]}},{"id":"b","title":"B","createdAtMillis":2}]"""
        val clips = PracticeClipRules.decodeIndex(index)
        assertEquals(listOf("a", "b"), clips.map { it.id })
        // Renaming that clip keeps the newer review exactly as it was.
        val renamed = PracticeClipRules.applyEdit(clips, clips[0].copy(title = "New", review = null))
        assertEquals(clips[0].review, PracticeClipRules.decodeIndex(PracticeClipRules.encodeIndex(renamed))[0].review)
    }

    @Test
    fun savingAReviewChangesNothingElse() {
        val clips = listOf(PracticeClip("a", "A", 1, tag = "Smash", sizeBytes = 9), PracticeClip("b", "B", 2))
        val saved = PracticeClipRules.applyReview(clips, "a", review)
        assertEquals(clips[0], saved[0].copy(review = null))
        assertEquals(clips[1], saved[1])
        assertEquals(clips, PracticeClipRules.applyReview(saved, "a", ClipReview()))
    }

    @Test
    fun exportsCarryTheReviewToAnotherPhone() {
        val clip = PracticeClipRules.applyReview(listOf(PracticeClip("a", "A", 1)), "a", review).single()
        val text = BackupFormat.json.encodeToString(BackupClip.serializer(), BackupClip.from(clip))
        val restored = BackupFormat.json.decodeFromString(BackupClip.serializer(), text).toPracticeClip()
        assertEquals(StoredReview.Ready(review), ClipReviewCodec.decode(restored.review))
        // Exports made before reviews existed still import.
        assertNull(BackupFormat.json.decodeFromString(BackupClip.serializer(), """{"id":"a"}""").toPracticeClip().review)
    }

    // ---------- editing ----------

    @Test
    fun drawingsBelongToTheirFrameAndStayInTimeOrder() {
        assertEquals(listOf(100_000L, 500_000L), review.drawings.map { it.frameUs })
        assertEquals(listOf(line), review.shapesAt(100_400, frame))
        assertEquals(emptyList(), review.shapesAt(133_333, frame))
        assertEquals(2, review.withShape(100_200, frame, angle).drawings.first().shapes.size, "same frame, same drawing")
    }

    @Test
    fun undoReversesEachChangeIncludingClear() {
        val saved = mutableListOf<ClipReview>()
        val editor = ReviewEditor(ClipReview()) { saved += it }
        editor.addShape(0, frame, line)
        editor.addShape(0, frame, angle)
        editor.clearFrame(0, frame)
        assertTrue(editor.review.isEmpty)
        assertEquals(0L, editor.undo(900_000, frame), "says which frame changed")
        assertEquals(listOf(line, angle), editor.review.shapesAt(0, frame))
        editor.undo(0, frame)
        assertEquals(listOf(line), editor.review.shapesAt(0, frame))
        editor.undo(0, frame)
        assertFalse(editor.canUndo(0, frame))
        assertNull(editor.undo(0, frame))
        assertEquals(6, saved.size, "every change is saved, and nothing else")
    }

    @Test
    fun undoAfterReopeningRemovesShapesOnThisFrameOnly() {
        val editor = ReviewEditor(review.withShape(100_000, frame, angle)) {}
        assertFalse(editor.canUndo(0, frame))
        assertTrue(editor.canUndo(100_000, frame))
        editor.undo(100_000, frame)
        assertEquals(review, editor.review)
    }

    @Test
    fun undoLeavesNotesAlone() {
        val editor = ReviewEditor(ClipReview()) {}
        editor.addShape(0, frame, line)
        editor.addNote(5, "Keep me")
        editor.undo(0, frame)
        assertEquals(listOf("Keep me"), editor.review.notes.map { it.text })
    }

    @Test
    fun notesAreTrimmedOrderedEditedAndDeleted() {
        assertEquals("Elbow drops \"early\" – näher ran", review.notes.single().text)
        val two = review.withNote(50_000, "First")
        assertEquals(listOf("First", review.notes.single().text), two.notes.map { it.text })
        assertEquals(2, two.notes.map { it.id }.toSet().size)
        assertEquals(review, review.withNote(0, "   "))
        val id = two.notes.first().id
        assertEquals("Changed", two.withNoteText(id, " Changed ").notes.first().text)
        assertEquals(review.notes, two.withNoteText(id, " ").notes, "blank text removes the note")
        assertEquals(ClipReviewRules.MAX_NOTE_LENGTH, review.withNote(0, "x".repeat(2000)).notes.first().text.length)
    }

    @Test
    fun aFullClipRefusesMoreShapes() {
        val full = ClipReview(drawings = listOf(FrameDrawing(0, List(ClipReviewRules.MAX_SHAPES) { line })))
        val editor = ReviewEditor(full) { error("nothing should be saved") }
        assertFalse(editor.addShape(0, frame, line))
    }

    // ---------- shapes ----------

    @Test
    fun anglesAllowForTheShapeOfTheVideo() {
        val corner = FramePoint(0.5f, 0.5f)
        fun degrees(a: FramePoint, b: FramePoint, aspect: Float) = ClipReviewRules.angleDegrees(a, corner, b, aspect)!!
        assertEquals(90f, degrees(FramePoint(1f, 0.5f), FramePoint(0.5f, 0f), 16f / 9f), 0.01f)
        assertEquals(180f, degrees(FramePoint(0f, 0.5f), FramePoint(1f, 0.5f), 16f / 9f), 0.01f)
        // The diagonal of a square picture is 45°; on 16:9 the same fractions make a flatter line.
        assertEquals(45f, degrees(FramePoint(1f, 0.5f), FramePoint(1f, 0f), 1f), 0.01f)
        assertEquals(29.36f, degrees(FramePoint(1f, 0.5f), FramePoint(1f, 0f), 16f / 9f), 0.01f)
        // Never the reflex angle, whichever way round it is drawn; mirroring doesn't change it.
        val a = FramePoint(0.1f, 0.4f)
        val b = FramePoint(0.2f, 0.7f)
        assertEquals(degrees(a, b, 1.5f), degrees(b, a, 1.5f), 0.01f)
        assertTrue(degrees(a, b, 1.5f) < 180f)
        val mirrored = ClipReviewRules.angleDegrees(a.mirroredIf(true), corner.mirroredIf(true), b.mirroredIf(true), 1.5f)!!
        assertEquals(degrees(a, b, 1.5f), mirrored, 0.01f)
        assertNull(ClipReviewRules.angleDegrees(corner, corner, a, 1f))
    }

    @Test
    fun longStrokesAreThinnedButKeepTheirEnds() {
        val stroke = List(5000) { FramePoint(it / 5000f, abs((it % 400) - 200) / 200f) }
        val thin = ClipReviewRules.thinStroke(stroke)
        assertTrue(thin.size <= ClipReviewRules.MAX_STROKE_POINTS)
        assertEquals(stroke.first(), thin.first())
        assertEquals(stroke.last(), thin.last())
        assertTrue(assertNotNull(ClipReviewRules.shapeFrom(DrawTool.FREEHAND, DrawColour.RED, stroke)).isValid)
    }

    @Test
    fun anAccidentalTapDrawsNothing() {
        val here = FramePoint(0.5f, 0.5f)
        assertNull(ClipReviewRules.shapeFrom(DrawTool.LINE, DrawColour.RED, listOf(here)))
        assertNull(ClipReviewRules.shapeFrom(DrawTool.CIRCLE, DrawColour.RED, listOf(here, FramePoint(0.502f, 0.5f))))
        assertNotNull(ClipReviewRules.shapeFrom(DrawTool.CIRCLE, DrawColour.RED, listOf(here, FramePoint(0.6f, 0.5f))))
    }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun everyColourStandsOutFromItsBlackEdge() {
        // The edge separates a line from any background, so line against edge is what must be clear.
        DrawColour.entries.forEach {
            assertTrue(contrast(ClipDrawingStyle(false).color(it), ClipDrawingStyle.EDGE) >= 4.5f, "$it")
            assertTrue(contrast(ClipDrawingStyle(true).color(it), ClipDrawingStyle.EDGE) >= 7f, "$it in high contrast")
        }
        assertTrue(ClipDrawingStyle(true).lineWidth > ClipDrawingStyle(false).lineWidth)
    }
}
