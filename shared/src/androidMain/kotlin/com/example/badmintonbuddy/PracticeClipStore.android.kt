package com.example.badmintonbuddy

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Clips live in `filesDir/practice_clips` (app-private, never shared/external storage) and are
 * encrypted with a non-exportable AES-256-GCM Android Keystore key, chunk by chunk (see [ClipChunkLayout]).
 * The metadata index is a single GCM-encrypted JSON blob in the same folder.
 */
actual object PracticeClipStore {
    actual val isSupported: Boolean = true

    private const val DIR = "practice_clips"
    private const val INDEX_FILE = "index.enc"
    private val mutex = Mutex()
    private val CLIP_ID = Regex("[A-Za-z0-9-]+")

    /** Clip ids are UUIDs we generate; anything else could escape the clip folder, so it is rejected. */
    private fun isValidId(id: String): Boolean = id.length <= 64 && CLIP_ID.matches(id)

    private fun dir(): File {
        val context = checkNotNull(AndroidAppContext.applicationContext) { "App storage is not ready yet." }
        return File(context.filesDir, DIR).apply { mkdirs() }
    }

    /** The encrypted file for [id], only if it is a known clip in the index. */
    internal suspend fun clipFile(id: String): File? {
        if (!isValidId(id)) return null
        val known = mutex.withLock { readIndex().any { it.id == id } }
        return File(dir(), "$id.clip").takeIf { known && it.isFile }
    }

    actual suspend fun list(): List<PracticeClip> = withContext(Dispatchers.IO) {
        mutex.withLock { PracticeClipRules.sorted(readIndex()) }
    }

    actual suspend fun update(clip: PracticeClip) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeIndex(PracticeClipRules.applyEdit(readIndex(), clip))
        }
    }

    actual suspend fun saveReview(id: String, review: ClipReview) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val index = readIndex()
            // An index that can't be read decodes as empty; never write that back over the real one.
            if (index.none { it.id == id }) throw IOException("This clip is no longer available.")
            writeIndex(PracticeClipRules.applyReview(index, id, review))
        }
    }

    actual suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        if (!isValidId(id)) return@withContext
        mutex.withLock {
            val index = readIndex()
            if (index.none { it.id == id }) return@withLock
            File(dir(), "$id.clip").delete()
            writeIndex(index.filterNot { it.id == id })
        }
    }

    actual suspend fun deleteAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Every file in the private clip folder: encrypted clips, partial imports and the index.
            dir().listFiles()?.forEach { it.delete() }
            // And any still shared from them, which is a plain image in the cache.
            AndroidAppContext.applicationContext?.let(::clearSharedStills)
            Unit
        }
    }

    actual fun formatDate(millis: Long): String =
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(millis))

    /** Encrypts a captured temp video into private storage and records its metadata. Caller deletes [source]. */
    internal suspend fun importCapture(source: File): PracticeClip = withContext(Dispatchers.IO) {
        val length = source.length()
        if (length <= 0) throw IOException("The recording was empty.")
        val id = UUID.randomUUID().toString()
        val partial = File(dir(), "$id.clip.part")
        try {
            ClipCrypto.encryptFile(source, length, partial)
            val target = File(dir(), "$id.clip")
            if (!partial.renameTo(target)) throw IOException("Could not finalise the encrypted clip.")
            mutex.withLock {
                val existing = readIndex()
                val clip = PracticeClip(
                    id = id,
                    title = PracticeClipRules.defaultTitle(existing.size),
                    createdAtMillis = System.currentTimeMillis(),
                    sizeBytes = length
                )
                writeIndex(existing + clip)
                clip
            }
        } finally {
            partial.delete()
        }
    }

    /**
     * Encrypts a video the user picked (a content:// [uri]) straight from its input stream into private
     * storage. No plaintext copy is written: bytes go stream → memory chunk → AES-GCM → `.clip.part`.
     * The original video is only read, never modified. Throws [ClipImportException] with a user message.
     */
    internal suspend fun importUpload(uri: Uri): PracticeClip = withContext(Dispatchers.IO) {
        val context = AndroidAppContext.applicationContext
            ?: throw ClipImportException("App storage is not ready yet. Try again in a moment.")
        val resolver = context.contentResolver
        val (fileName, declaredSize) = queryNameAndSize(resolver, uri)
        val clipDir = dir()
        PracticeClipRules.uploadProblem(declaredSize, clipDir.usableSpace)?.let { throw ClipImportException(it) }

        val id = UUID.randomUUID().toString()
        val partial = File(clipDir, "$id.clip.part")
        try {
            val input = try {
                resolver.openInputStream(uri)
            } catch (e: Exception) {
                throw ClipImportException(PracticeClipRules.UNREADABLE_VIDEO_MESSAGE, e)
            } ?: throw ClipImportException(PracticeClipRules.UNREADABLE_VIDEO_MESSAGE)
            val written = try {
                input.use { ClipCrypto.encryptStream(it, partial, PracticeClipRules.MAX_UPLOAD_BYTES) }
            } catch (e: ClipImportException) {
                throw e
            } catch (e: IOException) {
                val outOfSpace = clipDir.usableSpace < PracticeClipRules.STORAGE_MARGIN_BYTES
                throw ClipImportException(
                    if (outOfSpace) PracticeClipRules.NO_STORAGE_MESSAGE else PracticeClipRules.UNREADABLE_VIDEO_MESSAGE, e
                )
            }
            val target = File(clipDir, "$id.clip")
            if (!partial.renameTo(target)) throw ClipImportException("Could not finalise the encrypted clip.")
            mutex.withLock {
                val existing = readIndex()
                val clip = PracticeClip(
                    id = id,
                    title = PracticeClipRules.titleFromFileName(fileName, PracticeClipRules.defaultTitle(existing.size)),
                    createdAtMillis = System.currentTimeMillis(),
                    sizeBytes = written,
                    source = ClipSource.UPLOADED
                )
                try {
                    writeIndex(existing + clip)
                } catch (e: Exception) {
                    target.delete()
                    throw ClipImportException("Couldn't save the clip details.", e)
                }
                clip
            }
        } finally {
            partial.delete()
        }
    }

    /** Display name and size from the provider; either may be missing. */
    private fun queryNameAndSize(resolver: ContentResolver, uri: Uri): Pair<String?, Long?> = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null to null
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) cursor.getString(nameIndex) else null
            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
            name to size?.takeIf { it >= 0 }
        }
    }.getOrNull() ?: (null to null)

    // ---------- backup & restore ----------

    private const val STAGING_DIR = "practice_clips_restore"
    private const val REPLACED_DIR = "practice_clips_replaced"

    private fun appFilesDir(): File =
        checkNotNull(AndroidAppContext.applicationContext) { "App storage is not ready yet." }.filesDir

    /** Size of a stored clip's video, worked out from the encrypted file's length and header. */
    internal fun plainSize(id: String): Long {
        require(isValidId(id))
        val file = File(dir(), "$id.clip")
        val magic = ByteArray(ClipChunkLayout.MAGIC_SIZE)
        RandomAccessFile(file, "r").use { it.readFully(magic) }
        val headerSize = if (magic.contentEquals(ClipCrypto.MAGIC_V2)) ClipChunkLayout.V2_HEADER_SIZE else ClipChunkLayout.MAGIC_SIZE
        return ClipChunkLayout.plainLength(file.length(), headerSize)
    }

    /**
     * Decrypts a stored clip chunk by chunk straight into [out] (the encrypted backup stream); no
     * plaintext touches disk and at most one 256 KB chunk is in memory.
     */
    internal fun copyPlain(id: String, out: BackupOutput) {
        require(isValidId(id))
        RandomAccessFile(File(dir(), "$id.clip"), "r").use { raf ->
            val clipKey = ClipCrypto.openClipKey(raf)
            val length = raf.length()
            val count = ClipChunkLayout.chunkCount(length, clipKey.headerSize)
            val cipher = ClipCrypto.newCipher()
            val buffer = ByteArray(ClipChunkLayout.CIPHER_CHUNK)
            for (index in 0 until count) {
                val start = ClipChunkLayout.chunkOffset(index, clipKey.headerSize)
                val size = minOf(ClipChunkLayout.CIPHER_CHUNK.toLong(), length - start).toInt()
                raf.seek(start)
                raf.readFully(buffer, 0, size)
                val data = if (size == buffer.size) buffer else buffer.copyOf(size)
                val plain = ClipCrypto.decryptChunk(cipher, data, index, index == count - 1, clipKey.key)
                out.write(plain)
                plain.fill(0)
            }
        }
    }

    /**
     * A fresh, empty folder for clips being restored. If a previous restore was interrupted while old
     * clips were set aside, they are put back first.
     */
    internal fun newStagingDir(): File {
        val replaced = File(appFilesDir(), REPLACED_DIR)
        replaced.listFiles()?.forEach { file ->
            val original = File(dir(), file.name)
            if (!original.exists()) file.renameTo(original)
        }
        replaced.deleteRecursively()
        return File(appFilesDir(), STAGING_DIR).apply { deleteRecursively(); mkdirs() }
    }

    /** Re-encrypts one restored video into [staging] with this phone's Keystore-wrapped keys. */
    internal fun stageClip(staging: File, id: String, size: Long, input: InputStream) {
        if (!isValidId(id)) throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
        if (staging.usableSpace < ClipChunkLayout.encryptedLength(size) + PracticeClipRules.STORAGE_MARGIN_BYTES) {
            throw BackupException("Not enough free storage to restore the form videos. Free up some space and try again.")
        }
        val target = File(staging, "$id.clip")
        val written = try {
            ClipCrypto.encryptStream(input, target, size)
        } catch (e: ClipImportException) {
            throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED, e)
        }
        if (written != size) throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
    }

    /** Holds the clip lock for a whole restore, so nothing else changes the clips half-way. */
    internal suspend fun <T> withRestoreLock(block: suspend (ClipRestoreScope) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block(ClipRestoreScope(readIndex().mapTo(HashSet()) { it.id })) }
    }

    internal class ClipRestoreScope(val currentIds: Set<String>) {
        fun prepare(staging: File, clips: List<BackupClip>, replace: Boolean) = ClipRestore(staging, clips, replace)
    }

    /**
     * Moves staged clips into place. [apply] runs inside the database transaction; on any failure
     * [undo] puts the old clips, files and index back exactly as they were.
     */
    internal class ClipRestore(private val staging: File, private val clips: List<BackupClip>, private val replace: Boolean) {
        private val replacedDir = File(appFilesDir(), REPLACED_DIR)
        private val movedIn = mutableListOf<File>()
        private val setAside = mutableListOf<Pair<File, File>>()
        private var oldIndex: List<PracticeClip>? = null

        fun apply() {
            val existing = readIndex()
            oldIndex = existing
            if (replace) {
                replacedDir.mkdirs()
                dir().listFiles { f -> f.name.endsWith(".clip") }?.forEach { file ->
                    val aside = File(replacedDir, file.name)
                    if (!file.renameTo(aside)) throw IOException("Couldn't set aside an old clip.")
                    setAside += file to aside
                }
            }
            val kept = if (replace) emptyList() else existing
            val keptIds = kept.mapTo(HashSet()) { it.id }
            val added = mutableListOf<PracticeClip>()
            for (clip in clips) {
                if (clip.id in keptIds) continue
                val source = File(staging, "${clip.id}.clip")
                val target = File(dir(), "${clip.id}.clip")
                // A file not in the index is an orphan (never shown), so it can go.
                target.delete()
                if (!source.renameTo(target)) throw IOException("Couldn't move a restored clip into place.")
                movedIn += target
                added += clip.toPracticeClip()
            }
            writeIndex(kept + added)
        }

        fun undo() {
            movedIn.forEach { it.delete() }
            setAside.forEach { (original, aside) -> aside.renameTo(original) }
            oldIndex?.let { runCatching { writeIndex(it) } }
            movedIn.clear(); setAside.clear(); oldIndex = null
            staging.deleteRecursively()
            // Only an empty folder goes; anything left is put back by the next newStagingDir().
            if (replacedDir.list().isNullOrEmpty()) replacedDir.delete()
        }

        fun finish() {
            replacedDir.deleteRecursively()
            staging.deleteRecursively()
        }
    }

    private fun readIndex(): List<PracticeClip> {
        val file = File(dir(), INDEX_FILE)
        if (!file.isFile) return emptyList()
        val plain = runCatching { ClipCrypto.decryptBlob(file.readBytes()) }.getOrNull() ?: return emptyList()
        // Drop entries whose encrypted file has gone missing.
        return PracticeClipRules.decodeIndex(plain.decodeToString())
            .filter { File(dir(), "${it.id}.clip").isFile }
    }

    private fun writeIndex(clips: List<PracticeClip>) {
        val tmp = File(dir(), "$INDEX_FILE.tmp")
        tmp.writeBytes(ClipCrypto.encryptBlob(PracticeClipRules.encodeIndex(clips).encodeToByteArray()))
        val target = File(dir(), INDEX_FILE)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw IOException("Could not save clip details.")
        }
    }
}


