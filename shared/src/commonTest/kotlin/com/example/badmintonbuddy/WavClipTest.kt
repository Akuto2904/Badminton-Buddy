package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WavClipTest {
    private val rate = 16_000

    /** Silence, then a loud square wave, then silence (lengths in milliseconds). */
    private fun wav(before: Int, sound: Int, after: Int, channels: Int = 1): ByteArray {
        val samples = ArrayList<Byte>()
        fun add(millis: Int, value: Int) = repeat(millis * rate / 1_000 * channels) { i ->
            val v = if (i / channels % 2 == 0) value else -value
            samples += v.toByte()
            samples += (v shr 8).toByte()
        }
        add(before, 10); add(sound, 8_000); add(after, 10)
        val data = samples.toByteArray()
        return WavClip.header(data.size, channels, rate) + data
    }

    @Test
    fun silenceIsTrimmedSoTheCallStartsAtOnce() {
        val clip = assertNotNull(WavClip.trimSilence(wav(before = 120, sound = 500, after = 300)))
        // 5 ms lead-in and 40 ms tail are kept so the word isn't clipped.
        assertEquals(545, WavClip.durationMillis(clip))
    }

    @Test
    fun stereoAndAlreadyTightClipsWork() {
        val stereo = assertNotNull(WavClip.trimSilence(wav(100, 200, 100, channels = 2)))
        assertEquals(245, WavClip.durationMillis(stereo))
        assertEquals(200, WavClip.durationMillis(WavClip.trimSilence(wav(0, 200, 0))!!))
    }

    @Test
    fun aSilentOrBrokenFileCountsAsAFailedRender() {
        assertNull(WavClip.trimSilence(wav(200, 0, 0)))
        assertNull(WavClip.trimSilence(ByteArray(0)))
        assertNull(WavClip.trimSilence("not a wav file at all".encodeToByteArray()))
        assertNull(WavClip.durationMillis(WavClip.header(0, 1, rate)), "header only")
    }

    @Test
    fun unsetDataSizeAndExtraChunksAreHandled() {
        val normal = wav(0, 200, 0)
        val streamed = normal.copyOf().also { for (i in 40..43) it[i] = 0xFF.toByte() }
        assertEquals(200, WavClip.durationMillis(streamed))
        val extra = "LIST".encodeToByteArray() + byteArrayOf(3, 0, 0, 0, 1, 2, 3, 0) // odd size, padded
        val withList = normal.copyOfRange(0, 36) + extra + normal.copyOfRange(36, normal.size)
        assertEquals(200, WavClip.durationMillis(withList))
    }

    @Test
    fun otherSampleFormatsAreLeftAlone() {
        val float = wav(100, 200, 100).also { it[20] = 3 }
        assertContentEquals(float, WavClip.trimSilence(float))
        assertEquals(400, WavClip.durationMillis(float))
    }

    @Test
    fun theTickIsShort() {
        assertEquals(30, WavClip.durationMillis(WavClip.tick()))
        assertTrue(WavClip.trimSilence(WavClip.tick()) != null, "audible")
    }

    @Test
    fun everyPhraseHasItsOwnFile() {
        assertEquals(CuePhrases.ALL.size, CuePhrases.ALL.map { it.id }.toSet().size)
        assertTrue(CuePhrases.ALL.all { Regex("[a-z0-9_]+").matches(it.id) })
        assertEquals("Back right", CuePhrases.corner(CourtDirection.BACK_RIGHT, CueStyle.CORNER_NAMES)?.text)
        assertEquals("Six", CuePhrases.corner(CourtDirection.BACK_RIGHT, CueStyle.NUMBERS)?.text)
        assertEquals("Next set", CuePhrases.set(11).text)
    }
}
