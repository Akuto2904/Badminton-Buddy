package com.example.badmintonbuddy

import kotlin.io.encoding.Base64
import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A drill in a share code: a pattern, or a preset (its [config] never has a pattern or focus corner). */
sealed interface SharedDrill {
    val name: String

    data class Pattern(override val name: String, val description: String, val steps: List<PatternStep>) : SharedDrill
    data class Preset(override val name: String, val config: DrillConfig) : SharedDrill
}

sealed interface ShareCodeResult {
    data class Valid(val drill: SharedDrill, val code: String) : ShareCodeResult
    /** [message] tells the player what is wrong. */
    data class Invalid(val message: String) : ShareCodeResult
}

/**
 * Share codes: `BB1:` + Base64URL (no padding) of a small JSON object. The number in the prefix and `v`
 * inside are both the format version. Codes come from other people, so [decode] trusts nothing: every
 * size, number and name is checked, and unknown fields are refused.
 *
 * Pattern: `{"v":1,"t":"p","n":"Diagonal X","d":"…","s":"6d1l5d2l"}`; corners are 1–6 as in spoken
 * numbers, each followed by an optional shot letter ([shotCodes]).
 * Preset: `{"v":1,"t":"s","n":"Speed","g":"r","r":20,"m":120,"x":2,"i":1500,"c":"1256",…}`; times in ms.
 */
object DrillShareCode {
    const val PREFIX = "BB1:"
    private const val VERSION = 1

    /** More text than this isn't a pasted message with a code in it. */
    const val MAX_INPUT = 10_000
    /** Longest code accepted; the largest valid drill is well under this. */
    const val MAX_CODE = 1_800

    private val REPS = 1..100
    private val DURATION_SECONDS = 15..600
    private val SETS = 1..10
    private val INTERVAL_MS = 600..10_000
    private val FAKE_MS = 1..1_000
    private val FAKE_VARIANCE_MS = DrillTiming.MIN_FAKE_VARIANCE_MILLIS.toInt()..DrillTiming.MAX_FAKE_VARIANCE_MILLIS.toInt()
    private val MOVE_VARIANCE_MS = 50..500

    private val shotCodes = mapOf(
        ShotType.CLEAR to 'c', ShotType.DROP to 'd', ShotType.SMASH to 's', ShotType.NET_SHOT to 'n',
        ShotType.LIFT to 'l', ShotType.PUSH to 'p', ShotType.KILL to 'k', ShotType.DRIVE to 'r', ShotType.BLOCK to 'b'
    )
    private val goalCodes = mapOf(DrillGoalMode.REPS to "r", DrillGoalMode.TIME to "t", DrillGoalMode.CONTINUOUS to "e")

    private val CODE = Regex("BB(\\d{1,9}):([A-Za-z0-9_=-]*)")
    private val STEPS = Regex("(?:[1-6][a-z]?)+")
    private val STEP = Regex("([1-6])([a-z]?)")

    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    private val json = Json { encodeDefaults = false; explicitNulls = false }

    /** Nullable fields are absent when they don't apply to the type [t]. */
    @Serializable
    private data class Payload(
        @SerialName("v") val v: Int,
        @SerialName("t") val t: String,
        @SerialName("n") val name: String,
        @SerialName("d") val description: String? = null,
        @SerialName("s") val steps: String? = null,
        @SerialName("g") val goal: String? = null,
        @SerialName("r") val reps: Int? = null,
        @SerialName("m") val durationSeconds: Int? = null,
        @SerialName("x") val sets: Int? = null,
        @SerialName("i") val intervalMs: Int? = null,
        @SerialName("c") val corners: String? = null,
        /** Fake cue length; absent = fakes off. */
        @SerialName("f") val fakeMs: Int? = null,
        @SerialName("fv") val fakeVarianceMs: Int? = null,
        @SerialName("mv") val moveVarianceMs: Int? = null
    )

    private class Refused(message: String) : Exception(message)

    // --- Encoding ---

