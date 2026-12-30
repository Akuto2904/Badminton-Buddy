package com.example.badmintonbuddy

/** Budget tiers; [label] matches the value persisted by [SettingsRepository.setEquipmentBudget]. */
enum class BudgetTier(val label: String, val blurb: String) {
    VALUE("Value", "Durable, affordable gear"),
    BALANCED("Balanced", "Best performance per pound"),
    PREMIUM("Premium", "Flagship feel and specialisation");

    companion object {
        fun fromLabel(label: String): BudgetTier = entries.firstOrNull { it.label == label } ?: VALUE

        /** The player's chosen tier first, then the remaining tiers in ascending price. */
        fun orderedFor(selected: BudgetTier): List<BudgetTier> = listOf(selected) + entries.filter { it != selected }
    }
}

data class GearOption(
    val tier: BudgetTier,
    val name: String,
    /** Short spec line, e.g. "Head-heavy • Hi-flex" or "0.70 mm • 20–24 lb". */
    val profile: String,
    val benefit: String
)

/**
 * Equipment advice for one section at one skill level.
 * [tierNotes] explain tiers with no specific picks; [general] marks advice that applies to every budget;
 * [keyPoint] is one short must-know line shown with every pick in the section (e.g. why court shoes matter).
 */
data class TailoredAdvice(
    val options: List<GearOption>,
    val playstyle: String,
    val setup: String,
    val tierNotes: Map<BudgetTier, String> = emptyMap(),
    val general: String? = null,
    val keyPoint: String? = null
) {
    fun optionsFor(tier: BudgetTier): List<GearOption> = options.filter { it.tier == tier }
    fun noteFor(tier: BudgetTier): String? = tierNotes[tier]
}

const val EQUIPMENT_DESTINATION = "Equipment"

val equipmentSections = listOf("Racquets", "Strings & Tension", "Shoes", "Shuttles", "Grip Types")

/** A favourite about equipment has this and its section as its category. */
internal const val EQUIPMENT_CATEGORY_PREFIX = "Equipment • "

/** The bookmark ID of a section's advice for one skill level. */
fun equipmentBookmarkId(section: String, skillLevel: String): String = "equipment:$section:$skillLevel"

/** Advice scoped to exactly one skill level, so players never see other tiers' picks mixed in. */
fun adviceFor(section: String, skillLevel: String): TailoredAdvice = when (section) {
    "Racquets" -> racquetAdvice(skillLevel)
    "Strings & Tension" -> stringAdvice(skillLevel)
    "Shoes" -> shoeAdvice(skillLevel)
    "Shuttles" -> shuttleAdvice(skillLevel)
    else -> gripAdvice(skillLevel)
}

private const val SHOE_KEY_POINT =
    "Play in indoor court shoes with non-marking gum-rubber soles. Running shoes have tall, soft heels " +
        "and little side support, so a hard sideways push can roll your ankle, and their soles slip on court floors."

