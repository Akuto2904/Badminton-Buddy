package com.example.badmintonbuddy

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * What a `.bbbackup` file holds once decrypted: a ZIP with
 * - `manifest.json`  — [BackupManifest]
 * - `settings.json`  — [BackupSettings]
 * - `data.json`      — [BackupData] (history, matches, presets, bookmarks, patterns, training plans)
 * - `clips/index.json` + `clips/<id>.mp4` — only when form videos are included.
 *
 * Every field has an explicit JSON name and a default, so a backup written by an older format version
 * (with fewer fields) still imports, and renaming a Kotlin property never breaks old files.
 * The YouTube tutorial cache, Keystore material and leftover account data are never included.
 */
object BackupFormat {
    /** Version of the data inside the ZIP. Bump when [BackupData] changes incompatibly. */
    const val FORMAT_VERSION = 1
    const val EXTENSION = "bbbackup"
    const val MIME_TYPE = "application/octet-stream"

    const val MANIFEST = "manifest.json"
    const val SETTINGS = "settings.json"
    const val DATA = "data.json"
    const val CLIP_INDEX = "clips/index.json"
    const val CLIP_PREFIX = "clips/"
    const val CLIP_SUFFIX = ".mp4"

    /** Clip ids are UUIDs; anything else could escape a folder, so it is rejected. */
    private val CLIP_ID = Regex("[A-Za-z0-9-]{1,64}")
    fun isValidClipId(id: String) = CLIP_ID.matches(id)
    fun clipEntryName(id: String) = "$CLIP_PREFIX$id$CLIP_SUFFIX"

    /** "BadmintonBuddy-backup-2026-11-30.bbbackup" for an ISO local date "2026-11-30". */
    fun defaultFileName(isoDate: String) = "BadmintonBuddy-backup-$isoDate.$EXTENSION"
    fun defaultCsvFileName(isoDate: String) = "BadmintonBuddy-history-$isoDate.zip"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
}

/** "About 240 MB with videos, 1 MB without". */
fun backupSizeEstimateLabel(dataBytes: Long, videoBytes: Long): String {
    val without = PracticeClipRules.formatSize(dataBytes.coerceAtLeast(1024))
    return if (videoBytes > 0) {
        "About ${PracticeClipRules.formatSize(dataBytes + videoBytes)} with videos, $without without"
    } else {
        "About $without (no form videos to include)"
    }
}

@Serializable
data class BackupCounts(
    @SerialName("drills") val drills: Int = 0,
    @SerialName("matches") val matches: Int = 0,
    @SerialName("presets") val presets: Int = 0,
    @SerialName("bookmarks") val bookmarks: Int = 0,
    @SerialName("videos") val videos: Int = 0,
    @SerialName("patterns") val patterns: Int = 0,
    @SerialName("plans") val plans: Int = 0
)

@Serializable
data class BackupManifest(
    @SerialName("formatVersion") val formatVersion: Int = 0,
    @SerialName("appVersion") val appVersion: String = "",
    @SerialName("schemaVersion") val schemaVersion: Long = 0,
    @SerialName("createdAtMillis") val createdAtMillis: Long = 0,
    @SerialName("counts") val counts: BackupCounts = BackupCounts(),
    @SerialName("includesVideos") val includesVideos: Boolean = false
)

/** One DrillHistory row. Fields after [zonesCount] arrived in later schema versions and default to "no detail". */
@Serializable
data class BackupDrill(
    @SerialName("completedAtMillis") val completedAtMillis: Long,
    @SerialName("goalMode") val goalMode: String = "",
    @SerialName("totalSets") val totalSets: Long = 0,
    @SerialName("totalReps") val totalReps: Long = 0,
    @SerialName("paceSeconds") val paceSeconds: Double = 0.0,
    @SerialName("zonesCount") val zonesCount: Long = 0,
    @SerialName("detailVersion") val detailVersion: Long = 0,
    @SerialName("activeSeconds") val activeSeconds: Long = 0,
    @SerialName("targetReps") val targetReps: Long = 0,
    @SerialName("targetDurationSeconds") val targetDurationSeconds: Long = 0,
    @SerialName("directions") val directionsCsv: String = "",
    @SerialName("fakeCuesEnabled") val fakeCuesEnabled: Boolean = false,
    @SerialName("sensorActive") val sensorActive: Boolean = false,
    @SerialName("movementPulses") val movementPulses: Long = 0,
    @SerialName("measuredMoves") val measuredMoves: Long = 0,
    @SerialName("averageSpeedMs") val averageSpeedMs: Double? = null,
    @SerialName("topSpeedMs") val topSpeedMs: Double? = null,
    /** Per-direction speeds in the app's stored form (see [SessionMetrics.encodeDirectionSpeeds]). */
    @SerialName("directionSpeeds") val directionSpeeds: String = "",
    /** Reaction times, added in auto-backup format 5 / schema 12; null = not measured. */
    @SerialName("reactionMedianMs") val reactionMedianMs: Long? = null,
    @SerialName("reactionBestMs") val reactionBestMs: Long? = null,
    @SerialName("reactionValid") val reactionValid: Long? = null,
    @SerialName("reactionAnticipated") val reactionAnticipated: Long? = null,
    @SerialName("reactionMissed") val reactionMissed: Long? = null,
    /** Per-corner medians in the app's stored form (see [ReactionStats.encode]). */
    @SerialName("directionReactions") val directionReactions: String? = null,
    @SerialName("fakesShown") val fakesShown: Long? = null,
    @SerialName("fakesFooled") val fakesFooled: Long? = null
)

