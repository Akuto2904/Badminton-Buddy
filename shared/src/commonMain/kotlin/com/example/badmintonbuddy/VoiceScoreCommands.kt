package com.example.badmintonbuddy

/** A spoken scorekeeping command. */
sealed interface VoiceCommand {
    data class AddPoint(val side: Side) : VoiceCommand
    data class RemovePoint(val side: Side) : VoiceCommand
    data object Undo : VoiceCommand
    data object SwitchServer : VoiceCommand
    data object ReadScore : VoiceCommand
    data object StopListening : VoiceCommand
}

/**
 * Returns the command in the first of the recogniser's alternative [transcripts] (best first) that
 * parses, or null if none does. Never guesses: no side, both sides, or a name that fits both sides → null.
 */
fun parseScoreCommand(transcripts: List<String>, names: PlayerNames, matchType: MatchType): VoiceCommand? =
    transcripts.firstNotNullOfOrNull { VoiceScoreParser.parse(it, names, matchType) }

/**
 * Pure-Kotlin phrase parser.
 *
 * Sides can be named by letter ("A", "side B", "team A", "player B"), by the default labels the
 * scoreboard shows while a name is blank ("Player 1"/"Player 2" in singles, "P1"–"P4" in doubles), or by
 * any custom name from Edit names (in doubles, either partner names the team). The UI never labels
 * sides left/right (those words describe service courts), so "left"/"right" are not side words.
 */
internal object VoiceScoreParser {
    private val FILLERS = setOf(
        "um", "umm", "uh", "uhh", "uhm", "er", "erm", "ah", "hmm", "please", "okay", "ok", "hey", "so", "just",
        "now", "thanks", "thank", "you", "the", "an", "and", "can", "could", "would", "we", "i", "me",
        "let", "lets", "give", "another", "go", "goes", "that", "is", "it", "its"
    )

    /** Words that only ever carry meaning; never fuzzy-matched against a player's name. */
    private val RESERVED = setOf(
        "a", "b", "ay", "bee", "be", "to", "too", "two", "for", "from", "off", "on", "of", "one", "won",
        "point", "points", "score", "scores", "scored", "win", "wins", "rally", "plus", "add", "added",
        "remove", "removed", "revoke", "minus", "take", "away", "deduct", "subtract", "delete", "undo",
        "switch", "change", "swap", "server", "serve", "service", "serving", "stop", "listening", "voice",
        "side", "team", "player", "what", "whats", "read", "tell", "current", "last", "back", "p"
    )

    /** Words after which "a"/"be" are a side letter rather than an article or verb. */
    private val SIDE_MARKERS = setOf("player", "side", "team", "to", "for", "from", "off", "on", "of")

    private val ADD_WORDS = setOf("point", "points", "score", "scores", "scored", "win", "wins", "won", "rally", "plus", "add", "added")
    private val REMOVE_WORDS = setOf("remove", "removed", "revoke", "revoked", "minus", "deduct", "subtract", "delete", "less")
    private val READ_WORDS = setOf("score", "scores", "what", "whats", "read", "tell", "current", "are", "say", "out")
    private val SWITCH_WORDS = setOf("switch", "change", "swap", "swop", "other")
    private val SERVE_WORDS = setOf("server", "serve", "service", "serving", "servers")
    private val VERB_AFTER_LEADING_A = setOf("point", "points", "score", "scores", "scored", "wins", "won", "win", "minus", "plus")

    private enum class Mention { A, B, AMBIGUOUS }

    fun parse(text: String, names: PlayerNames, type: MatchType): VoiceCommand? {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return null
        val sides = sidesIn(tokens, names, type) ?: return null // a name fits both sides
        val words = tokens.toSet()

        if ("stop" in words && (words.size == 1 || words.any { it in setOf("listening", "voice", "scoring", "listen") })) {
            return if (sides.isEmpty()) VoiceCommand.StopListening else null
        }
        if ("voice" in words && "off" in words && sides.isEmpty()) return VoiceCommand.StopListening
        if ("undo" in words) return if (sides.isEmpty()) VoiceCommand.Undo else null
        if (words.any { it in SWITCH_WORDS } && words.any { it in SERVE_WORDS }) {
            return if (sides.isEmpty()) VoiceCommand.SwitchServer else null
        }

        val isRemove = words.any { it in REMOVE_WORDS } ||
            ("take" in words && words.any { it in setOf("off", "away", "from") }) ||
            ("off" in words && words.any { it == "point" || it == "points" || it == "one" })
        val isAdd = !isRemove && words.any { it in ADD_WORDS }
        val side = sides.singleOrNull()

        return when {
            isRemove -> side?.let { VoiceCommand.RemovePoint(it) }
            // Only a pure question: "Joe scores" with an unknown "Joe" must not read the score.
            sides.isEmpty() && words.any { it == "score" || it == "scores" } && words.all { it in READ_WORDS } ->
                VoiceCommand.ReadScore
            isAdd -> side?.let { VoiceCommand.AddPoint(it) }
            else -> null
        }
    }

