package com.example.badmintonbuddy

import com.example.badmintonbuddy.db.DrillHistory
import com.example.badmintonbuddy.db.DrillHistoryQueries
import com.example.badmintonbuddy.db.MatchHistoryQueries
import com.example.badmintonbuddy.db.MatchRecord
import com.example.badmintonbuddy.db.PlanEnrollment as PlanEnrollmentRow
import com.example.badmintonbuddy.db.PlanSessionLog as PlanSessionLogRow
import com.example.badmintonbuddy.db.SavedDrillPreset
import com.example.badmintonbuddy.db.TrainingPlansQueries

// Database rows to backup rows and back. After adding a column to one of these tables, add it to the
// Backup… class (BackupModels.kt) and to both functions for that table here, or a restore loses it.

/** SQLite has no Boolean type; the tables store 1 and 0. */
internal fun Boolean.toDbLong(): Long = if (this) 1L else 0L

/** A finished drill, ready for a backup. */
internal fun DrillHistory.toBackup() = BackupDrill(
    completedAtMillis = completedAtMillis,
    goalMode = goalMode,
    totalSets = totalSets,
    totalReps = totalReps,
    paceSeconds = paceSeconds,
    zonesCount = zonesCount,
    detailVersion = detailVersion,
    activeSeconds = activeSeconds,
    targetReps = targetReps,
    targetDurationSeconds = targetDurationSeconds,
    directionsCsv = directionsCsv,
    fakeCuesEnabled = fakeCuesEnabled != 0L,
    sensorActive = sensorActive != 0L,
    movementPulses = movementPulses,
    measuredMoves = measuredMoves,
    averageSpeedMs = averageSpeedMs,
    topSpeedMs = topSpeedMs,
    directionSpeeds = directionSpeeds,
    reactionMedianMs = reactionMedianMs,
    reactionBestMs = reactionBestMs,
    reactionValid = reactionValid,
    reactionAnticipated = reactionAnticipated,
    reactionMissed = reactionMissed,
    directionReactions = directionReactions,
    fakesShown = fakesShown,
    fakesFooled = fakesFooled
)

/** A match, ready for a backup. */
internal fun MatchRecord.toBackup() = BackupMatch(
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis,
    matchType = matchType,
    nameA1 = nameA1, nameA2 = nameA2, nameB1 = nameB1, nameB2 = nameB2,
    targetPoints = targetPoints,
    bestOf = bestOf,
    winByTwo = winByTwo != 0L,
    setsA = setsA,
    setsB = setsB,
    setScores = setScores,
    status = status,
    editedAtMillis = editedAtMillis
)

/** A saved drill setup, ready for a backup. */
internal fun SavedDrillPreset.toBackup() = BackupPreset(
    name = name,
    goalMode = goalMode,
    targetReps = targetReps,
    targetDurationSeconds = targetDurationSeconds,
    totalSets = totalSets,
    intervalSeconds = intervalSeconds,
    directionsCsv = directionsCsv,
    fakeCuesEnabled = fakeCuesEnabled != 0L,
    fakeDurationMs = fakeDurationMs,
    fakeVarianceEnabled = fakeVarianceEnabled != 0L,
    fakeVarianceMs = fakeVarianceMs,
    movementVarianceEnabled = movementVarianceEnabled != 0L,
    movementVarianceSeconds = movementVarianceSeconds
)

/** Writes a drill from a backup as a new row. */
internal fun DrillHistoryQueries.insertBackup(d: BackupDrill) {
    insertDrillWithDetails(
        completedAtMillis = d.completedAtMillis,
        goalMode = d.goalMode,
        totalSets = d.totalSets,
        totalReps = d.totalReps,
        paceSeconds = d.paceSeconds,
        zonesCount = d.zonesCount,
        detailVersion = d.detailVersion,
        activeSeconds = d.activeSeconds,
        targetReps = d.targetReps,
        targetDurationSeconds = d.targetDurationSeconds,
        directionsCsv = d.directionsCsv,
        fakeCuesEnabled = d.fakeCuesEnabled.toDbLong(),
        sensorActive = d.sensorActive.toDbLong(),
        movementPulses = d.movementPulses,
        measuredMoves = d.measuredMoves,
        averageSpeedMs = d.averageSpeedMs,
        topSpeedMs = d.topSpeedMs,
        directionSpeeds = d.directionSpeeds,
        reactionMedianMs = d.reactionMedianMs,
        reactionBestMs = d.reactionBestMs,
        reactionValid = d.reactionValid,
        reactionAnticipated = d.reactionAnticipated,
        reactionMissed = d.reactionMissed,
        directionReactions = d.directionReactions,
        fakesShown = d.fakesShown,
        fakesFooled = d.fakesFooled
    )
}

