package com.example.badmintonbuddy

import androidx.media3.common.C
import java.io.File
import java.io.IOException
import javax.crypto.AEADBadTagException
import javax.crypto.KeyGenerator
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/**
 * The real clip encryption with a software key standing in for the Android Keystore, which host tests
 * don't have.
 */
class ClipEncryptionHostTest {
    private val keystoreKey = ClipCrypto.masterKey
    private val file = File.createTempFile("clip", ".enc")

    @BeforeTest
    fun useSoftwareKey() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        ClipCrypto.masterKey = { key }
    }

    @AfterTest
    fun restoreKey() {
        ClipCrypto.masterKey = keystoreKey
        file.delete()
    }

    private val review = ClipReview()
        .withShape(1_200_000, 33_333, ClipShape.of(DrawTool.CIRCLE, DrawColour.YELLOW, listOf(FramePoint(0.5f, 0.5f), FramePoint(0.7f, 0.5f))))
        .withShape(1_200_000, 33_333, ClipShape.of(DrawTool.ANGLE, DrawColour.CYAN, listOf(FramePoint(0f, 0f), FramePoint(0.5f, 0.5f), FramePoint(1f, 0f))))
        .withNote(1_233_000, "Contact point too low")

    @Test
    fun indexWithDrawingsRoundTripsAndIsNeverPlainText() {
        val clips = PracticeClipRules.applyReview(
            listOf(PracticeClip("a", "Smash", 1, tag = "Smash"), PracticeClip("b", "Serve", 2)), "a", review
        )
        val sealed = ClipCrypto.encryptBlob(PracticeClipRules.encodeIndex(clips).encodeToByteArray())
        file.writeBytes(sealed)

        val onDisk = file.readBytes().decodeToString()
        listOf("Contact", "drawings", "CIRCLE", "Smash").forEach { assertFalse(it in onDisk, "\"$it\" is readable on disk") }

        val read = PracticeClipRules.decodeIndex(ClipCrypto.decryptBlob(file.readBytes()).decodeToString())
        assertEquals(clips, read)
        assertEquals(StoredReview.Ready(review), ClipReviewCodec.decode(read.first().review))
    }

    @Test
    fun aTamperedIndexIsRejected() {
        val sealed = ClipCrypto.encryptBlob(PracticeClipRules.encodeIndex(listOf(PracticeClip("a", "A", 1))).encodeToByteArray())
        sealed[sealed.size / 2] = (sealed[sealed.size / 2] + 1).toByte()
        assertFailsWith<AEADBadTagException> { ClipCrypto.decryptBlob(sealed) }
    }

    @Test
    fun theReaderDecryptsAnyPartOfAClip() {
        // Three chunks and a bit, so reads cross chunk edges.
        val video = Random(7).nextBytes(ClipChunkLayout.PLAIN_CHUNK * 3 + 1234)
        ClipCrypto.encryptStream(video.inputStream(), file, Long.MAX_VALUE)
        EncryptedClipReader(file).use { reader ->
            assertEquals(video.size.toLong(), reader.size)
            val random = Random(8)
            repeat(200) {
                val from = random.nextInt(video.size)
                val buffer = ByteArray(random.nextInt(1, 400_000))
                val count = reader.readAt(from.toLong(), buffer, 0, buffer.size)
                assertEquals(minOf(buffer.size, video.size - from), count)
                assertContentEquals(video.copyOfRange(from, from + count), buffer.copyOf(count))
            }
            assertEquals(C.RESULT_END_OF_INPUT, reader.readAt(video.size.toLong(), ByteArray(1), 0, 1))
        }
    }

    @Test
    fun aDamagedClipFailsToRead() {
        ClipCrypto.encryptStream(ByteArray(5000) { 1 }.inputStream(), file, Long.MAX_VALUE)
        val bytes = file.readBytes()
        bytes[bytes.size - 100] = (bytes[bytes.size - 100] + 1).toByte()
        file.writeBytes(bytes)
        EncryptedClipReader(file).use { assertFailsWith<IOException> { it.readAt(0, ByteArray(10), 0, 10) } }
    }
}
