package com.example.badmintonbuddy

import kotlin.math.roundToInt

/** Reaction-time limits, in one place so they can be tuned on real recordings. */
object ReactionRules {
    /** Linear acceleration (gravity removed) at or above this may be the start of a move, in m/s². */
    const val START_THRESHOLD_MS2 = 1.5f
    /** This many samples in a row must reach [START_THRESHOLD_MS2]; about 40 ms at the sensor's 50 Hz. */
    const val ONSET_SAMPLES = 2
    /** …and they must span at least this long, so a phone with a faster sensor isn't fooled by a tap. */
    const val ONSET_MIN_SPAN_MILLIS = 15L
    /** The player is settled after staying below this… */
    const val SETTLED_THRESHOLD_MS2 = 1.0f
    /** …for this long. Only a move that starts from settled counts. */
    const val SETTLED_MILLIS = 100L
    /** Anything faster is anticipation: nobody reacts to a sound or an arrow this quickly. */
    const val MIN_REACTION_MILLIS = 100L
    const val MAX_REACTION_MILLIS = 1_500L
    /** A longer pause between samples may hide the start of a move, so that cue isn't counted. */
    const val MAX_SAMPLE_GAP_MILLIS = 100L
    /** How much earlier than its window a cue may be closed and still count as complete. */
    const val CLOSE_TOLERANCE_MILLIS = 50L

    /** Corners are compared from this many valid reactions per corner… */
    const val MIN_CORNER_REACTIONS = 5
    /** …over at least this many sessions. */
    const val MIN_CORNER_SESSIONS = 3
    /** Smart mode has weights once every corner has this many reactions or misses, in any number of drills. */
    const val MIN_SMART_CUES = 5

    /** How long after a cue a reaction counts, given the time until the next cue. */
    fun windowMillis(intervalMillis: Long): Long = minOf(intervalMillis, MAX_REACTION_MILLIS)
}

/** Finds the moment a settled player starts to move. */
class MotionOnsetDetector {
    /** True while the player is settled, up to the moment a move is confirmed. */
    var settled = false
        private set
    /** First sample of a possible move that isn't confirmed yet. */
    var candidateStart: Long? = null
        private set
    private var strongSamples = 0
    private var calmSince: Long? = null
    private var lastMillis: Long? = null

    /** Feeds one linear-acceleration magnitude. Returns when the move started once it is confirmed. */
    fun onSample(magnitude: Float, timestampMillis: Long): Long? {
        val last = lastMillis
        if (last != null && timestampMillis <= last) return null
        if (last != null && timestampMillis - last > ReactionRules.MAX_SAMPLE_GAP_MILLIS) reset()
        lastMillis = timestampMillis

        if (!settled) {
            if (magnitude >= ReactionRules.SETTLED_THRESHOLD_MS2) calmSince = null
            else {
                val since = calmSince ?: timestampMillis.also { calmSince = it }
                settled = timestampMillis - since >= ReactionRules.SETTLED_MILLIS
            }
            return null
        }
        if (magnitude < ReactionRules.START_THRESHOLD_MS2) {
            candidateStart = null
            strongSamples = 0
            return null
        }
        val start = candidateStart ?: timestampMillis.also { candidateStart = it }
        strongSamples++
        if (strongSamples < ReactionRules.ONSET_SAMPLES || timestampMillis - start < ReactionRules.ONSET_MIN_SPAN_MILLIS) return null
        reset()
        return start
    }

    fun reset() {
        settled = false
        candidateStart = null
        strongSamples = 0
        calmSince = null
        lastMillis = null
    }
}

data class CornerReaction(val direction: CourtDirection, val reactions: Int, val medianMs: Int)

/** Reaction results of one drill. */
data class ReactionSummary(
    /** Null without a valid reaction. */
    val medianMs: Int?,
    val bestMs: Int?,
    val valid: Int,
    /** Moves that started less than [ReactionRules.MIN_REACTION_MILLIS] after the cue. */
    val anticipated: Int,
    /** Cues a settled player didn't move for in time. */
    val missed: Int,
    /** Corners with at least one valid reaction, in court order. */
    val perCorner: List<CornerReaction>,
    val fakesShown: Int,
    val fakesFooled: Int,
    /** [missed] by corner; corners without a miss are left out. */
    val missedPerCorner: Map<CourtDirection, Int> = emptyMap()
) {
    fun medianFor(direction: CourtDirection): Int? = perCorner.firstOrNull { it.direction == direction }?.medianMs
}

/** Why a session has no reaction times. */
enum class ReactionExclusion(val message: String) {
    BLUETOOTH("Reaction times weren't recorded: the sound went to a Bluetooth device, which delays calls by an unknown amount."),
    GROUP_MODE("Reaction times weren't recorded: in group mode the phone isn't on a player.")
}

