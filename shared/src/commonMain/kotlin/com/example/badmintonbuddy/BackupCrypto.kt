package com.example.badmintonbuddy

import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A backup problem with a user-facing [message]. Nothing has been changed when one is thrown. */
class BackupException(override val message: String, cause: Throwable? = null) : Exception(message, cause)

object BackupMessages {
    const val WRONG_PASSWORD_OR_DAMAGED = "Wrong password or damaged file."
    const val NEWER_FORMAT = "Update Badminton Buddy to restore this backup."
    const val NOT_A_BACKUP = "This file isn't a Badminton Buddy backup."
    const val TOO_LARGE = "This backup is too large. Try again without form videos."
}

/** Minimal byte sink/source so the format code is shared and testable without java.io. */
interface BackupOutput {
    fun write(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size)
    /** Finishes the stream (the encrypting sink writes its last, authenticated chunk here). */
    fun close() {}
}

interface BackupInput {
    /** Reads up to [length] bytes; returns -1 at the end of the stream. */
    fun read(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Int
}

/** Reads exactly [length] bytes or returns how many were available before the end. */
internal fun BackupInput.readFully(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): Int {
    var filled = 0
    while (filled < length) {
        val n = read(bytes, offset + filled, length - filled)
        if (n < 0) break
        filled += n
    }
    return filled
}

class ByteArrayBackupOutput : BackupOutput {
    private var buffer = ByteArray(1024)
    var size = 0
        private set

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (size + length > buffer.size) buffer = buffer.copyOf(maxOf(buffer.size * 2, size + length))
        bytes.copyInto(buffer, size, offset, offset + length)
        size += length
    }

    fun toByteArray(): ByteArray = buffer.copyOf(size)
}

class ByteArrayBackupInput(private val data: ByteArray) : BackupInput {
    private var position = 0
    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (position >= data.size) return -1
        val n = minOf(length, data.size - position)
        data.copyInto(bytes, offset, position, position + n)
        position += n
        return n
    }
}

/**
 * Password-based encryption for backups, so a backup opens on any phone (the Keystore is never used:
 * its keys can't leave the device).
 *
 * File = header + chunks. Header: `BBBK` | container version (u16) | PBKDF2 iterations (u32) |
 * salt length (u8) | salt | plaintext chunk size (u32). The key is PBKDF2-HMAC-SHA256(password, salt,
 * iterations) → AES-256-GCM. Each chunk is IV(12) + ciphertext + tag(16), like form-video files
 * ([ClipChunkLayout]); its AAD is the whole header followed by [ClipChunkLayout.aad] (chunk index and
 * an is-last flag). So the header is authenticated, and a flipped byte, swapped chunks, a dropped
 * chunk or a truncated file all fail to decrypt.
 */
object BackupCrypto {
    val MAGIC = byteArrayOf('B'.code.toByte(), 'B'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    const val CONTAINER_VERSION = 1
    const val ITERATIONS = 600_000
    /** Upper bound read from a header, so a crafted file can't stall the phone. */
    const val MAX_ITERATIONS = 10_000_000
    const val SALT_SIZE = 16
    const val CHUNK_SIZE = ClipChunkLayout.PLAIN_CHUNK
    private const val MIN_CHUNK = 1024
    private const val MAX_CHUNK = 4 * 1024 * 1024
    const val MIN_PASSWORD_LENGTH = 8

    private val provider get() = CryptographyProvider.Default

    /** Why [password]/[confirmation] can't be used, or null when they can. */
    fun passwordProblem(password: String, confirmation: String): String? = when {
        password.length < MIN_PASSWORD_LENGTH -> "Use at least $MIN_PASSWORD_LENGTH characters."
        password != confirmation -> "The passwords don't match."
        else -> null
    }

    class Header(
        val version: Int,
        val iterations: Int,
        val salt: ByteArray,
        val chunkSize: Int
    ) {
        fun encode(): ByteArray {
            val out = ByteArray(MAGIC.size + 2 + 4 + 1 + salt.size + 4)
            var p = 0
            MAGIC.copyInto(out); p += MAGIC.size
            p = putInt(out, p, version, 2)
            p = putInt(out, p, iterations, 4)
            out[p++] = salt.size.toByte()
            salt.copyInto(out, p); p += salt.size
            putInt(out, p, chunkSize, 4)
            return out
        }

        companion object {
            /**
             * Reads and checks the header. A newer container version is refused before any
             * password work; anything malformed reads as "not a backup".
             */
            fun read(input: BackupInput): Header {
                val fixed = ByteArray(MAGIC.size + 2 + 4 + 1)
                if (input.readFully(fixed) != fixed.size || !fixed.copyOf(MAGIC.size).contentEquals(MAGIC)) {
                    throw BackupException(BackupMessages.NOT_A_BACKUP)
                }
                val version = getInt(fixed, MAGIC.size, 2)
                if (version > CONTAINER_VERSION) throw BackupException(BackupMessages.NEWER_FORMAT)
                if (version < 1) throw BackupException(BackupMessages.NOT_A_BACKUP)
                val iterations = getInt(fixed, MAGIC.size + 2, 4)
                val saltSize = fixed[fixed.size - 1].toInt() and 0xFF
                val rest = ByteArray(saltSize + 4)
                if (input.readFully(rest) != rest.size) throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
                val chunkSize = getInt(rest, saltSize, 4)
                if (iterations !in 1..MAX_ITERATIONS || saltSize < 8 || chunkSize !in MIN_CHUNK..MAX_CHUNK) {
                    throw BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
                }
                return Header(version, iterations, rest.copyOf(saltSize), chunkSize)
            }
        }
    }

    fun newHeader(iterations: Int = ITERATIONS, chunkSize: Int = CHUNK_SIZE): Header =
        Header(CONTAINER_VERSION, iterations, CryptographyRandom.nextBytes(SALT_SIZE), chunkSize)

    /** PBKDF2-HMAC-SHA256 → AES-256-GCM key. Slow by design (≈0.5 s at 600,000 iterations); see [deriveKey]. */
    fun deriveKeyBlocking(password: String, header: Header): AES.GCM.Key {
        val passwordBytes = password.encodeToByteArray()
        val raw = provider.get(PBKDF2)
            .secretDerivation(SHA256, header.iterations, 256.bits, header.salt)
            .deriveSecretToByteArrayBlocking(passwordBytes)
        passwordBytes.fill(0)
        try {
            return provider.get(AES.GCM).keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, raw)
        } finally {
            raw.fill(0)
        }
    }

