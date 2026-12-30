package com.example.badmintonbuddy

/** CRC-32 (IEEE), as used by ZIP. */
class Crc32 {
    private var crc = 0xFFFFFFFF.toInt()

    fun update(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size) {
        var c = crc
        for (i in offset until offset + length) {
            c = TABLE[(c xor bytes[i].toInt()) and 0xFF] xor (c ushr 8)
        }
        crc = c
    }

    val value: Long get() = (crc.inv().toLong() and 0xFFFFFFFFL)

    private companion object {
        val TABLE = IntArray(256) { n ->
            var c = n
            repeat(8) { c = if (c and 1 != 0) (0xEDB88320.toInt() xor (c ushr 1)) else (c ushr 1) }
            c
        }
    }
}

/**
 * Minimal streaming ZIP writer: STORED entries only (videos are already compressed; the JSON is small).
 * Entries of known content carry their CRC up front; streamed entries ([beginEntry]) declare their size,
 * set the data-descriptor flag and write the CRC afterwards, so a whole video never sits in memory.
 * Standard tools read the result through the central directory.
 */
class ZipWriter(private val out: BackupOutput) {
    private class Central(val name: ByteArray, val crc: Long, val size: Long, val offset: Long, val flags: Int)

    private val entries = mutableListOf<Central>()
    private var position = 0L
    private var open: EntryOutput? = null

    fun putEntry(name: String, bytes: ByteArray) {
        val crc = Crc32().apply { update(bytes) }.value
        val nameBytes = name.encodeToByteArray()
        val offset = position
        writeLocalHeader(nameBytes, FLAG_UTF8, crc, bytes.size.toLong())
        emit(bytes, 0, bytes.size)
        entries += Central(nameBytes, crc, bytes.size.toLong(), offset, FLAG_UTF8)
    }

    /** Starts a streamed entry of exactly [size] bytes; write them, then call [EntryOutput.finish]. */
    fun beginEntry(name: String, size: Long): EntryOutput {
        check(open == null) { "Previous entry not finished." }
        val nameBytes = name.encodeToByteArray()
        val offset = position
        val flags = FLAG_UTF8 or FLAG_DESCRIPTOR
        writeLocalHeader(nameBytes, flags, 0, size)
        return EntryOutput(nameBytes, size, offset, flags).also { open = it }
    }

    inner class EntryOutput internal constructor(
        private val name: ByteArray,
        private val size: Long,
        private val offset: Long,
        private val flags: Int
    ) : BackupOutput {
        private val crc = Crc32()
        private var written = 0L

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            written += length
            if (written > size) throw BackupException("A video changed while it was being backed up.")
            crc.update(bytes, offset, length)
            emit(bytes, offset, length)
        }

        fun finish() {
            if (written != size) throw BackupException("A video changed while it was being backed up.")
            val d = ByteArray(16)
            le(d, 0, SIG_DESCRIPTOR, 4); le(d, 4, crc.value, 4); le(d, 8, size, 4); le(d, 12, size, 4)
            emit(d, 0, d.size)
            entries += Central(name, crc.value, size, this.offset, flags)
            open = null
        }
    }

    /** Writes the central directory and end record; does not close [out]. */
    fun finish() {
        check(open == null) { "Entry not finished." }
        val start = position
        for (e in entries) {
            val h = ByteArray(46)
            le(h, 0, SIG_CENTRAL, 4); le(h, 4, 20, 2); le(h, 6, 20, 2); le(h, 8, e.flags.toLong(), 2)
            le(h, 10, 0, 2); le(h, 12, DOS_TIME, 2); le(h, 14, DOS_DATE, 2)
            le(h, 16, e.crc, 4); le(h, 20, e.size, 4); le(h, 24, e.size, 4)
            le(h, 28, e.name.size.toLong(), 2); le(h, 42, e.offset, 4)
            emit(h, 0, h.size)
            emit(e.name, 0, e.name.size)
        }
        val end = ByteArray(22)
        le(end, 0, SIG_END, 4)
        le(end, 8, entries.size.toLong(), 2); le(end, 10, entries.size.toLong(), 2)
        le(end, 12, position - start, 4); le(end, 16, start, 4)
        emit(end, 0, end.size)
    }

    private fun writeLocalHeader(name: ByteArray, flags: Int, crc: Long, size: Long) {
        if (size > MAX_32) throw BackupException(BackupMessages.TOO_LARGE)
        val h = ByteArray(30)
        le(h, 0, SIG_LOCAL, 4); le(h, 4, 20, 2); le(h, 6, flags.toLong(), 2); le(h, 8, 0, 2)
        le(h, 10, DOS_TIME, 2); le(h, 12, DOS_DATE, 2)
        le(h, 14, crc, 4); le(h, 18, size, 4); le(h, 22, size, 4)
        le(h, 26, name.size.toLong(), 2)
        emit(h, 0, h.size)
        emit(name, 0, name.size)
    }

    private fun emit(bytes: ByteArray, offset: Int, length: Int) {
        out.write(bytes, offset, length)
        position += length
        // Plain ZIP offsets are 32-bit; larger archives would need ZIP64.
        if (position > MAX_32) throw BackupException(BackupMessages.TOO_LARGE)
    }

    internal companion object {
        const val SIG_LOCAL = 0x04034b50L
        const val SIG_CENTRAL = 0x02014b50L
        const val SIG_END = 0x06054b50L
        const val SIG_DESCRIPTOR = 0x08074b50L
        const val FLAG_DESCRIPTOR = 0x0008
        const val FLAG_UTF8 = 0x0800
        const val DOS_TIME = 0L
        const val DOS_DATE = (1L shl 5) or 1L // 1 Jan 1980
        const val MAX_32 = 0xFFFFFFFFL

        fun le(b: ByteArray, at: Int, value: Long, width: Int) {
            for (i in 0 until width) b[at + i] = (value ushr (8 * i)).toByte()
        }

        fun readLe(b: ByteArray, at: Int, width: Int): Long {
            var v = 0L
            for (i in 0 until width) v = v or ((b[at + i].toLong() and 0xFF) shl (8 * i))
            return v
        }
    }
}

