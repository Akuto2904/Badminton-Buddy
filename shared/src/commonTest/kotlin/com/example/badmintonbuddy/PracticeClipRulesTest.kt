package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticeClipRulesTest {
    @Test
    fun titlesAreTrimmedCollapsedCappedAndFallBack() {
        assertEquals("Smash drill", PracticeClipRules.cleanTitle("  Smash   drill ", "x"))
        assertEquals("Old", PracticeClipRules.cleanTitle("   ", "Old"))
        assertEquals(PracticeClipRules.MAX_TITLE_LENGTH, PracticeClipRules.cleanTitle("a".repeat(100), "x").length)
        assertEquals("", PracticeClipRules.cleanTag("  "))
    }

    @Test
    fun clipsSortNewestFirst() {
        val clips = listOf(PracticeClip("a", "A", 1), PracticeClip("b", "B", 3), PracticeClip("c", "C", 2))
        assertEquals(listOf("b", "c", "a"), PracticeClipRules.sorted(clips).map { it.id })
    }

    @Test
    fun formatsUtcDates() {
        assertEquals("1 Jan 1970", PracticeClipRules.formatUtcDate(0))
        assertEquals("29 Feb 2024", PracticeClipRules.formatUtcDate(1_709_164_800_000))
    }

    @Test
    fun chunkLayoutRoundTripsPlainLength() {
        val plainSizes = listOf(1L, ClipChunkLayout.PLAIN_CHUNK.toLong(), ClipChunkLayout.PLAIN_CHUNK * 3L + 17)
        plainSizes.forEach { plain ->
            val chunks = (plain + ClipChunkLayout.PLAIN_CHUNK - 1) / ClipChunkLayout.PLAIN_CHUNK
            val encrypted = ClipChunkLayout.MAGIC_SIZE + plain + chunks * ClipChunkLayout.OVERHEAD
            assertEquals(plain, ClipChunkLayout.plainLength(encrypted))
            assertEquals(chunks, ClipChunkLayout.chunkCount(encrypted))
        }
        assertEquals(0, ClipChunkLayout.plainLength(ClipChunkLayout.MAGIC_SIZE.toLong()))
    }

    @Test
    fun envelopeHeaderShiftsChunksAndKeepsPlainLength() {
        val header = ClipChunkLayout.V2_HEADER_SIZE
        assertEquals(4 + 12 + 32 + 16, header)
        val plain = ClipChunkLayout.PLAIN_CHUNK * 2L + 5
        val encrypted = header + plain + 3 * ClipChunkLayout.OVERHEAD
        assertEquals(plain, ClipChunkLayout.plainLength(encrypted, header))
        assertEquals(3, ClipChunkLayout.chunkCount(encrypted, header))
        assertEquals(header.toLong() + ClipChunkLayout.CIPHER_CHUNK, ClipChunkLayout.chunkOffset(1, header))
    }

    @Test
    fun aadBindsIndexAndFinalFlag() {
        assertFalse(ClipChunkLayout.aad(1, false).contentEquals(ClipChunkLayout.aad(2, false)))
        assertFalse(ClipChunkLayout.aad(1, false).contentEquals(ClipChunkLayout.aad(1, true)))
        assertEquals(1, ClipChunkLayout.aad(258, true)[8].toInt())
        assertEquals(1, ClipChunkLayout.aad(258, true)[6].toInt())
    }

    @Test
    fun backFromClipPlaybackReturnsToClipList() {
        assertEquals(PRACTICE_CLIPS_DESTINATION, backDestinationFor(practiceClipDestination("abc")))
        assertNull(backDestinationFor(PRACTICE_CLIPS_DESTINATION))
        assertNull(backDestinationFor("Settings"))
        assertEquals(SETTINGS_DESTINATION, backDestinationFor(ABOUT_DESTINATION))
        assertNull(backDestinationFor(RULES_DESTINATION))
        assertNull(backDestinationFor(SCOREKEEPING_DESTINATION))
        assertEquals(EQUIPMENT_DESTINATION, backDestinationFor("Racquets"))
        assertNull(backDestinationFor(EQUIPMENT_DESTINATION))
        assertTrue(practiceClipDestination("abc").startsWith(PRACTICE_CLIP_DESTINATION_PREFIX))
    }
}