/**
 * Matches movement to drill cues. Cue times and sample timestamps must come from the same clock
 * ([MovementSensor.clockMillis]). Samples reach the app a little late, so a cue only takes over from
 * the one before it when the first sample taken after it arrives.
 *
 * A cue is left out of every count when it can't be judged: the player was still moving when it came, the
 * sensor paused, or the drill was paused or ended before the window was over.
 */
class ReactionTracker {
    /** [corner] is null for a fake. */
    private class Cue(val corner: CourtDirection?, val at: Long, val windowEnd: Long) {
        var done = false
        /** Settled when the cue started. Otherwise a later start may be the way back, not the reaction. */
        var sawSettled = false
        var interrupted = false
        val isFake get() = corner == null
    }

    private val detector = MotionOnsetDetector()

    /** Whether the player was standing still at the last sample. */
    val settled: Boolean get() = detector.settled

    private val pending = ArrayDeque<Cue>()
    private var current: Cue? = null
    private var previous: Cue? = null
    private var lastSample: Long? = null

    private val times = mutableMapOf<CourtDirection, MutableList<Int>>()
    private var anticipated = 0
    private val missed = mutableMapOf<CourtDirection, Int>()
    private var fakesShown = 0
    private var fakesFooled = 0

    /** A true cue started at [atMillis]; the next cue follows after [nextCueInMillis]. */
    fun onCue(corner: CourtDirection, atMillis: Long, nextCueInMillis: Long) {
        pending += Cue(corner, atMillis, atMillis + ReactionRules.windowMillis(nextCueInMillis))
    }

    /** A fake cue started at [atMillis]. It lasts until the true cue. */
    fun onFake(atMillis: Long) {
        fakesShown++
        pending += Cue(null, atMillis, Long.MAX_VALUE)
    }

    fun onSample(magnitude: Float, timestampMillis: Long) {
        val last = lastSample
        if (last != null && timestampMillis <= last) return
        while (pending.isNotEmpty() && pending.first().at <= timestampMillis) activate(pending.removeFirst())
        if (last == null || timestampMillis - last > ReactionRules.MAX_SAMPLE_GAP_MILLIS) current?.interrupted = true
        lastSample = timestampMillis

        detector.onSample(magnitude, timestampMillis)?.let(::onOnset)
        val cue = current ?: return
        if (detector.settled && timestampMillis <= cue.at + ReactionRules.MIN_REACTION_MILLIS) cue.sawSettled = true
        // A move that began inside the window may still be waiting for its second sample.
        val undecided = detector.candidateStart?.let { it <= cue.windowEnd } == true
        if (timestampMillis > cue.windowEnd && !undecided) expire(cue)
    }

    private fun activate(cue: Cue) {
        finishCurrent(cue.at)
        previous = current
        current = cue
        cue.sawSettled = detector.settled
    }

    private fun onOnset(at: Long) {
        val cue = current ?: return
        if (at < cue.at) {
            // The move began just before this cue and was confirmed just after it.
            val before = previous
            if (before != null && before.isFake && at >= before.at) {
                fooled(before)
                cue.done = true
                return
            }
        }
        if (cue.done) return
        if (cue.isFake) {
            if (at >= cue.at && cue.sawSettled) fooled(cue) else cue.done = true
            return
        }
        cue.done = true
        if (cue.interrupted || !cue.sawSettled) return
        val reaction = at - cue.at
        when {
            reaction < ReactionRules.MIN_REACTION_MILLIS -> anticipated++
            at <= cue.windowEnd -> times.getOrPut(cue.corner!!) { mutableListOf() }.add(reaction.toInt())
            else -> miss(cue)
        }
    }

    private fun fooled(fake: Cue) {
        if (fake.done) return
        fake.done = true
        if (!fake.interrupted) fakesFooled++
    }

    private fun expire(cue: Cue) {
        if (cue.done || cue.isFake) return
        cue.done = true
        if (cue.sawSettled && !cue.interrupted) miss(cue)
    }

    private fun miss(cue: Cue) {
        val corner = cue.corner ?: return
        missed[corner] = (missed[corner] ?: 0) + 1
    }

    /** The current cue ends at [at]; a window that was cut short, or not covered by samples, isn't a miss. */
    private fun finishCurrent(at: Long) {
        val cue = current ?: return
        val covered = (lastSample ?: return) >= cue.windowEnd - ReactionRules.MAX_SAMPLE_GAP_MILLIS
        if (covered && at >= cue.windowEnd - ReactionRules.CLOSE_TOLERANCE_MILLIS) expire(cue)
    }

    /** Ends the current cue (rest, pause or completion). Samples may keep coming. */
    fun close(atMillis: Long) {
        while (pending.isNotEmpty()) activate(pending.removeFirst())
        finishCurrent(atMillis)
        current = null
        previous = null
    }