    /** Lower-case words; apostrophes dropped ("what's" → "whats"), other punctuation splits; fillers removed. */
    fun tokenize(text: String): List<String> = words(text).filter { it !in FILLERS }

    /** Lower-case words without punctuation, fillers kept (names such as "Will" must survive). */
    private fun words(text: String): List<String> {
        val cleaned = buildString {
            for (ch in text.lowercase()) {
                when {
                    ch == '\'' || ch == '’' -> Unit
                    ch.isLetterOrDigit() -> append(ch)
                    else -> append(' ')
                }
            }
        }
        return cleaned.split(' ').filter { it.isNotEmpty() }
    }

    /** The sides the phrase names, or null when a name or label could be either side. */
    private fun sidesIn(tokens: List<String>, names: PlayerNames, type: MatchType): Set<Side>? {
        val claimed = arrayOfNulls<Mention>(tokens.size)
        val candidates = nameCandidates(names, type).sortedByDescending { it.tokens.size }

        // Names and default labels first (longest first) so "player one" isn't read as a letter.
        for (size in candidates.map { it.tokens.size }.distinct()) {
            for (start in 0..tokens.size - size) {
                if ((start until start + size).any { claimed[it] != null }) continue
                val window = tokens.subList(start, start + size)
                val sameSize = candidates.filter { it.tokens.size == size }
                // An exact hit isn't a guess, so it wins over near-misses ("Sam" vs a "Pam" on the other side).
                val exact = sameSize.filter { it.matchesExactly(window) }
                val matched = exact.ifEmpty { sameSize.filter { it.matches(window) } }.map { it.side }.toSet()
                if (matched.isEmpty()) continue
                val mention = if (matched.size > 1) Mention.AMBIGUOUS else if (matched.single() == Side.A) Mention.A else Mention.B
                for (i in start until start + size) claimed[i] = mention
            }
        }
        if (claimed.any { it == Mention.AMBIGUOUS }) return null

        // Letters. "a" is usually an article, so it only names side A in a side position.
        val leadingA = mutableListOf<Int>()
        tokens.forEachIndexed { i, token ->
            if (claimed[i] != null) return@forEachIndexed
            val previous = tokens.getOrNull(i - 1)
            val afterMarker = previous in SIDE_MARKERS
            val isLast = i == tokens.lastIndex
            when (token) {
                "b", "bee" -> claimed[i] = Mention.B
                "be" -> if (afterMarker || isLast) claimed[i] = Mention.B
                "ay" -> claimed[i] = Mention.A
                "a" -> when {
                    afterMarker || (isLast && tokens.size > 1) || tokens.size == 1 -> claimed[i] = Mention.A
                    i == 0 && tokens.getOrNull(1) in VERB_AFTER_LEADING_A -> leadingA += i
                }
            }
        }
        val sides = claimed.filterNotNull().map { if (it == Mention.A) Side.A else Side.B }.toMutableSet()
        // "A point" / "A minus one": a leading "a" is side A only when nothing else names a side.
        if (leadingA.isNotEmpty() && sides.isEmpty()) sides += Side.A
        return sides
    }

    private class NameCandidate(val side: Side, val tokens: List<String>, val exactOnly: Boolean) {
        private val joined = tokens.joinToString("")

        fun matchesExactly(window: List<String>): Boolean = window.joinToString("") == joined

        fun matches(window: List<String>): Boolean {
            val heard = window.joinToString("")
            if (heard == joined) return true
            if (exactOnly || window.any { it in RESERVED }) return false
            val distance = editDistance(heard, joined)
            return distance <= allowedDistance(joined.length)
        }
    }

    /** Mis-hearing allowance: ≤1 edit for names up to 5 letters, ≤2 for longer; 1–2 letter names exact. */
    fun allowedDistance(nameLength: Int): Int = when {
        nameLength <= 2 -> 0
        nameLength <= 5 -> 1
        else -> 2
    }

    private fun nameCandidates(names: PlayerNames, type: MatchType): List<NameCandidate> {
        val result = mutableListOf<NameCandidate>()
        val indices = if (type == MatchType.SINGLES) listOf(0, 2) else listOf(0, 1, 2, 3)
        for (index in indices) {
            val side = if (index < 2) Side.A else Side.B
            val custom = words(names.entries[index])
            if (custom.isNotEmpty()) {
                result += NameCandidate(side, custom, exactOnly = false)
                // A first name alone also counts ("Mary" for "Mary Jane"), if it's long enough to be distinctive.
                if (custom.size > 1 && custom.first().length >= 3) result += NameCandidate(side, custom.take(1), exactOnly = false)
            } else if (type == MatchType.SINGLES) {
                val number = if (side == Side.A) listOf("1", "one") else listOf("2", "two", "too")
                number.forEach { result += NameCandidate(side, listOf("player", it), exactOnly = true) }
            } else {
                val n = (index + 1).toString()
                result += NameCandidate(side, listOf("p$n"), exactOnly = true)
                result += NameCandidate(side, listOf("p", n), exactOnly = true)
            }
        }
        return result
    }

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            }
            previous = current.also { current = previous }
        }
        return previous[b.length]
    }
}