/** Writes a match from a backup as a new row. */
internal fun MatchHistoryQueries.insertBackup(m: BackupMatch) {
    insertMatch(
        createdAtMillis = m.createdAtMillis,
        updatedAtMillis = m.updatedAtMillis,
        matchType = m.matchType,
        nameA1 = m.nameA1, nameA2 = m.nameA2, nameB1 = m.nameB1, nameB2 = m.nameB2,
        targetPoints = m.targetPoints,
        bestOf = m.bestOf,
        winByTwo = m.winByTwo.toDbLong(),
        setsA = m.setsA,
        setsB = m.setsB,
        setScores = m.setScores,
        status = m.status,
        editedAtMillis = m.editedAtMillis
    )
}

/** Writes a drill setup from a backup as a new row. */
internal fun DrillHistoryQueries.insertBackup(p: BackupPreset) {
    insertDrillPreset(
        name = p.name,
        goalMode = p.goalMode,
        targetReps = p.targetReps,
        targetDurationSeconds = p.targetDurationSeconds,
        totalSets = p.totalSets,
        intervalSeconds = p.intervalSeconds,
        directionsCsv = p.directionsCsv,
        fakeCuesEnabled = p.fakeCuesEnabled.toDbLong(),
        fakeDurationMs = p.fakeDurationMs,
        fakeVarianceEnabled = p.fakeVarianceEnabled.toDbLong(),
        fakeVarianceMs = p.fakeVarianceMs,
        movementVarianceEnabled = p.movementVarianceEnabled.toDbLong(),
        movementVarianceSeconds = p.movementVarianceSeconds
    )
}

/** A started training plan with its [sessions], ready for a backup. */
internal fun PlanEnrollmentRow.toBackup(sessions: List<PlanSessionLogRow>) = BackupPlan(
    id = id,
    planId = planId,
    planVersion = planVersion,
    startedAtMillis = startedAtMillis,
    status = status,
    weekdays = weekdays,
    reminderMinute = reminderMinute,
    week = week,
    session = session,
    paceTenths = paceTenths,
    steps = steps,
    sessions = sessions.map {
        BackupPlanSession(
            finishedAtMillis = it.finishedAtMillis,
            week = it.week,
            session = it.session,
            completed = it.completed != 0L,
            step = it.step,
            paceTenths = it.paceTenths,
            drillTimes = it.drillTimes,
            keepUp = it.keepUp,
            judgedCalls = it.judgedCalls,
            feel = it.feel
        )
    }
)

/** Writes a training plan and its sessions from a backup as new rows. */
internal fun TrainingPlansQueries.insertBackup(p: BackupPlan) {
    insertEnrollment(
        id = p.id,
        planId = p.planId,
        planVersion = p.planVersion,
        startedAtMillis = p.startedAtMillis,
        status = p.status,
        weekdays = p.weekdays,
        reminderMinute = p.reminderMinute,
        week = p.week,
        session = p.session,
        paceTenths = p.paceTenths,
        steps = p.steps
    )
    p.sessions.forEach {
        insertSessionLog(
            enrollmentId = p.id,
            finishedAtMillis = it.finishedAtMillis,
            week = it.week,
            session = it.session,
            completed = it.completed.toDbLong(),
            step = it.step,
            paceTenths = it.paceTenths,
            drillTimes = it.drillTimes,
            keepUp = it.keepUp,
            judgedCalls = it.judgedCalls,
            feel = it.feel
        )
    }
}