    /** Null when the sensor never delivered anything. */
    fun summary(): ReactionSummary? {
        if (lastSample == null) return null
        val all = times.values.flatten()
        return ReactionSummary(
            medianMs = ReactionStats.median(all),
            bestMs = all.minOrNull(),
            valid = all.size,
            anticipated = anticipated,
            missed = missed.values.sum(),
            perCorner = CourtDirection.entries.mapNotNull { corner ->
                times[corner]?.let { CornerReaction(corner, it.size, ReactionStats.median(it)!!) }
            },
            fakesShown = fakesShown,
            fakesFooled = fakesFooled,
            missedPerCorner = missed.toMap()
        )
    }

    fun reset() {
        detector.reset()
        pending.clear()
        current = null
        previous = null
        lastSample = null
        times.clear()
        anticipated = 0
        missed.clear()
        fakesShown = 0
        fakesFooled = 0
    }
}

/** A corner's reactions over several sessions. */
data class CornerReactionTotal(val medianMs: Int, val reactions: Int, val sessions: Int) {
    val enough: Boolean
        get() = reactions >= ReactionRules.MIN_CORNER_REACTIONS && sessions >= ReactionRules.MIN_CORNER_SESSIONS
}

object ReactionStats {
    fun median(values: List<Int>): Int? = weightedMedian(values.map { it to 1 })

    /** Median of values that each stand for several reactions (value to count). */
    internal fun weightedMedian(values: List<Pair<Int, Int>>): Int? {
        val sorted = values.filter { it.second > 0 }.sortedBy { it.first }
        val total = sorted.sumOf { it.second }
        if (total == 0) return null
        fun at(index: Int): Int {
            var seen = 0
            return sorted.first { seen += it.second; index < seen }.first
        }
        return ((at((total - 1) / 2) + at(total / 2)) / 2f).roundToInt()
    }

    /**
     * Combines the per-corner results of [sessions]. Only medians and counts are stored, so the combined
     * figure is the median of the session medians, each counted once per reaction.
     */
    fun byCorner(sessions: List<List<CornerReaction>>): Map<CourtDirection, CornerReactionTotal> =
        sessions.flatMapIndexed { session, rows -> rows.filter { it.reactions > 0 }.map { session to it } }
            .groupBy { (_, row) -> row.direction }
            .mapValues { (_, rows) ->
                CornerReactionTotal(
                    medianMs = weightedMedian(rows.map { (_, row) -> row.medianMs to row.reactions })!!,
                    reactions = rows.sumOf { (_, row) -> row.reactions },
                    sessions = rows.distinctBy { (session, _) -> session }.size
                )
            }

    /**
     * What Smart mode learns from: [rows], with every miss added as the slowest possible reaction. Otherwise
     * a corner the player never gets to would look like one there is no data for.
     */
    fun withMisses(rows: List<CornerReaction>, missed: Map<CourtDirection, Int>): List<CornerReaction> =
        rows + missed.map { (corner, count) -> CornerReaction(corner, count, ReactionRules.MAX_REACTION_MILLIS.toInt()) }

    /**
     * "FRONT_LEFT:5:412;FRONT_LEFT:missed:2;…" (valid reactions, then their median in ms; and misses), like
     * the stored speeds.
     */
    fun encode(rows: List<CornerReaction>, missed: Map<CourtDirection, Int> = emptyMap()): String =
        (rows.map { "${it.direction.name}:${it.reactions}:${it.medianMs}" } +
            missed.map { (corner, count) -> "${corner.name}:$MISSED:$count" }).joinToString(";")

    /** The misses in [encoded]. Empty for drills saved without them. */
    fun decodeMissed(encoded: String?): Map<CourtDirection, Int> = encoded.orEmpty().split(';').mapNotNull { entry ->
        val parts = entry.split(':')
        if (parts.size != 3 || parts[1] != MISSED) return@mapNotNull null
        val corner = CourtDirection.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        parts[2].toIntOrNull()?.takeIf { it > 0 }?.let { corner to it }
    }.toMap()

    private const val MISSED = "missed"

    /** Tolerant decode of the valid reactions: malformed, unknown or impossible entries are skipped. */
    fun decode(encoded: String?): List<CornerReaction> = encoded.orEmpty().split(';').mapNotNull { entry ->
        val parts = entry.split(':')
        if (parts.size != 3) return@mapNotNull null
        val direction = CourtDirection.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        val reactions = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val median = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        CornerReaction(direction, reactions, median)
    }.distinctBy { it.direction }
}

fun formatReaction(millis: Int): String = "$millis ms"

/** "Fake cues: fooled 3 of 12", or null when no fake was shown. */
fun fakeCueResult(summary: ReactionSummary): String? =
    if (summary.fakesShown > 0) "Fake cues: fooled ${summary.fakesFooled} of ${summary.fakesShown}" else null

const val PHONE_PLACEMENT_TIP = "Keep the phone in a snug pocket or an armband."
