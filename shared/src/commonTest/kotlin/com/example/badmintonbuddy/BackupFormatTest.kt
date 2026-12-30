package com.example.badmintonbuddy

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class BackupFormatTest {
    // Small chunks so a few KB of data spans several chunks; low iterations keep the tests fast.
    private val chunk = 1024
    private val fastIterations = 1_000

    private val data = BackupData(
        drills = listOf(
            BackupDrill(
                completedAtMillis = 1_700_000_000_000, goalMode = "Rep Limit", totalSets = 2, totalReps = 24,
                paceSeconds = 2.5, zonesCount = 6, detailVersion = 1, activeSeconds = 95, targetReps = 12,
                directionsCsv = "FRONT_LEFT,BACK_RIGHT", sensorActive = true, measuredMoves = 20,
                averageSpeedMs = 2.34, topSpeedMs = 3.9, directionSpeeds = "FRONT_LEFT:10:23:39"
            ),
            BackupDrill(completedAtMillis = 1_600_000_000_000, goalMode = "Time Limit", totalSets = 1, totalReps = 8)
        ),
        matches = listOf(
            BackupMatch(1_700_000_100_000, 1_700_000_200_000, "SINGLES", "Ana", "", "Ben", "", 21, 3, true, 2, 1, "21-17;19-21;21-15", "COMPLETED")
        ),
        presets = listOf(BackupPreset(name = "Speed drill", goalMode = "Rep Limit", targetReps = 20, intervalSeconds = 1.5)),
        bookmarks = listOf(BackupBookmark("technique:serve", "Serving", "Serve", "Short serve"))
    )
    private val settings = BackupSettings(playerName = "Ana", skillLevel = "Advanced", darkModeEnabled = true, textScale = 1.2f)
    private val clipBytes = mapOf(
        "clip-a" to ByteArray(5_000) { (it * 7).toByte() },
        "clip-b" to ByteArray(chunk) { it.toByte() } // exactly one chunk
    )
    private val clips = listOf(
        BackupClip("clip-a", "Smash practice", 1_700_000_000_500, "Smash", 5_000, "UPLOADED"),
        BackupClip("clip-b", "Serve", 1_700_000_000_600, "", chunk.toLong(), "RECORDED")
    )

    private val source = object : BackupClipSource {
        override fun plainSize(id: String) = clipBytes.getValue(id).size.toLong()
        override fun copyTo(id: String, out: BackupOutput) {
            val bytes = clipBytes.getValue(id)
            // Several small writes, like the chunked clip decryption.
            bytes.toList().chunked(700).forEach { out.write(it.toByteArray()) }
        }
    }

    private class CollectingSink : BackupClipSink {
        val stored = mutableMapOf<String, ByteArray>()
        override fun store(clip: BackupClip, size: Long, input: BackupInput) {
            val out = ByteArrayBackupOutput()
            val buffer = ByteArray(333)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            stored[clip.id] = out.toByteArray()
        }
    }

    private fun manifest(includesVideos: Boolean, formatVersion: Int = BackupFormat.FORMAT_VERSION) = BackupManifest(
        formatVersion = formatVersion, appVersion = "1.0", schemaVersion = 9, createdAtMillis = 1_700_000_300_000,
        counts = data.counts(if (includesVideos) clips.size else 0), includesVideos = includesVideos
    )

    private fun backup(password: String = "correct horse", includeVideos: Boolean = true, iterations: Int = fastIterations): ByteArray {
        val header = BackupCrypto.newHeader(iterations, chunk)
        val key = BackupCrypto.deriveKeyBlocking(password, header)
        val out = ByteArrayBackupOutput()
        BackupArchive.write(out, header, key, manifest(includeVideos), settings, data, clips, if (includeVideos) source else null)
        return out.toByteArray()
    }

    private fun restore(file: ByteArray, password: String = "correct horse", sink: BackupClipSink? = null): BackupContents {
        val input = ByteArrayBackupInput(file)
        val (header, key) = BackupArchive.openBlocking(input, password)
        return BackupArchive.read(input, header, key, sink)
    }

    private fun assertDamaged(block: () -> Unit) {
        val e = assertFailsWith<BackupException> { block() }
        assertEquals(BackupMessages.WRONG_PASSWORD_OR_DAMAGED, e.message)
    }

    private val headerSize = BackupCrypto.newHeader(fastIterations, chunk).encode().size
    private val cipherChunk = chunk + ClipChunkLayout.OVERHEAD

    @Test
    fun roundTripRestoresIdenticalDataSettingsAndVideos() {
        val file = backup()
        val sink = CollectingSink()
        val restored = restore(file, sink = sink)
        assertEquals(data, restored.data)
        assertEquals(settings, restored.settings)
        assertEquals(manifest(true), restored.manifest)
        assertEquals(clips, restored.clips)
        clipBytes.forEach { (id, bytes) -> assertContentEquals(bytes, sink.stored[id], "video $id") }
    }

    @Test
    fun roundTripAtTheRealIterationCount() {
        val restored = restore(backup(includeVideos = false, iterations = BackupCrypto.ITERATIONS))
        assertEquals(data, restored.data)
        assertTrue(restored.clips.isEmpty())
    }

    @Test
    fun savedFileContainsNoPlaintext() {
        val file = backup().decodeToString()
        listOf("manifest.json", "Speed drill", "Ana", "Smash practice").forEach {
            assertTrue(it !in file, "\"$it\" must not appear unencrypted")
        }
        assertTrue(file.startsWith("BBBK"))
    }

    @Test
    fun wrongPasswordFailsCleanly() = assertDamaged { restore(backup(), password = "wrong password") }

    @Test
    fun flippedByteInAnyChunkFails() {
        val file = backup()
        for (position in listOf(headerSize + 20, headerSize + cipherChunk + 100, file.size - 5)) {
            val copy = file.copyOf().also { it[position] = (it[position].toInt() xor 0x01).toByte() }
            assertDamaged { restore(copy) }
        }
    }

    @Test
    fun editedHeaderFails() {
        val file = backup()
        // The last salt byte: authenticated through the key and every chunk's AAD.
        val copy = file.copyOf().also { it[headerSize - 5] = (it[headerSize - 5].toInt() xor 0x01).toByte() }
        assertDamaged { restore(copy) }
    }

    @Test
    fun truncatedFileFails() {
        val file = backup()
        assertDamaged { restore(file.copyOf(file.size - 1)) } // mid-chunk
        val chunks = (file.size - headerSize + cipherChunk - 1) / cipherChunk
        assertDamaged { restore(file.copyOf(headerSize + (chunks - 1) * cipherChunk)) } // last chunk dropped exactly
        assertDamaged { restore(file.copyOf(headerSize)) } // no chunks at all
    }

    @Test
    fun reorderedChunksFail() {
        val file = backup()
        val first = file.copyOfRange(headerSize, headerSize + cipherChunk)
        val second = file.copyOfRange(headerSize + cipherChunk, headerSize + 2 * cipherChunk)
        val swapped = file.copyOf()
        second.copyInto(swapped, headerSize)
        first.copyInto(swapped, headerSize + cipherChunk)
        assertDamaged { restore(swapped) }
    }

    @Test
    fun notABackupIsRecognised() {
        val e = assertFailsWith<BackupException> { restore("PK\u0003\u0004 hello".encodeToByteArray()) }
        assertEquals(BackupMessages.NOT_A_BACKUP, e.message)
    }

    @Test
    fun newerContainerVersionIsRefusedBeforeDecrypting() {
        val file = backup()
        file[5] = (BackupCrypto.CONTAINER_VERSION + 1).toByte()
        val e = assertFailsWith<BackupException> { restore(file) }
        assertEquals(BackupMessages.NEWER_FORMAT, e.message)
    }

    @Test
    fun newerDataFormatIsRefused() {
        val header = BackupCrypto.newHeader(fastIterations, chunk)
        val key = BackupCrypto.deriveKeyBlocking("correct horse", header)
        val out = ByteArrayBackupOutput()
        BackupArchive.write(out, header, key, manifest(false, BackupFormat.FORMAT_VERSION + 1), settings, data, emptyList(), null)
        val e = assertFailsWith<BackupException> { restore(out.toByteArray()) }
        assertEquals(BackupMessages.NEWER_FORMAT, e.message)
    }

    @Test
    fun olderFormatWithMissingFieldsImportsWithDefaults() {
        // As an early writer would have produced it: summary-only drills, no settings file, extra unknown keys.
        val header = BackupCrypto.newHeader(fastIterations, chunk)
        val key = BackupCrypto.deriveKeyBlocking("correct horse", header)
        val out = ByteArrayBackupOutput()
        val entries = listOf(
            BackupFormat.MANIFEST to """{"formatVersion":1,"createdAtMillis":5}""".encodeToByteArray(),
            BackupFormat.DATA to """{"drills":[{"completedAtMillis":42,"goalMode":"Rep Limit","totalReps":9,"legacy":true}],
                "matches":[{"createdAtMillis":7,"nameA1":"Ana","nameB1":"Ben"}]}""".encodeToByteArray()
        )
        BackupArchive.writeEntries(out, header, key, entries, emptyList(), null)
        val restored = restore(out.toByteArray())
        val drill = restored.data.drills.single()
        assertEquals(9, drill.totalReps)
        assertEquals(0, drill.detailVersion)
        assertEquals(null, drill.averageSpeedMs)
        assertEquals("", drill.directionSpeeds)
        val match = restored.data.matches.single()
        assertEquals(7, match.updatedAtMillis, "missing updatedAt falls back to the creation time")
        assertEquals("COMPLETED", match.status)
        assertTrue(restored.data.presets.isEmpty() && restored.data.bookmarks.isEmpty())
        assertEquals(BackupSettings(), restored.settings, "missing settings leave the phone's settings alone")
        assertEquals(BackupCounts(), restored.manifest.counts)
    }

    @Test
    fun clipNotInTheIndexIsRejected() {
        val header = BackupCrypto.newHeader(fastIterations, chunk)
        val key = BackupCrypto.deriveKeyBlocking("pw123456", header)
        val out = ByteArrayBackupOutput()
        val json = BackupFormat.json
        val entries = listOf(
            BackupFormat.MANIFEST to json.encodeToString(BackupManifest.serializer(), manifest(true)).encodeToByteArray(),
            BackupFormat.DATA to "{}".encodeToByteArray(),
            BackupFormat.CLIP_INDEX to "[]".encodeToByteArray(),
            "clips/../../evil.mp4" to ByteArray(10)
        )
        BackupArchive.writeEntries(out, header, key, entries, emptyList(), null)
        assertDamaged { restore(out.toByteArray(), password = "pw123456", sink = CollectingSink()) }
    }

    @Test
    fun zipInsideIsReadableByStandardTools() {
        // Central directory + end record are present, so the decrypted stream is a normal ZIP.
        val out = ByteArrayBackupOutput()
        val zip = ZipWriter(out)
        zip.putEntry("a.txt", "hello".encodeToByteArray())
        val streamed = zip.beginEntry("b.bin", 3)
        streamed.write(byteArrayOf(1, 2, 3))
        streamed.finish()
        zip.finish()
        val bytes = out.toByteArray()
        assertEquals(0x50, bytes[0].toInt()); assertEquals(0x4b, bytes[1].toInt())
        val end = bytes.size - 22
        assertEquals(0x06054b50L, ZipWriter.readLe(bytes, end, 4))
        assertEquals(2L, ZipWriter.readLe(bytes, end + 10, 2))
        assertEquals(0x3610A686L, Crc32().apply { update("hello".encodeToByteArray()) }.value)
    }

    @Test
    fun passwordRules() {
        assertEquals("Use at least 8 characters.", BackupCrypto.passwordProblem("short", "short"))
        assertEquals("The passwords don't match.", BackupCrypto.passwordProblem("longenough", "longenougH"))
        assertEquals(null, BackupCrypto.passwordProblem("longenough", "longenough"))
    }

    @Test
    fun fileNamesAndEstimate() {
        assertEquals("BadmintonBuddy-backup-2026-11-30.bbbackup", BackupFormat.defaultFileName("2026-11-30"))
        assertEquals(
            "About 240.0 MB with videos, 1.0 MB without",
            backupSizeEstimateLabel(1_048_576, 239L * 1_048_576)
        )
    }
}
