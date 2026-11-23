package com.example.badmintonbuddy

import android.media.MediaDataSource
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.File
import java.io.IOException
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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Clips live in `filesDir/practice_clips` (app-private, never shared/external storage) and are
 * encrypted with a non-exportable AES-256-GCM Android Keystore key, chunk by chunk (see [ClipChunkLayout]).
 * The metadata index is a single GCM-encrypted JSON blob in the same folder. Each entry records the
 * account that recorded it, and every operation is limited to the signed-in account's clips.
 */
actual object PracticeClipStore {
    actual val isSupported: Boolean = true

    private const val DIR = "practice_clips"
    private const val INDEX_FILE = "index.enc"
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PracticeClip.serializer())
    private val mutex = Mutex()
    private val CLIP_ID = Regex("[A-Za-z0-9-]+")

    /** Clip ids are UUIDs we generate; anything else could escape the clip folder, so it is rejected. */
    private fun isValidId(id: String): Boolean = id.length <= 64 && CLIP_ID.matches(id)

    private fun dir(): File {
        val context = checkNotNull(AndroidAppContext.applicationContext) { "App storage is not ready yet." }
        return File(context.filesDir, DIR).apply { mkdirs() }
    }

    private fun currentOwner(): String? = LocalAuthRepository.currentEmail.value

    /** The encrypted file for [id], only if it belongs to the signed-in account. */
    internal suspend fun clipFile(id: String): File? {
        if (!isValidId(id)) return null
        val owner = currentOwner() ?: return null
        val allowed = mutex.withLock { PracticeClipOwnership.canAccess(readOwnedIndex(owner), id, owner) }
        return File(dir(), "$id.clip").takeIf { allowed && it.isFile }
    }

    actual suspend fun list(): List<PracticeClip> = withContext(Dispatchers.IO) {
        val owner = currentOwner() ?: return@withContext emptyList()
        mutex.withLock { PracticeClipRules.sorted(PracticeClipOwnership.visibleTo(readOwnedIndex(owner), owner)) }
    }

    actual suspend fun update(clip: PracticeClip) = withContext(Dispatchers.IO) {
        val owner = currentOwner() ?: return@withContext
        mutex.withLock {
            writeIndex(PracticeClipOwnership.applyUpdate(readOwnedIndex(owner), clip, owner))
        }
    }

    actual suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        if (!isValidId(id)) return@withContext
        val owner = currentOwner() ?: return@withContext
        mutex.withLock {
            val index = readOwnedIndex(owner)
            // Another account's clip id is ignored, never deleted.
            if (!PracticeClipOwnership.canAccess(index, id, owner)) return@withLock
            File(dir(), "$id.clip").delete()
            writeIndex(index.filterNot { it.id == id })
        }
    }

    actual suspend fun deleteAllFor(ownerEmail: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Claim first so pre-per-account clips of the original account are erased too.
            val index = readOwnedIndex(ownerEmail)
            val ids = PracticeClipOwnership.idsOwnedBy(index, ownerEmail).toSet()
            if (ids.isEmpty()) return@withLock
            ids.forEach { File(dir(), "$it.clip").delete() }
            writeIndex(index.filterNot { it.id in ids })
        }
    }

    actual fun formatDate(millis: Long): String =
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(millis))

    /** Encrypts a captured temp video into private storage and records its metadata. Caller deletes [source]. */
    internal suspend fun importCapture(source: File): PracticeClip = withContext(Dispatchers.IO) {
        val owner = currentOwner() ?: throw IOException("Sign in to save practice clips.")
        val length = source.length()
        if (length <= 0) throw IOException("The recording was empty.")
        val id = UUID.randomUUID().toString()
        val partial = File(dir(), "$id.clip.part")
        try {
            ClipCrypto.encryptFile(source, length, partial)
            val target = File(dir(), "$id.clip")
            if (!partial.renameTo(target)) throw IOException("Could not finalise the encrypted clip.")
            mutex.withLock {
                val existing = readOwnedIndex(owner)
                val clip = PracticeClip(
                    id = id,
                    // Numbered per account: "Practice clip 3" means this account's third clip.
                    title = PracticeClipRules.defaultTitle(PracticeClipOwnership.visibleTo(existing, owner).size),
                    createdAtMillis = System.currentTimeMillis(),
                    sizeBytes = length,
                    ownerEmail = owner
                )
                writeIndex(existing + clip)
                clip
            }
        } finally {
            partial.delete()
        }
    }

    /**
     * The full index with [owner]'s pre-per-account clips claimed (persisted once). Callers must
     * still filter to [owner] before exposing anything.
     */
    private fun readOwnedIndex(owner: String): List<PracticeClip> {
        val index = readIndex()
        val claimed = PracticeClipOwnership.claimLegacy(index, owner, LocalAuthRepository.legacyHistoryOwner)
        if (claimed != index) writeIndex(claimed)
        return claimed
    }

    private fun readIndex(): List<PracticeClip> {
        val file = File(dir(), INDEX_FILE)
        if (!file.isFile) return emptyList()
        val plain = runCatching { ClipCrypto.decryptBlob(file.readBytes()) }.getOrNull() ?: return emptyList()
        // Drop entries whose encrypted file has gone missing.
        return runCatching { json.decodeFromString(serializer, plain.decodeToString()) }
            .getOrDefault(emptyList())
            .filter { File(dir(), "${it.id}.clip").isFile }
    }

    private fun writeIndex(clips: List<PracticeClip>) {
        val tmp = File(dir(), "$INDEX_FILE.tmp")
        tmp.writeBytes(ClipCrypto.encryptBlob(json.encodeToString(serializer, clips).encodeToByteArray()))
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
        val rawKey = ByteArray(ClipChunkLayout.DATA_KEY_SIZE).also(random::nextBytes)
        val dataKey = SecretKeySpec(rawKey, "AES")
        val wrapped = encryptBlob(rawKey)
        rawKey.fill(0)
        check(wrapped.size == ClipChunkLayout.WRAPPED_KEY_SIZE) { "Unexpected wrapped key size." }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        val chunks = (length + ClipChunkLayout.PLAIN_CHUNK - 1) / ClipChunkLayout.PLAIN_CHUNK
        val buffer = ByteArray(ClipChunkLayout.PLAIN_CHUNK)
        val iv = ByteArray(ClipChunkLayout.IV_SIZE)
        DataInputStream(source.inputStream().buffered(1 shl 16)).use { input ->
            target.outputStream().buffered(1 shl 16).use { out ->
                out.write(MAGIC_V2)
                out.write(wrapped)
                for (index in 0 until chunks) {
                    val size = minOf(ClipChunkLayout.PLAIN_CHUNK.toLong(), length - index * ClipChunkLayout.PLAIN_CHUNK).toInt()
                    input.readFully(buffer, 0, size)
                    random.nextBytes(iv)
                    cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, iv))
                    cipher.updateAAD(ClipChunkLayout.aad(index, index == chunks - 1))
                    out.write(iv)
                    out.write(cipher.doFinal(buffer, 0, size))
                }
            }
        }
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
            magic.contentEquals(MAGIC_V1) -> ClipKey(keystoreKey(), ClipChunkLayout.MAGIC_SIZE)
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
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decryptBlob(packed: ByteArray): ByteArray {
        require(packed.size > ClipChunkLayout.OVERHEAD)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(TAG_BITS, packed, 0, ClipChunkLayout.IV_SIZE))
        return cipher.doFinal(packed, ClipChunkLayout.IV_SIZE, packed.size - ClipChunkLayout.IV_SIZE)
    }
}

/**
 * Random-access, in-memory decrypting source so MediaPlayer never sees plaintext on disk.
 * Keeps a small LRU of decrypted chunks because the extractor jumps between the index (often at the end
 * of an MP4) and the interleaved audio/video data.
 */
internal class EncryptedClipDataSource(file: File) : MediaDataSource() {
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

    override fun getSize(): Long = plainLength

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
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
