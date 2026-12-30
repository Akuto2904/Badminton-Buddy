package com.example.badmintonbuddy

/**
 * Named scoring systems. The BWF approved 3×15 as the standard (proposed start 4 January 2027);
 * 3×21 stays an approved alternative. Both are best of three, win by two, with a cap
 * ([ScoreConfig.pointCap]: 15 → 21, 21 → 30). Anything else is [CUSTOM].
 *
 * The format isn't stored separately: it is derived from [ScoreConfig], so a match saved before
 * formats existed still shows the right name.
 */
enum class ScoringFormat(val label: String, val shortLabel: String) {
    BWF_15("BWF 3×15 (from 2027)", "3×15"),
    BWF_21("BWF 3×21 (classic)", "3×21"),
    CUSTOM("Custom", "Custom");

    /** The preset's settings, keeping [matchType]. [CUSTOM] returns null: its settings are the user's. */
    fun preset(matchType: MatchType = MatchType.SINGLES): ScoreConfig? = when (this) {
        BWF_15 -> ScoreConfig.STANDARD_15.copy(matchType = matchType)
        BWF_21 -> ScoreConfig.CLASSIC_21.copy(matchType = matchType)
        CUSTOM -> null
    }

    companion object {
        /** New installs start on the new standard. */
        val DEFAULT = BWF_15

        fun of(config: ScoreConfig): ScoringFormat = when {
            config.bestOf != 3 || !config.winByTwo -> CUSTOM
            config.targetPoints == 15 -> BWF_15
            config.targetPoints == 21 -> BWF_21
            else -> CUSTOM
        }
    }
}

/** One-line summary for history cards and the Rules screen, e.g. "BWF 3×15" or "Custom: best of 1, to 11, win by 2". */
fun ScoreConfig.formatSummary(): String = when (format) {
    ScoringFormat.BWF_15 -> "BWF 3×15"
    ScoringFormat.BWF_21 -> "BWF 3×21"
    ScoringFormat.CUSTOM -> "Custom: best of $bestOf, to $targetPoints" + if (winByTwo) " (win by 2, cap $pointCap)" else ""
}

/** Stored form of the last-used scoreboard settings: "bestOf|target|winByTwo|matchType". */
internal object ScoreConfigCodec {
    fun encode(config: ScoreConfig): String =
        "${config.bestOf}|${config.targetPoints}|${config.winByTwo}|${config.matchType.name}"

    /** Null when [text] is missing or malformed. */
    fun decode(text: String?): ScoreConfig? {
        val parts = text?.split('|') ?: return null
        if (parts.size != 4) return null
        val bestOf = parts[0].toIntOrNull()?.takeIf { it == 1 || it == 3 } ?: return null
        val target = parts[1].toIntOrNull()?.let(ScoreConfig::clampTarget) ?: return null
        val winByTwo = parts[2].toBooleanStrictOrNull() ?: return null
        val type = MatchType.entries.firstOrNull { it.name == parts[3] } ?: return null
        return ScoreConfig(bestOf = bestOf, targetPoints = target, winByTwo = winByTwo, matchType = type)
    }
}
