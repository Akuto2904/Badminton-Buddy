package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticeClipUploadTest {
    private val plenty = 10L * 1024 * 1024 * 1024 // 10 GB free

    @Test
    fun titleComesFromFileNameWithoutExtension() {
        assertEquals("IMG_2041", PracticeClipRules.titleFromFileName("IMG_2041.mp4", "Practice clip 1"))
        assertEquals("smash.final", PracticeClipRules.titleFromFileName("smash.final.mov", "x"), "only the last extension goes")
        assertEquals("Serve practice", PracticeClipRules.titleFromFileName("/storage/DCIM/  Serve   practice .mp4", "x"))
        assertEquals("clip", PracticeClipRules.titleFromFileName("clip", "x"), "no extension")
        assertEquals(".hidden", PracticeClipRules.titleFromFileName(".hidden", "x"), "leading dot isn't an extension")
        assertEquals("Practice clip 3", PracticeClipRules.titleFromFileName(null, "Practice clip 3"))
        assertEquals("Practice clip 3", PracticeClipRules.titleFromFileName("   .mp4", "Practice clip 3"), "blank name")
        assertEquals(PracticeClipRules.MAX_TITLE_LENGTH, PracticeClipRules.titleFromFileName("a".repeat(200) + ".mp4", "x").length)
    }

    @Test
    fun sizeLimitIsFiveHundredMegabytes() {
        val limit = PracticeClipRules.MAX_UPLOAD_BYTES
        assertEquals(500L * 1024 * 1024, limit)
        assertNull(PracticeClipRules.uploadProblem(limit, plenty), "exactly 500 MB is allowed")
        val tooBig = PracticeClipRules.uploadProblem(limit + 1, plenty)
        assertNotNull(tooBig)
        assertTrue(tooBig.contains("500.0 MB"), tooBig)
        assertNull(PracticeClipRules.uploadProblem(12_000_000, plenty))
    }

    @Test
    fun emptyAndUnknownSizes() {
        assertEquals(PracticeClipRules.EMPTY_VIDEO_MESSAGE, PracticeClipRules.uploadProblem(0, plenty))
        assertNull(PracticeClipRules.uploadProblem(null, plenty), "unknown size is checked while copying")
    }

    @Test
    fun refusesWhenStorageIsTooLow() {
        val size = 100L * 1024 * 1024
        val needed = ClipChunkLayout.encryptedLength(size) + PracticeClipRules.STORAGE_MARGIN_BYTES
        assertNull(PracticeClipRules.uploadProblem(size, needed))
        assertEquals(PracticeClipRules.NO_STORAGE_MESSAGE, PracticeClipRules.uploadProblem(size, needed - 1))
        assertEquals(PracticeClipRules.NO_STORAGE_MESSAGE, PracticeClipRules.uploadProblem(null, 1024))
    }

    @Test
    fun encryptedLengthMatchesChunkLayout() {
        val oneAndABit = ClipChunkLayout.PLAIN_CHUNK + 10L
        val encrypted = ClipChunkLayout.encryptedLength(oneAndABit)
        assertEquals(ClipChunkLayout.V2_HEADER_SIZE + 2L * ClipChunkLayout.OVERHEAD + oneAndABit, encrypted)
        assertEquals(oneAndABit, ClipChunkLayout.plainLength(encrypted, ClipChunkLayout.V2_HEADER_SIZE))
        assertEquals(2, ClipChunkLayout.chunkCount(encrypted, ClipChunkLayout.V2_HEADER_SIZE))
    }

    @Test
    fun sourceLabelsAndOldIndexEntriesDefaultToRecorded() {
        assertEquals("Recorded", ClipSource.RECORDED.label)
        assertEquals("Uploaded", ClipSource.UPLOADED.label)
        val old = PracticeClipRules.decodeIndex("""[{"id":"a","title":"Old","createdAtMillis":1}]""")
        assertEquals(ClipSource.RECORDED, old.single().source)
        val uploaded = PracticeClip("b", "Gallery", 2, sizeBytes = 5, source = ClipSource.UPLOADED)
        assertEquals(listOf(uploaded), PracticeClipRules.decodeIndex(PracticeClipRules.encodeIndex(listOf(uploaded))))
    }

    @Test
    fun editsKeepTheSource() {
        val uploaded = PracticeClip("b", "Gallery", 2, source = ClipSource.UPLOADED)
        val edited = PracticeClipRules.applyEdit(listOf(uploaded), uploaded.copy(title = "Renamed", source = ClipSource.RECORDED))
        assertEquals(ClipSource.UPLOADED, edited.single().source)
        assertEquals("Renamed", edited.single().title)
    }
}