/** One MatchRecord row (a match/series; head-to-head is computed from these). */
@Serializable
data class BackupMatch(
    @SerialName("createdAtMillis") val createdAtMillis: Long,
    @SerialName("updatedAtMillis") val updatedAtMillis: Long = createdAtMillis,
    @SerialName("matchType") val matchType: String = "",
    @SerialName("nameA1") val nameA1: String = "",
    @SerialName("nameA2") val nameA2: String = "",
    @SerialName("nameB1") val nameB1: String = "",
    @SerialName("nameB2") val nameB2: String = "",
    @SerialName("targetPoints") val targetPoints: Long = 21,
    @SerialName("bestOf") val bestOf: Long = 3,
    @SerialName("winByTwo") val winByTwo: Boolean = true,
    @SerialName("setsA") val setsA: Long = 0,
    @SerialName("setsB") val setsB: Long = 0,
    @SerialName("setScores") val setScores: String = "",
    @SerialName("status") val status: String = "COMPLETED",
    /** Added in auto-backup format 2 / schema 10: when the match was corrected; null = never. */
    @SerialName("editedAtMillis") val editedAtMillis: Long? = null
)

@Serializable
data class BackupPreset(
    @SerialName("name") val name: String,
    @SerialName("goalMode") val goalMode: String = "",
    @SerialName("targetReps") val targetReps: Long = 0,
    @SerialName("targetDurationSeconds") val targetDurationSeconds: Long = 0,
    @SerialName("totalSets") val totalSets: Long = 1,
    @SerialName("intervalSeconds") val intervalSeconds: Double = 2.0,
    @SerialName("directions") val directionsCsv: String = "",
    @SerialName("fakeCuesEnabled") val fakeCuesEnabled: Boolean = false,
    @SerialName("fakeDurationMs") val fakeDurationMs: Long = 0,
    @SerialName("fakeVarianceEnabled") val fakeVarianceEnabled: Boolean = false,
    @SerialName("fakeVarianceMs") val fakeVarianceMs: Long = 0,
    @SerialName("movementVarianceEnabled") val movementVarianceEnabled: Boolean = false,
    @SerialName("movementVarianceSeconds") val movementVarianceSeconds: Double = 0.0
)

/** A bookmarked training section; [sectionId] is the stable bookmark ID. */
@Serializable
data class BackupBookmark(
    @SerialName("sectionId") val sectionId: String,
    @SerialName("category") val category: String = "",
    @SerialName("title") val title: String = "",
    @SerialName("subtitle") val subtitle: String = ""
)

/** One of the player's own footwork patterns; [steps] is in the stored form of [PatternRules.encodeSteps]. */
@Serializable
data class BackupPattern(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String = "",
    @SerialName("description") val description: String = "",
    @SerialName("steps") val steps: String = "",
    @SerialName("version") val version: Long = 1,
    @SerialName("createdAtMillis") val createdAtMillis: Long = 0
)

/** A training plan the player started, with its sessions. Fields as in TrainingPlans.sq. */
@Serializable
data class BackupPlan(
    @SerialName("id") val id: String,
    @SerialName("planId") val planId: String = "",
    @SerialName("planVersion") val planVersion: Long = 1,
    @SerialName("startedAtMillis") val startedAtMillis: Long = 0,
    /** A [PlanStatus] name. */
    @SerialName("status") val status: String = PlanStatus.STOPPED.name,
    @SerialName("weekdays") val weekdays: String = "",
    @SerialName("reminderMinute") val reminderMinute: Long? = null,
    @SerialName("week") val week: Long = 0,
    @SerialName("session") val session: Long = 0,
    @SerialName("paceTenths") val paceTenths: Long = 0,
    @SerialName("steps") val steps: String = "",
    @SerialName("sessions") val sessions: List<BackupPlanSession> = emptyList()
)

@Serializable
data class BackupPlanSession(
    @SerialName("finishedAtMillis") val finishedAtMillis: Long,
    @SerialName("week") val week: Long = 0,
    @SerialName("session") val session: Long = 0,
    @SerialName("completed") val completed: Boolean = false,
    @SerialName("step") val step: Long = 0,
    @SerialName("paceTenths") val paceTenths: Long = 0,
    @SerialName("drillTimes") val drillTimes: String = "",
    @SerialName("keepUp") val keepUp: Double? = null,
    @SerialName("judgedCalls") val judgedCalls: Long = 0,
    @SerialName("feel") val feel: String? = null
)