private fun shoeAdvice(skillLevel: String): TailoredAdvice = when (skillLevel) {
    "Beginner" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "ASICS Gel-Rocket / Yonex Power Cushion 37", "Non-marking gum sole • Basic cushioning",
                "Real court grip and side support for one or two sessions a week, at an entry price."),
            GearOption(BudgetTier.BALANCED, "Yonex Power Cushion 65 Z", "Power Cushion midsole • Roomy toe box",
                "A durable all-rounder that protects knees and heels as you start lunging and jumping more."),
            GearOption(BudgetTier.PREMIUM, "Yonex Power Cushion Comfort Z", "Maximum cushioning • Comfort fit",
                "Extra shock absorption for heavier players or sore joints; you don't need a stiff speed shoe yet.")
        ),
        keyPoint = SHOE_KEY_POINT,
        playstyle = "Casual and club play: prioritise grip, fit and cushioning over weight.",
        setup = "Try shoes on in the afternoon with your playing socks; leave a thumb's width at the toe."
    )

    "Intermediate" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "ASICS Gel-Blade / Li-Ning Saga Lite", "Gum sole • Low profile",
                "Stable, low-to-the-floor feel for quicker split steps without a big spend."),
            GearOption(BudgetTier.BALANCED, "Yonex Power Cushion 65 Z / Victor P9200", "Firm heel counter • Herringbone grip",
                "Holds the foot steady on deep lunges and fast recoveries through long club nights."),
            GearOption(BudgetTier.PREMIUM, "Yonex Power Cushion Eclipsion Z", "Lateral stability frame • Cushioned",
                "Extra support for heavy rear-court landings and sharp changes of direction.")
        ),
        keyPoint = SHOE_KEY_POINT,
        playstyle = "Regular league or club play: stability and heel support matter most as footwork speeds up.",
        setup = "Replace shoes when the sole tread is smooth or the heel feels soft; worn soles slip."
    )

    else -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Previous-season Yonex Power Cushion 65 Z or Eclipsion Z",
                "Flagship sole & support • Older colourway",
                "Last season's models keep the same grip and stability at a noticeably lower price."),
            GearOption(BudgetTier.BALANCED, "Victor P9200 / Mizuno Wave Fang Pro", "Supportive upper • Responsive cushioning",
                "Tournament-level stability for heavy training weeks, without the very top price."),
            GearOption(BudgetTier.PREMIUM, "Yonex Power Cushion Aerus Z / 88 Dial", "Lightweight speed shoe • Lock-down fit",
                "Minimal weight and a locked-in fit for explosive, high-intensity singles and doubles footwork.")
        ),
        keyPoint = SHOE_KEY_POINT,
        playstyle = "Competitive play: match the shoe to your footwork; light for speed, supportive for heavy movers.",
        setup = "Rotate two pairs in heavy training weeks so the midsole cushioning can recover."
    )
}

private const val SHUTTLE_KEY_POINT =
    "Nylon shuttles last far longer, so they suit drills and casual games; feather shuttles fly more " +
        "consistently and are used in competition but break sooner. Pick feather speed for hall temperature: " +
        "most UK indoor halls use 77, colder halls 78 and warm halls 76."

private fun shuttleAdvice(skillLevel: String): TailoredAdvice = when (skillLevel) {
    "Beginner" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Mavis 300", "Nylon • Long-lasting",
                "Tough, low-cost shuttles for learning strokes and casual games without worrying about breakage."),
            GearOption(BudgetTier.BALANCED, "Yonex Mavis 350", "Nylon • Club standard",
                "The common club nylon: steady, predictable flight that survives many sessions."),
            GearOption(BudgetTier.PREMIUM, "Yonex Mavis 2000", "Premium nylon • Feather-like flight",
                "The closest nylon feel to feathers, so the step up to feather shuttles later feels natural.")
        ),
        keyPoint = SHUTTLE_KEY_POINT,
        playstyle = "Learning and social play: nylon is the sensible choice at every budget.",
        setup = "Nylon caps show speed: green slow, blue medium, red fast. Blue suits most halls."
    )

    "Intermediate" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Mavis 350", "Nylon • Drill workhorse",
                "Cheap enough for multi-shuttle feeding and drills, saving feathers for match play."),
            GearOption(BudgetTier.BALANCED, "Yonex Aeroplane feather shuttles", "Feather • Speed 76/77/78",
                "Affordable feathers for league nights that introduce true feather flight and touch."),
            GearOption(BudgetTier.PREMIUM, "Yonex Aerosensa 30", "Feather • Speed 76/77/78",
                "Consistent league-grade feathers for reliable clears, drops and net shots in matches.")
        ),
        keyPoint = SHUTTLE_KEY_POINT,
        playstyle = "Club and league play: nylon for drills, feathers for matches.",
        setup = "Test a feather shuttle with a full underarm clear from the back line; it should land near the opposite doubles long service line (about 53–99 cm short of the back line)."
    )

    else -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Mavis 2000", "Premium nylon • Training",
                "Feather-like nylon for long training blocks, keeping feather costs for competition."),
            GearOption(BudgetTier.BALANCED, "Yonex Aerosensa 30", "Feather • Speed 76/77/78",
                "Durable, consistent feathers for high-volume match practice and league fixtures."),
            GearOption(BudgetTier.PREMIUM, "Yonex Aerosensa 50", "Top-grade feather • Speed 76/77/78",
                "Tournament-grade flight and accuracy for competition and match preparation.")
        ),
        keyPoint = SHUTTLE_KEY_POINT,
        playstyle = "Competitive play: train and compete with the shuttle grade your events use.",
        setup = "Carry a spare tube one speed faster or slower for halls that run unusually cold or warm."
    )
}