/**
 * Envelope encryption: each clip gets a random software AES-256-GCM key; only that 32-byte key is encrypted
 * with the hardware-backed Keystore key. Bulk chunk crypto then runs at software AES speed (fast playback),
 * while the file on disk still can't be decrypted without the device's Keystore.
 */
internal object ClipCrypto {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "badminton_buddy_practice_clip_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = ClipChunkLayout.TAG_SIZE * 8
    val MAGIC_V1 = byteArrayOf('B'.code.toByte(), 'B'.code.toByte(), 'C'.code.toByte(), 1)
    val MAGIC_V2 = byteArrayOf('B'.code.toByte(), 'B'.code.toByte(), 'C'.code.toByte(), 2)
    private val random = SecureRandom()

    /** Key and header size needed to read one clip. */
    class ClipKey(val key: SecretKey, val headerSize: Int)

    /** Wraps each clip's key and the index. Host tests, which have no Keystore, swap in a software key. */
    internal var masterKey: () -> SecretKey = ::keystoreKey

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    fun encryptFile(source: File, length: Long, target: File) {
        val written = source.inputStream().use { encryptStream(it, target, Long.MAX_VALUE) }
        if (written != length) throw IOException("The recording changed while it was being saved.")
    }

    /**
     * Encrypts [input] into [target] as a v2 clip (per-clip key wrapped by the Keystore key, 256 KB
     * AES-256-GCM chunks). The stream length needn't be known: one chunk of look-ahead tells us which
     * chunk is last for its AAD. Throws [ClipImportException] if the stream is empty or exceeds [maxBytes].
     * Returns the number of plaintext bytes encrypted.
     */
    fun encryptStream(input: InputStream, target: File, maxBytes: Long): Long {
        val rawKey = ByteArray(ClipChunkLayout.DATA_KEY_SIZE).also(random::nextBytes)
        val dataKey = SecretKeySpec(rawKey, "AES")
        val wrapped = encryptBlob(rawKey)
        rawKey.fill(0)
        check(wrapped.size == ClipChunkLayout.WRAPPED_KEY_SIZE) { "Unexpected wrapped key size." }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        var current = ByteArray(ClipChunkLayout.PLAIN_CHUNK)
        var next = ByteArray(ClipChunkLayout.PLAIN_CHUNK)
        val iv = ByteArray(ClipChunkLayout.IV_SIZE)
        try {
            var currentSize = readChunk(input, current)
            if (currentSize == 0) throw ClipImportException(PracticeClipRules.EMPTY_VIDEO_MESSAGE)
            var total = 0L
            var index = 0L
            target.outputStream().buffered(1 shl 16).use { out ->
                out.write(MAGIC_V2)
                out.write(wrapped)
                while (true) {
                    total += currentSize
                    if (total > maxBytes) throw ClipImportException(PracticeClipRules.tooLargeMessage(null))
                    val nextSize = if (currentSize == ClipChunkLayout.PLAIN_CHUNK) readChunk(input, next) else 0
                    val isLast = nextSize == 0
                    random.nextBytes(iv)
                    cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, iv))
                    cipher.updateAAD(ClipChunkLayout.aad(index, isLast))
                    out.write(iv)
                    out.write(cipher.doFinal(current, 0, currentSize))
                    if (isLast) break
                    current = next.also { next = current }
                    currentSize = nextSize
                    index++
                }
            }
            return total
        } finally {
            // Wipe plaintext video from memory.
            current.fill(0)
            next.fill(0)
        }
    }

    /** Reads until [buffer] is full or the stream ends; returns the bytes read. */
    private fun readChunk(input: InputStream, buffer: ByteArray): Int {
        var filled = 0
        while (filled < buffer.size) {
            val read = input.read(buffer, filled, buffer.size - filled)
            if (read < 0) break
            filled += read
        }
        return filled
    }

    /** Reads the header and unwraps the clip key (one Keystore operation). */
    fun openClipKey(raf: RandomAccessFile): ClipKey {
        val magic = ByteArray(ClipChunkLayout.MAGIC_SIZE)
        raf.seek(0)
        raf.readFully(magic)
        return when {
            magic.contentEquals(MAGIC_V2) -> {
                val wrapped = ByteArray(ClipChunkLayout.WRAPPED_KEY_SIZE)
                raf.readFully(wrapped)
                val raw = decryptBlob(wrapped)
                val key = SecretKeySpec(raw, "AES")
                raw.fill(0)
                ClipKey(key, ClipChunkLayout.V2_HEADER_SIZE)
            }
            // Clips saved before envelope encryption: still readable, just slower.
            magic.contentEquals(MAGIC_V1) -> ClipKey(masterKey(), ClipChunkLayout.MAGIC_SIZE)
            else -> throw IOException("Unrecognised clip format.")
        }
    }

    fun decryptChunk(cipher: Cipher, data: ByteArray, index: Long, isLast: Boolean, key: SecretKey): ByteArray {
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, data, 0, ClipChunkLayout.IV_SIZE))
        cipher.updateAAD(ClipChunkLayout.aad(index, isLast))
        return cipher.doFinal(data, ClipChunkLayout.IV_SIZE, data.size - ClipChunkLayout.IV_SIZE)
    }

    fun newCipher(): Cipher = Cipher.getInstance(TRANSFORMATION)

    fun encryptBlob(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decryptBlob(packed: ByteArray): ByteArray {
        require(packed.size > ClipChunkLayout.OVERHEAD)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(TAG_BITS, packed, 0, ClipChunkLayout.IV_SIZE))
        return cipher.doFinal(packed, ClipChunkLayout.IV_SIZE, packed.size - ClipChunkLayout.IV_SIZE)
    }
}