    fun encode(drill: SharedDrill): String {
        val payload = when (drill) {
            is SharedDrill.Pattern -> Payload(
                v = VERSION, t = "p",
                name = shareName(drill.name),
                description = PatternRules.cleanText(drill.description, PatternRules.MAX_DESCRIPTION).ifEmpty { null },
                steps = drill.steps.joinToString("") { "${it.corner.ordinal + 1}${it.shot?.let(shotCodes::getValue) ?: ""}" }
            )
            is SharedDrill.Preset -> with(drill.config) {
                // Older builds could store values outside today's limits; bring them in so the code imports.
                Payload(
                    v = VERSION, t = "s",
                    name = shareName(drill.name),
                    goal = goalCodes.getValue(goalMode),
                    reps = targetReps.coerceIn(REPS),
                    durationSeconds = targetDurationSeconds.coerceIn(DURATION_SECONDS),
                    sets = totalSets.coerceIn(SETS),
                    intervalMs = (intervalSeconds * 1000).roundToInt().coerceIn(INTERVAL_MS),
                    corners = CourtDirection.entries.filter { it in selectedDirections.ifEmpty { CourtDirection.ALL } }
                        .joinToString("") { "${it.ordinal + 1}" },
                    fakeMs = if (fakeCuesEnabled) fakeDurationMs.toInt().coerceIn(FAKE_MS) else null,
                    fakeVarianceMs = if (fakeCuesEnabled && fakeVarianceEnabled) fakeVarianceMs.toInt().coerceIn(FAKE_VARIANCE_MS) else null,
                    moveVarianceMs = if (movementVarianceEnabled) (movementVarianceSeconds * 1000).roundToInt().coerceIn(MOVE_VARIANCE_MS) else null
                )
            }
        }
        return PREFIX + base64.encode(json.encodeToString(Payload.serializer(), payload).encodeToByteArray())
    }

    private fun shareName(name: String) = PatternRules.cleanText(name, PatternRules.MAX_NAME).ifEmpty { "Drill" }

    /** The message sent to other apps. */
    fun shareText(drill: SharedDrill): String {
        val kind = if (drill is SharedDrill.Pattern) "footwork pattern" else "footwork drill"
        return "“${shareName(drill.name)}”, a Badminton Buddy $kind. To add it, copy this message, then in the app open " +
            "Train › Saved setups › Import a shared drill:\n${encode(drill)}"
    }

    // --- Decoding ---

    /** Whether [text] seems to hold a code, without checking it. */
    fun looksLikeCode(text: String): Boolean = text.length <= MAX_INPUT && CODE.containsMatchIn(text)

    /** Reads the first code in [text], which may be a whole pasted message. */
    fun decode(text: String): ShareCodeResult {
        if (text.isBlank()) return ShareCodeResult.Invalid("Paste a drill code first. It starts with $PREFIX")
        if (text.length > MAX_INPUT) return ShareCodeResult.Invalid("That's too long to be a drill code.")
        val match = CODE.find(text)
            ?: return ShareCodeResult.Invalid("There's no drill code in that text. A code starts with $PREFIX")
        if (match.groupValues[1] != "$VERSION") return ShareCodeResult.Invalid(newerOrUnknown(match.groupValues[1].toInt()))
        if (match.value.length > MAX_CODE) return ShareCodeResult.Invalid("That code is too long to be a drill.")
        return try {
            ShareCodeResult.Valid(read(match.groupValues[2]), match.value)
        } catch (e: Refused) {
            ShareCodeResult.Invalid(e.message!!)
        } catch (e: IllegalArgumentException) {
            // Bad Base64 or JSON (SerializationException is an IllegalArgumentException).
            ShareCodeResult.Invalid(DAMAGED)
        }
    }

    private const val DAMAGED = "This code is damaged or incomplete. Ask for it to be sent again."

    private fun newerOrUnknown(version: Int) =
        if (version > VERSION) "This code was made with a newer version of Badminton Buddy. Update the app, then try again."
        else DAMAGED