private fun racquetAdvice(skillLevel: String): TailoredAdvice = when (skillLevel) {
    "Beginner" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Astrox 77 Play", "Head-heavy • Hi-flex",
                "Easy power for baseline clears and steep smashes."),
            GearOption(BudgetTier.VALUE, "Yonex Nanoflare 700 Play", "Head-light • Flexible",
                "Quick handling for defensive blocks and flat drives."),
            GearOption(BudgetTier.VALUE, "Yonex Arcsaber 7 Play", "Even balance • Hi-flex",
                "Forgiving, predictable sweet spot for rally consistency.")
        ),
        tierNotes = mapOf(
            BudgetTier.BALANCED to "Spending more rarely helps yet — a flexible Play frame plus a good restring gives the biggest gain.",
            BudgetTier.PREMIUM to "Hold off on stiff flagship frames until your swing is consistent; they offer little free power."
        ),
        playstyle = "Singles & rear-court doubles attack: Astrox 77 Play. Fast doubles defence: Nanoflare 700 Play. All-round play: Arcsaber 7 Play.",
        setup = "Stick to 4U (80–84 g) to prevent shoulder fatigue and test the grip size in person."
    )

    "Intermediate" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Astrox 88D Game / Victor Thruster F C", "Head-heavy • Medium-stiff",
                "Heavy backcourt smash power with solid transition speed."),
            GearOption(BudgetTier.BALANCED, "Yonex Nanoflare 700 Tour / Victor Auraspeed 90F", "Head-light • Medium",
                "Aerodynamic frame for rapid mid-court drives and counter-attacks."),
            GearOption(BudgetTier.PREMIUM, "Yonex Arcsaber 7 Pro / Li-Ning Halbertec 6000", "Even balance • Medium",
                "Extended shuttle hold for tight drops and corner placement.")
        ),
        playstyle = "Rear-court doubles & aggressive singles: Astrox 88D Game or Thruster F C. Defensive doubles: Nanoflare 700 Tour or Auraspeed 90F. Precision rally play: Arcsaber 7 Pro or Halbertec 6000.",
        setup = "Choose a stiffness and balance you can still swing cleanly late in a third set. Demo similar frames before upgrading."
    )

    else -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.PREMIUM, "Yonex Astrox 100 ZZ / Victor Thruster Ryuga Metallic", "Head-heavy • Extra-stiff",
                "Maximum steep attacking pressure from the baseline."),
            GearOption(BudgetTier.PREMIUM, "Yonex Astrox 88D Pro", "Head-heavy • Stiff",
                "Rear-court smash weight with fast recovery for follow-up kills."),
            GearOption(BudgetTier.PREMIUM, "Yonex Nanoflare 1000 Z", "Head-light • Extra-stiff",
                "Explosive swing speed for flat counters and net interceptions."),
            GearOption(BudgetTier.PREMIUM, "Yonex Arcsaber 11 Pro / Li-Ning Halbertec 9000", "Even balance • Stiff",
                "Pinpoint directional accuracy and deceptive shuttle hold.")
        ),
        tierNotes = mapOf(
            BudgetTier.VALUE to "Look for a previous-generation flagship or a demo frame from a trusted retailer.",
            BudgetTier.BALANCED to "Mid-range “Tour” or “Game” versions of these frames keep the feel at a lower price."
        ),
        playstyle = "Relentless singles attack: Astrox 100 ZZ or Thruster Ryuga Metallic. Rear-court doubles: Astrox 88D Pro. High-speed doubles defence: Nanoflare 1000 Z. Tactical rally control: Arcsaber 11 Pro or Halbertec 9000.",
        setup = "Extra-stiff frames offer no free power on late hits. Demo demanding models first and match weight/grip to your endurance."
    )
}