/**
 * Random-access reader that decrypts a clip in memory, so the player never sees plaintext on disk.
 * Keeps a small LRU of decrypted chunks because the extractor jumps between the index (often at the end
 * of an MP4) and the interleaved audio/video data.
 */
internal class EncryptedClipReader(file: File) : Closeable {
    private companion object {
        const val CACHE_CHUNKS = 12 // ~3 MB of decrypted video held in memory
    }

    private val raf = RandomAccessFile(file, "r")
    private val clipKey: ClipCrypto.ClipKey
    private val encryptedLength: Long
    private val plainLength: Long
    private val chunkCount: Long
    private val cipher = ClipCrypto.newCipher()
    private val cache = object : LinkedHashMap<Long, ByteArray>(CACHE_CHUNKS * 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?) = size > CACHE_CHUNKS
    }

    init {
        try {
            clipKey = ClipCrypto.openClipKey(raf)
            encryptedLength = raf.length()
            plainLength = ClipChunkLayout.plainLength(encryptedLength, clipKey.headerSize)
            chunkCount = ClipChunkLayout.chunkCount(encryptedLength, clipKey.headerSize)
            if (chunkCount == 0L) throw IOException("The clip is empty.")
        } catch (e: Exception) {
            raf.close()
            throw e as? IOException ?: IOException("This clip can't be unlocked.", e)
        }
    }

    /** Length of the decrypted video in bytes. */
    val size: Long get() = plainLength

    /** Fills [buffer] with decrypted bytes from [position]; returns the count, or -1 at the end. */
    @Synchronized
    fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= plainLength) return -1
        var pos = position
        var written = 0
        while (written < size && pos < plainLength) {
            val index = ClipChunkLayout.chunkIndexFor(pos)
            val chunk = chunk(index)
            val within = (pos - index * ClipChunkLayout.PLAIN_CHUNK).toInt()
            val count = minOf(size - written, chunk.size - within)
            if (count <= 0) break
            System.arraycopy(chunk, within, buffer, offset + written, count)
            written += count
            pos += count
        }
        return written
    }

    private fun chunk(index: Long): ByteArray {
        cache[index]?.let { return it }
        val start = ClipChunkLayout.chunkOffset(index, clipKey.headerSize)
        val length = minOf(ClipChunkLayout.CIPHER_CHUNK.toLong(), encryptedLength - start).toInt()
        val data = ByteArray(length)
        raf.seek(start)
        raf.readFully(data)
        val plain = try {
            ClipCrypto.decryptChunk(cipher, data, index, index == chunkCount - 1, clipKey.key)
        } catch (e: Exception) {
            throw IOException("Clip failed integrity check.", e)
        }
        cache[index] = plain
        return plain
    }

    @Synchronized
    override fun close() {
        // Wipe decrypted video from memory rather than waiting for GC.
        cache.values.forEach { it.fill(0) }
        cache.clear()
        raf.close()
    }
}
