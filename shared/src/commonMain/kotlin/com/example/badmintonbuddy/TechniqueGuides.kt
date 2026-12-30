package com.example.badmintonbuddy

/** A short written guide bundled with the app, so each Technique category has content offline. */
data class TechniqueGuide(
    val category: String,
    val summary: String,
    val steps: List<String>,
    val mistakes: List<String>
) {
    /** Read Aloud text: summary, numbered steps, then common mistakes. Always reads the full guide. */
    fun spokenText(): String = buildList {
        add("$category: step by step.")
        add(summary)
        steps.forEachIndexed { index, step -> add("Step ${index + 1}. $step") }
        if (mistakes.isNotEmpty()) {
            add("Common mistakes.")
            addAll(mistakes)
        }
    }.joinToString("\n")
}

/** The written guides, which work offline. */
object TechniqueGuides {
    val all: List<TechniqueGuide> = listOf(
        TechniqueGuide(
            category = "Serving",
            summary = "A tight low serve and a deep high serve, both struck below the server's waist (1.15 m) with the racket moving upward.",
            steps = listOf(
                "Low serve: stand close to the front service line with the racket foot forward and a short backhand grip.",
                "Hold the shuttle by the feathers in front of the racket face, cork pointing down.",
                "Push the shuttle with a short, smooth thumb-led stroke; no big backswing, no wrist flick.",
                "Aim to skim the net tape and land just past the short service line.",
                "High serve (singles): stand further back, swing forehand underarm through the shuttle and aim high and deep to the back boundary line.",
                "Keep both feet in contact with the floor and stationary until the serve is struck."
            ),
            mistakes = listOf(
                "Contact above 1.15 m from the court surface (a service fault).",
                "Lifting the low serve too high, which invites an attack.",
                "Dragging or lifting a foot during the serve."
            )
        ),
        TechniqueGuide(
            category = "Court Movement",
            summary = "Reach all six corners from a balanced base in the centre, then recover there after every shot.",
            steps = listOf(
                "Start in a ready stance near mid-court: feet shoulder-width, knees bent, racket up.",
                "Split-step (a small hop) as your opponent hits, so you can push off in any direction.",
                "Front corners: chassé or step, then lunge with the racket-side foot leading and the knee over the ankle.",
                "Rear corners: turn the shoulders and use chassé or cross-behind steps to get behind the shuttle.",
                "Mid-court sides: one or two side steps, finishing with a wide racket-side step.",
                "Push back off the leading foot and recover to the centre before the next shot."
            ),
            mistakes = listOf(
                "Standing flat-footed instead of split-stepping.",
                "Lunging with the knee collapsing inward or past the toes.",
                "Watching your own shot instead of recovering to the centre."
            )
        ),
        TechniqueGuide(
            category = "Positioning",
            summary = "Doubles pairs attack front-and-back and defend side-by-side; singles players recover to a central base.",
            steps = listOf(
                "Attack (doubles): when your side hits down, take front-and-back. The back player smashes or drops, the front player covers the net.",
                "Defence (doubles): when you lift, move side-by-side, each covering your half of the court.",
                "Rotate: after a lift, the front player drops back to the side of the shuttle and the partner takes the other side.",
                "When you regain the attack, whoever is nearer the net moves forward to the front position.",
                "Singles: recover to a base slightly behind the centre of the court after each shot, adjusting toward where the opponent is most likely to reply.",
                "Talk to your partner: short calls like \"mine\", \"yours\" and \"back\" prevent clashes."
            ),
            mistakes = listOf(
                "Both doubles players standing at the back, leaving the net open.",
                "Staying front-and-back after lifting, which leaves a side open to a smash.",
                "Not recovering to base in singles, so the next shot is out of reach."
            )
        ),
        TechniqueGuide(
            category = "Shot Selection",
            summary = "Choose shots that move your opponent and buy time when under pressure.",
            steps = listOf(
                "Under pressure: play a high, deep clear to the back to recover your position.",
                "When the shuttle is high and you are balanced behind it: smash downward, ideally at the body or a sideline.",
                "Use a drop shot from the same preparation as a clear or smash to disguise it.",
                "At the net: play a tight net shot when you take the shuttle near the tape; lift deep if you take it low.",
                "In doubles, keep the shuttle flat or downward; avoid lifting unless you have to.",
                "Aim to move your opponent to the four corners rather than hitting back to the middle."
            ),
            mistakes = listOf(
                "Smashing from off-balance or behind the body, which gives up position.",
                "Short clears that land mid-court and are easy to attack.",
                "Repeating the same pattern so the opponent can anticipate it."
            )
        )
    )

    /** The guide for a category, or null if none is bundled. */
    fun forCategory(category: String): TechniqueGuide? =
        all.firstOrNull { it.category.equals(category.trim(), ignoreCase = true) }
}