    private fun read(body: String): SharedDrill {
        val text = base64.decode(body).decodeToString(throwOnInvalidSequence = false)
        // Invalid UTF-8 becomes this character, which no valid code contains.
        if (text.isEmpty() || '\uFFFD' in text) throw Refused(DAMAGED)
        val payload = json.decodeFromString(Payload.serializer(), text)
        if (payload.v != VERSION) throw Refused(newerOrUnknown(payload.v))
        val name = payload.name
        if (name.isBlank() || name != name.trim() || name.length > PatternRules.MAX_NAME || name.any(PatternRules::isUnsafe)) {
            throw Refused("This drill can't be imported: its name isn't valid.")
        }
        return when (payload.t) {
            "p" -> readPattern(name, payload)
            "s" -> readPreset(name, payload)
            else -> throw Refused("This drill can't be imported: it isn't a pattern or a preset.")
        }
    }

    private fun readPattern(name: String, payload: Payload): SharedDrill.Pattern {
        val text = payload.steps ?: throw Refused(DAMAGED)
        if (text.length > PatternRules.MAX_STEPS * 2) throw Refused("This drill can't be imported: it has more than ${PatternRules.MAX_STEPS} steps.")
        if (!STEPS.matches(text)) throw Refused("This drill can't be imported: it has a step that isn't valid.")
        val steps = STEP.findAll(text).map { match ->
            val (corner, shot) = match.destructured
            PatternStep(
                CourtDirection.entries[corner.toInt() - 1],
                if (shot.isEmpty()) null else shotCodes.entries.firstOrNull { it.value == shot.single() }?.key
                    ?: throw Refused("This drill can't be imported: it has a shot that isn't valid.")
            )
        }.toList()
        val description = payload.description.orEmpty()
        PatternRules.problem(name, description, steps)?.let { throw Refused("This drill can't be imported. $it") }
        return SharedDrill.Pattern(name, description, steps)
    }

    private fun readPreset(name: String, payload: Payload): SharedDrill.Preset {
        fun number(value: Int?, range: IntRange, what: String): Int = value?.takeIf { it in range }
            ?: throw Refused("This drill can't be imported: its $what isn't valid.")
        fun optional(value: Int?, range: IntRange, what: String): Int? = value?.let { number(it, range, what) }

        val corners = payload.corners.orEmpty()
        if (corners.isEmpty() || corners.length > 6 || corners.any { it !in '1'..'6' } || corners.toSet().size != corners.length) {
            throw Refused("This drill can't be imported: its corners aren't valid.")
        }
        val fake = optional(payload.fakeMs, FAKE_MS, "fake cue length")
        val fakeVariance = optional(payload.fakeVarianceMs, FAKE_VARIANCE_MS, "fake cue variance")
        val moveVariance = optional(payload.moveVarianceMs, MOVE_VARIANCE_MS, "timing variance")
        val defaults = DrillConfig()
        return SharedDrill.Preset(
            name,
            DrillConfig(
                goalMode = goalCodes.entries.firstOrNull { it.value == payload.goal }?.key
                    ?: throw Refused("This drill can't be imported: its goal isn't valid."),
                targetReps = number(payload.reps, REPS, "rep count"),
                targetDurationSeconds = number(payload.durationSeconds, DURATION_SECONDS, "time"),
                totalSets = number(payload.sets, SETS, "number of sets"),
                intervalSeconds = number(payload.intervalMs, INTERVAL_MS, "pace") / 1000f,
                selectedDirections = corners.map { CourtDirection.entries[it - '1'] }.toSet(),
                fakeCuesEnabled = fake != null,
                fakeDurationMs = fake?.toLong() ?: defaults.fakeDurationMs,
                fakeVarianceEnabled = fake != null && fakeVariance != null,
                fakeVarianceMs = fakeVariance?.toLong() ?: defaults.fakeVarianceMs,
                movementVarianceEnabled = moveVariance != null,
                movementVarianceSeconds = moveVariance?.let { it / 1000f } ?: defaults.movementVarianceSeconds
            )
        )
    }
}