/**
 * Sequential reader for archives written by [ZipWriter]. It stops at the central directory, and checks
 * each entry's CRC. Anything unexpected is reported as a damaged file.
 */
class ZipReader(private val input: BackupInput) {
    inner class Entry internal constructor(val name: String, val size: Long, private val flags: Int, private val expectedCrc: Long) : BackupInput {
        private var remaining = size
        private val crc = Crc32()

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (remaining == 0L) return -1
            val n = input.read(bytes, offset, minOf(length.toLong(), remaining).toInt())
            if (n < 0) throw damaged()
            crc.update(bytes, offset, n)
            remaining -= n
            return n
        }

        /** Reads the whole entry into memory; only for small JSON entries. */
        fun readBytes(maxBytes: Int): ByteArray {
            if (size > maxBytes) throw damaged()
            val bytes = ByteArray(size.toInt())
            if (readFully(bytes) != bytes.size) throw damaged()
            return bytes
        }

        internal fun close() {
            val scratch = ByteArray(8192)
            while (read(scratch) >= 0) Unit
            var expected = expectedCrc
            if (flags and ZipWriter.FLAG_DESCRIPTOR != 0) {
                val d = ByteArray(16)
                if (input.readFully(d) != d.size || ZipWriter.readLe(d, 0, 4) != ZipWriter.SIG_DESCRIPTOR) throw damaged()
                if (ZipWriter.readLe(d, 8, 4) != size || ZipWriter.readLe(d, 12, 4) != size) throw damaged()
                expected = ZipWriter.readLe(d, 4, 4)
            }
            if (crc.value != expected) throw damaged()
        }
    }

    private var current: Entry? = null

    /** The next entry, or null at the central directory. */
    fun nextEntry(): Entry? {
        current?.close()
        current = null
        val sig = ByteArray(4)
        if (input.readFully(sig) != 4) throw damaged()
        when (ZipWriter.readLe(sig, 0, 4)) {
            ZipWriter.SIG_CENTRAL, ZipWriter.SIG_END -> return null
            ZipWriter.SIG_LOCAL -> Unit
            else -> throw damaged()
        }
        val h = ByteArray(26)
        if (input.readFully(h) != h.size) throw damaged()
        val flags = ZipWriter.readLe(h, 2, 2).toInt()
        val method = ZipWriter.readLe(h, 4, 2)
        val crc = ZipWriter.readLe(h, 10, 4)
        val compressed = ZipWriter.readLe(h, 14, 4)
        val size = ZipWriter.readLe(h, 18, 4)
        val nameLength = ZipWriter.readLe(h, 22, 2).toInt()
        val extraLength = ZipWriter.readLe(h, 24, 2).toInt()
        if (method != 0L || compressed != size || nameLength == 0) throw damaged()
        val name = ByteArray(nameLength)
        if (input.readFully(name) != nameLength) throw damaged()
        val extra = ByteArray(extraLength)
        if (input.readFully(extra) != extraLength) throw damaged()
        return Entry(name.decodeToString(), size, flags, crc).also { current = it }
    }

    private fun damaged() = BackupException(BackupMessages.WRONG_PASSWORD_OR_DAMAGED)
}