    /** [deriveKeyBlocking] off the main thread. */
    suspend fun deriveKey(password: String, header: Header): AES.GCM.Key =
        withContext(Dispatchers.Default) { deriveKeyBlocking(password, header) }

    internal fun chunkAad(headerBytes: ByteArray, index: Long, isLast: Boolean): ByteArray =
        headerBytes + ClipChunkLayout.aad(index, isLast)

    private fun putInt(out: ByteArray, at: Int, value: Int, width: Int): Int {
        for (i in 0 until width) out[at + i] = (value ushr (8 * (width - 1 - i))).toByte()
        return at + width
    }

    private fun getInt(bytes: ByteArray, at: Int, width: Int): Int {
        var v = 0
        for (i in 0 until width) v = (v shl 8) or (bytes[at + i].toInt() and 0xFF)
        return v
    }
}

/**
 * Encrypts everything written to it into [out] as header + AES-GCM chunks. A full chunk is only
 * sealed once more data arrives, so the final chunk (possibly empty) is the one flagged as last in [close].
 */
class EncryptingBackupOutput(
    private val out: BackupOutput,
    header: BackupCrypto.Header,
    key: AES.GCM.Key
) : BackupOutput {
    private val headerBytes = header.encode()
    private val cipher = key.cipher()
    private val buffer = ByteArray(header.chunkSize)
    private var filled = 0
    private var index = 0L
    private var closed = false

    init {
        out.write(headerBytes)
    }

    override fun write(bytes: ByteArray, offset: Int, length: Int) {
        check(!closed) { "Backup stream already closed." }
        var p = offset
        val end = offset + length
        while (p < end) {
            if (filled == buffer.size) seal(isLast = false)
            val n = minOf(end - p, buffer.size - filled)
            bytes.copyInto(buffer, filled, p, p + n)
            filled += n
            p += n
        }
    }

    override fun close() {
        if (closed) return
        seal(isLast = true)
        closed = true
        buffer.fill(0)
        out.close()
    }

    private fun seal(isLast: Boolean) {
        val plain = buffer.copyOf(filled)
        // encryptBlocking returns IV(12) + ciphertext + tag(16), the clip chunk layout.
        out.write(cipher.encryptBlocking(plain, BackupCrypto.chunkAad(headerBytes, index, isLast)))
        plain.fill(0)
        filled = 0
        index++
    }
}

/**
 * Decrypts and authenticates chunk by chunk. Any failure (wrong key, edited byte, reordered or
 * missing chunk, truncation) throws [BackupException] with [BackupMessages.WRONG_PASSWORD_OR_DAMAGED].
 * The end of the plaintext is only reported after the chunk flagged as last has been verified.
 */
class DecryptingBackupInput(
    private val input: BackupInput,
    header: BackupCrypto.Header,
    key: AES.GCM.Key
) : BackupInput {
    private val headerBytes = header.encode()
    private val cipher = key.cipher()
    private val cipherChunk = header.chunkSize + ClipChunkLayout.OVERHEAD
    private val raw = ByteArray(cipherChunk)
    private var peeked = -1
    private var hasPeeked = false
    private var plain = ByteArray(0)
    private var plainPos = 0
    private var index = 0L
    private var finished = false

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (plainPos >= plain.size) {
            if (finished) return -1
            nextChunk()
        }
        val n = minOf(length, plain.size - plainPos)
        plain.copyInto(bytes, offset, plainPos, plainPos + n)
        plainPos += n
        return n
    }

    /** Reads to the end, verifying every remaining chunk. */
    fun drain() {
        val scratch = ByteArray(8192)
        while (read(scratch) >= 0) Unit
    }

    private fun nextChunk() {
        var filled = 0
        if (hasPeeked) {
            raw[0] = peeked.toByte(); filled = 1; hasPeeked = false
        }
        filled += input.readFully(raw, filled, cipherChunk - filled)
        val isLast = if (filled < cipherChunk) {
            true
        } else {
            val one = ByteArray(1)
            if (input.read(one, 0, 1) <= 0) true else { peeked = one[0].toInt(); hasPeeked = true; false }
        }
        if (filled < ClipChunkLayout.OVERHEAD) throw damaged(null)
        plain.fill(0)
        plain = try {
            cipher.decryptBlocking(raw.copyOf(filled), BackupCrypto.chunkAad(headerBytes, index, isLast))
        } catch (e: Exception) {
            throw damaged(e)
        }
        plainPos = 0
        index++
        if (isLast) finished = true
    }

    private fun damaged(cause: Throwable?) = BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED, cause)
}