@Serializable
data class BackupData(
    @SerialName("drills") val drills: List<BackupDrill> = emptyList(),
    @SerialName("matches") val matches: List<BackupMatch> = emptyList(),
    @SerialName("presets") val presets: List<BackupPreset> = emptyList(),
    @SerialName("bookmarks") val bookmarks: List<BackupBookmark> = emptyList(),
    /** Added in auto-backup format 4 / schema 11. */
    @SerialName("patterns") val patterns: List<BackupPattern> = emptyList(),
    /** Added in auto-backup format 7 / schema 13. */
    @SerialName("plans") val plans: List<BackupPlan> = emptyList()
) {
    fun counts(videos: Int) = BackupCounts(drills.size, matches.size, presets.size, bookmarks.size, videos, patterns.size, plans.size)
}

/**
 * Settings that travel with a backup. A missing (null) value — e.g. from an older backup — leaves
 * the current setting as it is. Onboarding state and the last-backup time stay with the phone.
 */
@Serializable
data class BackupSettings(
    @SerialName("playerName") val playerName: String? = null,
    @SerialName("skillLevel") val skillLevel: String? = null,
    @SerialName("equipmentBudget") val equipmentBudget: String? = null,
    @SerialName("audioCues") val audioEnabled: Boolean? = null,
    @SerialName("reminders") val remindersEnabled: Boolean? = null,
    /** Still written for older versions of the app; [theme] says more. */
    @SerialName("darkMode") val darkModeEnabled: Boolean? = null,
    @SerialName("highContrast") val highContrastMode: Boolean? = null,
    @SerialName("textScale") val textScale: Float? = null,
    @SerialName("voiceSpokenConfirmations") val voiceConfirmationsSpoken: Boolean? = null,
    @SerialName("progressRange") val progressRange: String? = null,
    @SerialName("matchPrompts") val matchPrompts: Boolean? = null,
    /** Drill call settings, added in auto-backup format 3. [drillCueStyle] is a [CueStyle] name. */
    @SerialName("drillCueStyle") val drillCueStyle: String? = null,
    @SerialName("drillEarPanning") val drillEarPanning: Boolean? = null,
    @SerialName("drillSplitStep") val drillSplitStep: Boolean? = null,
    @SerialName("drillSplitStepLeadMs") val drillSplitStepLeadMillis: Long? = null,
    @SerialName("drillLowerMusic") val drillLowerMusic: Boolean? = null,
    @SerialName("drillKeepScreenOn") val drillKeepScreenOn: Boolean? = null,
    @SerialName("drillGroupMode") val drillGroupMode: Boolean? = null,
    /** Added in auto-backup format 4. The last two are [Handedness] and [CornerLabels] names. */
    @SerialName("drillCallShots") val drillCallShots: Boolean? = null,
    @SerialName("drillHandedness") val drillHandedness: String? = null,
    @SerialName("drillCornerLabels") val drillCornerLabels: String? = null,
    /** Added in auto-backup format 6. [theme] is a [ThemeMode] name. */
    @SerialName("theme") val theme: String? = null,
    @SerialName("drillMarkFakes") val drillMarkFakes: Boolean? = null,
    @SerialName("drillCountdownSeconds") val drillCountdownSeconds: Int? = null,
    @SerialName("weeklyGoalDays") val weeklyGoalDays: Int? = null
)

/** Form-video metadata in `clips/index.json`. [source] is "RECORDED" or "UPLOADED". */
@Serializable
data class BackupClip(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String = "",
    @SerialName("createdAtMillis") val createdAtMillis: Long = 0,
    @SerialName("tag") val tag: String = "",
    @SerialName("sizeBytes") val sizeBytes: Long = 0,
    @SerialName("source") val source: String = ClipSource.RECORDED.name,
    /** Drawings and notes, exactly as stored in the clip index. Older app versions ignore this field. */
    @SerialName("review") val review: JsonElement? = null
) {
    fun toPracticeClip(sizeBytes: Long = this.sizeBytes) = PracticeClip(
        id = id,
        title = PracticeClipRules.cleanTitle(title, "Practice clip"),
        createdAtMillis = createdAtMillis,
        tag = PracticeClipRules.cleanTag(tag),
        sizeBytes = sizeBytes,
        source = ClipSource.entries.firstOrNull { it.name == source } ?: ClipSource.RECORDED,
        review = review
    )

    companion object {
        fun from(clip: PracticeClip) = BackupClip(
            id = clip.id,
            title = clip.title,
            createdAtMillis = clip.createdAtMillis,
            tag = clip.tag,
            sizeBytes = clip.sizeBytes,
            source = clip.source.name,
            review = clip.review
        )
    }
}

/** A fully decrypted and validated backup. Clip bytes are not held here; they were streamed to a sink. */
data class BackupContents(
    val manifest: BackupManifest,
    val settings: BackupSettings,
    val data: BackupData,
    val clips: List<BackupClip>
)
