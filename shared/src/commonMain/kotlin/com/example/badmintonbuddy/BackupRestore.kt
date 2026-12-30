package com.example.badmintonbuddy

enum class RestoreMode { MERGE, REPLACE }

/**
 * Exactly what a restore writes. With [wipeFirst] every history/match/preset/pattern/plan/bookmark row is deleted
 * (inside the same transaction) before the rows below are inserted; [clips] are the backup clip ids
 * to move into the clip store. [settings] is null when settings are left alone.
 */
data class RestorePlan(
    val wipeFirst: Boolean,
    val drills: List<BackupDrill>,
    val matches: List<BackupMatch>,
    val presets: List<BackupPreset>,
    val bookmarks: List<BackupBookmark>,
    val clips: List<BackupClip>,
    val settings: BackupSettings?,
    val patterns: List<BackupPattern> = emptyList(),
    val plans: List<BackupPlan> = emptyList()
) {
    val rowCount get() = drills.size + matches.size + presets.size + bookmarks.size + patterns.size + plans.size
}

/**
 * Decides what a restore adds. Merge keeps everything already on the phone and adds only what's new:
 * - drills: same [BackupDrill.completedAtMillis] + goal mode, sets, reps and zones = already here;
 * - matches: same creation time + the four player names (trimmed, case-insensitive) = already here;
 * - presets: same name and same drill settings = already here; same name but different settings is
 *   kept under a new name, e.g. "Speed drill (2)";
 * - patterns: like presets (same name and steps = already here); rows this app can't play are left out;
 * - training plans: by ID; the plan that is active on the phone stays the active one;
 * - bookmarks: by section ID; clips: by clip ID.
 * Settings change only when [restoreSettings] is true. Replace restores everything in the backup.
 */
object BackupMerge {
    fun plan(
        current: BackupData,
        currentClipIds: Set<String>,
        backup: BackupContents,
        mode: RestoreMode,
        restoreSettings: Boolean
    ): RestorePlan = when (mode) {
        RestoreMode.REPLACE -> RestorePlan(
            wipeFirst = true,
            drills = backup.data.drills.distinctBy(::drillKey),
            matches = backup.data.matches.distinctBy(::matchKey),
            presets = renameClashes(emptyList(), backup.data.presets),
            bookmarks = backup.data.bookmarks.distinctBy { it.sectionId },
            clips = backup.clips,
            settings = backup.settings,
            patterns = newPatterns(emptyList(), backup.data.patterns),
            plans = newPlans(emptyList(), backup.data.plans)
        )
        RestoreMode.MERGE -> {
            val drillKeys = current.drills.mapTo(HashSet(), ::drillKey)
            val matchKeys = current.matches.mapTo(HashSet(), ::matchKey)
            val bookmarkIds = current.bookmarks.mapTo(HashSet()) { it.sectionId }
            RestorePlan(
                wipeFirst = false,
                drills = backup.data.drills.filter { drillKeys.add(drillKey(it)) },
                matches = backup.data.matches.filter { matchKeys.add(matchKey(it)) },
                presets = renameClashes(current.presets, backup.data.presets),
                bookmarks = backup.data.bookmarks.filter { bookmarkIds.add(it.sectionId) },
                clips = backup.clips.filter { it.id !in currentClipIds },
                settings = if (restoreSettings) backup.settings else null,
                patterns = newPatterns(current.patterns, backup.data.patterns),
                plans = newPlans(current.plans, backup.data.plans)
            )
        }
    }

    internal fun drillKey(d: BackupDrill) = listOf(d.completedAtMillis, d.goalMode, d.totalSets, d.totalReps, d.zonesCount)

    internal fun matchKey(m: BackupMatch) =
        listOf(m.createdAtMillis.toString()) + listOf(m.nameA1, m.nameA2, m.nameB1, m.nameB2).map { it.trim().lowercase() }

    /** Training plans to add on top of [existing]. Only one plan can be active, so any other is added as stopped. */
    internal fun newPlans(existing: List<BackupPlan>, incoming: List<BackupPlan>): List<BackupPlan> {
        val ids = existing.mapTo(HashSet()) { it.id }
        val active = PlanStatus.ACTIVE.name
        var hasActive = existing.any { it.status == active }
        return incoming.filter { ids.add(it.id) }.map { plan ->
            if (plan.status == active && hasActive) plan.copy(status = PlanStatus.STOPPED.name)
            else plan.also { if (it.status == active) hasActive = true }
        }
    }

    /** Patterns to add on top of [existing], with clashing names and ids changed. Nothing here is overwritten. */
    internal fun newPatterns(existing: List<BackupPattern>, incoming: List<BackupPattern>): List<BackupPattern> {
        val all = existing.toMutableList()
        val added = mutableListOf<BackupPattern>()
        for (pattern in incoming) {
            if (PatternRules.fromStored(pattern.id, pattern.name, pattern.description, pattern.steps, pattern.version) == null) continue
            if (all.any { it.steps == pattern.steps && it.description == pattern.description && (it.name == pattern.name || isRenamedCopy(it.name, pattern.name)) }) continue
            val new = pattern.copy(
                id = if (all.any { it.id == pattern.id }) PatternRules.newId() else pattern.id,
                name = PatternRules.uniqueName(pattern.name, all.map { it.name })
            )
            all += new
            added += new
        }
        return added
    }

    /** Presets to add on top of [existing]: identical ones are skipped, name clashes renamed "Name (2)". */
    internal fun renameClashes(existing: List<BackupPreset>, incoming: List<BackupPreset>): List<BackupPreset> {
        val all = existing.toMutableList()
        val added = mutableListOf<BackupPreset>()
        for (preset in incoming) {
            // Already here, possibly under the name an earlier merge gave it ("Name (2)"), so merging twice adds nothing.
            if (all.any { sameSettings(it, preset) && (it.name == preset.name || isRenamedCopy(it.name, preset.name)) }) continue
            val taken = all.mapTo(HashSet()) { it.name }
            val renamed = if (preset.name in taken) preset.copy(name = uniqueName(preset.name, taken)) else preset
            all += renamed
            added += renamed
        }
        return added
    }

    private fun sameSettings(a: BackupPreset, b: BackupPreset) = a.copy(name = "") == b.copy(name = "")

    private fun isRenamedCopy(candidate: String, original: String) =
        candidate.startsWith("$original (") && Regex("\\(\\d+\\)").matches(candidate.removePrefix("$original "))

    /** "Speed drill" → "Speed drill (2)", "(3)"… — the first name not in [taken]. */
    fun uniqueName(name: String, taken: Set<String>): String {
        if (name !in taken) return name
        val base = Regex("^(.*) \\((\\d+)\\)$").matchEntire(name)?.groupValues?.get(1) ?: name
        var n = 2
        while ("$base ($n)" in taken) n++
        return "$base ($n)"
    }
}