private fun stringAdvice(skillLevel: String): TailoredAdvice = when (skillLevel) {
    "Beginner" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex BG65", "0.70 mm • 20–24 lb",
                "Soft, forgiving and very durable — the benchmark club string."),
            GearOption(BudgetTier.BALANCED, "Yonex BG66 Ultimax", "0.65 mm • 22–24 lb",
                "Thinner and livelier for effortless clears at modest tension.")
        ),
        tierNotes = mapOf(
            BudgetTier.PREMIUM to "Premium thin strings break faster at this stage; a durable string saves money and feels consistent."
        ),
        playstyle = "All-round durability: BG65. Extra bounce for easier rear-court clears: BG66 Ultimax.",
        setup = "Start around 20–23 lb (drop ~2 lb for plastic shuttles) and stay within your racquet's printed tension limit."
    )

    "Intermediate" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.BALANCED, "Yonex BG66 Ultimax", "0.65 mm • 24–27 lb",
                "High repulsion and a crisp sound for all-court attack."),
            GearOption(BudgetTier.BALANCED, "Yonex BG80 / BG80 Power", "0.68 mm • 25–28 lb",
                "Hard, textured feel for heavy smash transfer and slice control."),
            GearOption(BudgetTier.PREMIUM, "Yonex Exbolt 65 / 63", "0.63–0.65 mm • 25–28 lb",
                "Elastic snap for fast drives, more durable than ultra-thin strings."),
            GearOption(BudgetTier.PREMIUM, "Yonex Aerobite", "0.67/0.61 mm hybrid • 25–27 lb",
                "High-friction mains for extra spin and tight net shots.")
        ),
        tierNotes = mapOf(
            BudgetTier.VALUE to "BG65 at 22–25 lb still performs well and cuts restringing costs."
        ),
        playstyle = "Heavy singles & rear-court doubles: BG80. Fast doubles exchanges: Exbolt 65 or BG66 Ultimax. Front-court touch: Aerobite.",
        setup = "Raise tension 1–2 lb at a time as your accuracy improves, drop 2 lb for plastic shuttles, and never exceed your frame's max rating."
    )

    else -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.BALANCED, "Yonex BG80 / BG80 Power", "0.68 mm • 26–28 lb",
                "Textured fibres bite the cork for steep, heavy smashes."),
            GearOption(BudgetTier.BALANCED, "Yonex BG66 Ultimax", "0.65 mm • 25–27 lb",
                "Lively all-court repulsion with a crisp, responsive feel."),
            GearOption(BudgetTier.PREMIUM, "Yonex Exbolt 65 / 63", "0.63–0.65 mm • 26–28 lb",
                "Explosive shuttle exit for rapid doubles blocks and counters."),
            GearOption(BudgetTier.PREMIUM, "Yonex Aerobite / Aerobite Boost", "0.67/0.61 mm hybrid • 26–30 lb",
                "Maximum spin for tumbling net shots and deceptive drops.")
        ),
        tierNotes = mapOf(
            BudgetTier.VALUE to "Durable BG65 or BG65 Titanium at your usual tension works for training; save thin strings for matches."
        ),
        playstyle = "Singles & backcourt power: BG80. High-tempo doubles: Exbolt 63/65. Net & rally specialists: Aerobite.",
        setup = "Higher tension shrinks the sweet spot for sharper control. Always check model-specific limits (e.g. Astrox 100 ZZ: 20–28 lb for 4U, 21–29 lb for 3U)."
    )
}

private const val GRIP_KEY_POINT =
    "Overgrips wrap over the factory grip and are cheap to change; replacement grips swap out the factory " +
        "grip and add cushioning. Every layer thickens the handle, so keep it slim enough for quick forehand-" +
        "backhand changes, and replace any grip once it feels smooth or slippery."

