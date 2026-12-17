package com.example.badmintonbuddy

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Minimal WAV handling for the spoken cues. Speech engines pad their files with silence, which would
 * delay the moment a call is heard and make it look longer than it is, so clips are trimmed before use.
 */
internal object WavClip {
    private const val HEADER = 44
    private const val PCM = 1
    private const val LEAD_IN_MILLIS = 5
    private const val TAIL_MILLIS = 40

    private class Info(
        val format: Int, val channels: Int, val sampleRate: Int, val byteRate: Int,
        val blockAlign: Int, val bits: Int, val dataStart: Int, val dataSize: Int
    )

    private fun u16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
    private fun s16(b: ByteArray, at: Int) = u16(b, at).toShort().toInt()
    private fun u32(b: ByteArray, at: Int) = u16(b, at).toLong() or (u16(b, at + 2).toLong() shl 16)
    private fun tag(b: ByteArray, at: Int) = b.decodeToString(at, at + 4)

    private fun parse(b: ByteArray): Info? {
        if (b.size < 12 || tag(b, 0) != "RIFF" || tag(b, 8) != "WAVE") return null
        var at = 12L
        var fmt = -1
        while (at + 8 <= b.size) {
            val pos = at.toInt()
            val size = u32(b, pos + 4)
            when (tag(b, pos)) {
                "fmt " -> if (size >= 16 && pos + 24 <= b.size) fmt = pos + 8
                "data" -> {
                    if (fmt < 0) return null
                    val start = pos + 8
                    // Some engines leave the size unset (0 or too large) when streaming; use what is there.
                    val available = b.size - start
                    val length = if (size == 0L || size > available) available else size.toInt()
                    val info = Info(
                        format = u16(b, fmt), channels = u16(b, fmt + 2), sampleRate = u32(b, fmt + 4).toInt(),
                        byteRate = u32(b, fmt + 8).toInt(), blockAlign = u16(b, fmt + 12), bits = u16(b, fmt + 14),
                        dataStart = start, dataSize = length
                    )
                    return info.takeIf { it.dataSize > 0 && it.byteRate > 0 && it.sampleRate > 0 && it.blockAlign > 0 }
                }
            }
            at += 8 + size + (size and 1L)
        }
        return null
    }

    /** Length of the clip, or null if [wav] isn't a readable WAV file with audio in it. */
    fun durationMillis(wav: ByteArray): Long? = parse(wav)?.let { it.dataSize * 1_000L / it.byteRate }

    /**
     * [wav] without leading and trailing silence. Null if it is unreadable or entirely silent (a failed
     * render). Anything other than 16-bit PCM is returned unchanged.
     */
    fun trimSilence(wav: ByteArray): ByteArray? {
        val info = parse(wav) ?: return null
        if (info.format != PCM || info.bits != 16 || info.blockAlign != info.channels * 2) return wav
        val frames = info.dataSize / info.blockAlign
        fun level(frame: Int): Int {
            var peak = 0
            for (c in 0 until info.channels) {
                peak = maxOf(peak, abs(s16(wav, info.dataStart + frame * info.blockAlign + c * 2)))
            }
            return peak
        }
        var loudest = 0
        for (f in 0 until frames) loudest = maxOf(loudest, level(f))
        val threshold = maxOf(loudest / 50, 100)
        if (loudest <= threshold) return null
        var first = 0
        while (level(first) <= threshold) first++
        var last = frames - 1
        while (level(last) <= threshold) last--
        val from = (first - info.sampleRate * LEAD_IN_MILLIS / 1_000).coerceAtLeast(0)
        val to = (last + 1 + info.sampleRate * TAIL_MILLIS / 1_000).coerceAtMost(frames)
        val start = info.dataStart + from * info.blockAlign
        val end = info.dataStart + to * info.blockAlign
        return header(end - start, info.channels, info.sampleRate) + wav.copyOfRange(start, end)
    }

    /** The split-step tick: a 30 ms click that fades out, quieter than a call. */
    fun tick(sampleRate: Int = 44_100): ByteArray {
        val frames = sampleRate * 30 / 1_000
        val out = header(frames * 2, 1, sampleRate).copyOf(HEADER + frames * 2)
        for (f in 0 until frames) {
            val seconds = f.toDouble() / sampleRate
            val sample = (sin(2 * PI * 1_800 * seconds) * exp(-seconds * 150) * 20_000).toInt()
            put(out, HEADER + f * 2, sample.toLong(), 2)
        }
        return out
    }

    private fun put(b: ByteArray, at: Int, value: Long, bytes: Int) {
        for (i in 0 until bytes) b[at + i] = (value shr (8 * i)).toByte()
    }

    internal fun header(dataSize: Int, channels: Int, sampleRate: Int): ByteArray {
        val b = ByteArray(HEADER)
        "RIFF".encodeToByteArray().copyInto(b, 0)
        put(b, 4, 36L + dataSize, 4)
        "WAVEfmt ".encodeToByteArray().copyInto(b, 8)
        put(b, 16, 16, 4)
        put(b, 20, PCM.toLong(), 2)
        put(b, 22, channels.toLong(), 2)
        put(b, 24, sampleRate.toLong(), 4)
        put(b, 28, sampleRate.toLong() * channels * 2, 4)
        put(b, 32, channels * 2L, 2)
        put(b, 34, 16, 2)
        "data".encodeToByteArray().copyInto(b, 36)
        put(b, 40, dataSize.toLong(), 4)
        return b
    }
}