private fun gripAdvice(skillLevel: String): TailoredAdvice = when (skillLevel) {
    "Beginner" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Super Grap", "Tacky PU overgrip • Thin",
                "A cheap, comfortable overgrip; easy to fit and change while you learn."),
            GearOption(BudgetTier.BALANCED, "Yonex Super Grap Tough", "Tacky PU overgrip • Durable",
                "Lasts longer between changes, so there is less upkeep for weekly play."),
            GearOption(BudgetTier.PREMIUM, "Karakal PU Super Grip", "Cushioned replacement grip • Tacky",
                "Replaces a worn factory grip with a softer one that absorbs shock and eases a tight hold.")
        ),
        keyPoint = GRIP_KEY_POINT,
        playstyle = "Learning strokes: a relaxed hold makes switching between forehand and backhand grips smoother.",
        setup = "Choose a comfortable, neutral handle size; add a thin overgrip if it feels too narrow, and avoid squeezing between shots."
    )

    "Intermediate" -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Victor GR262", "PU overgrip • Thin",
                "Thin and tacky for fast grip transitions at a low price per grip."),
            GearOption(BudgetTier.BALANCED, "Yonex Twin Wave Grip", "Ridged overgrip • Medium",
                "Raised ridges help your fingers feel the bevels and find the right grip quickly."),
            GearOption(BudgetTier.PREMIUM, "Tourna Grip Original", "Dry-feel overgrip • Thin",
                "Grips better as your hands sweat, for long league nights.")
        ),
        keyPoint = GRIP_KEY_POINT,
        playstyle = "Singles: quick bevel changes on rear-court footwork. Doubles: a secure, slip-free hold for flat drive exchanges.",
        setup = "Adjust thickness gradually: fingers should wrap securely without feeling locked or forced open."
    )

    else -> TailoredAdvice(
        options = listOf(
            GearOption(BudgetTier.VALUE, "Yonex Super Grap (30-grip roll)", "Tacky PU overgrip • Bulk",
                "The lowest cost per grip, so you can refresh it every few sessions in heavy training."),
            GearOption(BudgetTier.BALANCED, "Yonex Towel Grip", "Cotton towel grip • Absorbent",
                "Soaks up sweat in hot halls and long tournament days; carry spares, as it wears quickly."),
            GearOption(BudgetTier.PREMIUM, "Karakal PU Super Grip + thin overgrip", "Replacement base + overgrip • Custom thickness",
                "Tune the exact handle size and feel you want, refreshing the overgrip before each event.")
        ),
        keyPoint = GRIP_KEY_POINT,
        playstyle = "Singles: seamless smash-to-drop preparation. Front-court doubles: crisp finger-squeeze control at the net.",
        setup = "Keep a slim-to-medium profile; bulky grips restrict wrist and finger snap."
    )
}

/**
 * The single recommendation shown for one section + skill level + budget tier. Exactly one of
 * [options], [note] or [general] carries the advice; nothing from other tiers, sections or levels.
 */
data class FocusedRecommendation(
    val section: String,
    val skillLevel: String,
    val tier: BudgetTier,
    val options: List<GearOption>,
    val note: String? = null,
    val general: String? = null,
    val keyPoint: String? = null
) {
    /** What Read Aloud speaks: exactly what the focused card shows, in reading order. */
    fun spokenText(sectionLabel: String): String = buildList {
        add(
            if (general != null) "$sectionLabel for ${skillLevel.lowercase()} players, all budgets."
            else "$sectionLabel for ${skillLevel.lowercase()} players, ${tier.label.lowercase()} budget."
        )
        (general ?: note)?.let(::add)
        options.forEach { add("${it.name}. ${it.profile}. ${it.benefit}") }
        keyPoint?.let(::add)
    }.joinToString("\n")
}

/** The single recommendation shown for a section, skill level and budget. */
fun focusedRecommendation(section: String, skillLevel: String, tier: BudgetTier): FocusedRecommendation {
    val advice = adviceFor(section, skillLevel)
    val general = advice.general
    if (general != null) {
        return FocusedRecommendation(section, skillLevel, tier, options = emptyList(), general = general, keyPoint = advice.keyPoint)
    }
    val options = advice.optionsFor(tier)
    return FocusedRecommendation(
        section = section,
        skillLevel = skillLevel,
        tier = tier,
        options = options,
        note = if (options.isEmpty()) {
            advice.noteFor(tier) ?: "No specific ${tier.label.lowercase()} picks at the ${skillLevel.lowercase()} level."
        } else null,
        keyPoint = advice.keyPoint
    )
}
