package com.example.badmintonbuddy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * How the player is doing against their weekly goal: a number of days with a drill or a match, Monday to
 * Sunday. Unlike the daily streak, rest days don't break it.
 */
data class WeeklyGoal(
    val goalDays: Int,
    /** The days trained this week, 0 = Monday. */
    val trained: Set<Int>,
    /** Today, 0 = Monday. */
    val today: Int,
    /** Weeks in a row that met the goal. This week counts once it is met, and doesn't break the run until it ends. */
    val weeksInARow: Int
) {
    val isMet: Boolean get() = trained.size >= goalDays

    /** "2 of 3 days", then "Goal met: 4 days". */
    val text: String
        get() = if (isMet) "Goal met: ${counted(trained.size, "day")}" else "${trained.size} of ${counted(goalDays, "day")}"

    /** The whole row as one sentence for TalkBack, which can't see which circles are filled. */
    val spoken: String
        get() = buildString {
            append("Weekly goal: ${trained.size} of ${counted(goalDays, "day")} trained")
            if (trained.isNotEmpty()) append(", ${trained.sorted().joinToString { DAY_NAMES[it] }}")
            if (isMet) append(". Goal met")
        }

    companion object {
        val DAYS = 1..7
        const val DEFAULT_DAYS = 3
        internal val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

        /** Works it out from every day with a drill or match. Earlier weeks are held to today's goal. */
        fun of(activeDays: Set<Long>, goalDays: Int, todayEpochDay: Long): WeeklyGoal {
            val monday = LocalDays.mondayOf(todayEpochDay)
            val daysByWeek = activeDays.filter { it <= todayEpochDay }.groupingBy(LocalDays::mondayOf).eachCount()
            fun met(week: Long) = (daysByWeek[week] ?: 0) >= goalDays
            var week = if (met(monday)) monday else monday - 7
            var weeks = 0
            while (met(week)) { weeks++; week -= 7 }
            return WeeklyGoal(
                goalDays = goalDays,
                trained = (monday..todayEpochDay).filter { it in activeDays }.map { (it - monday).toInt() }.toSet(),
                today = (todayEpochDay - monday).toInt(),
                weeksInARow = weeks
            )
        }
    }
}

/** Monday to Sunday as circles, filled on the days trained and ringed today, with the count beside them. */
@Composable
internal fun WeeklyGoalRow(goal: WeeklyGoal) {
    val colors = MaterialTheme.colorScheme
    // Grows with the text, up to what seven of them leave room for on a small phone.
    val circle = (28.dp * LocalDensity.current.fontScale).coerceIn(28.dp, 36.dp)
    FlowRow(
        Modifier.padding(vertical = 2.dp).clearAndSetSemantics { contentDescription = goal.spoken },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WeeklyGoal.DAY_NAMES.forEachIndexed { day, name ->
                val trained = day in goal.trained
                Surface(
                    modifier = Modifier.size(circle),
                    shape = CircleShape,
                    color = if (trained) colors.primary else colors.surface,
                    contentColor = if (trained) colors.onPrimary else colors.onSurfaceVariant,
                    border = BorderStroke(
                        if (day == goal.today) 2.dp else 1.dp,
                        if (trained || day == goal.today) colors.primary else colors.outlineVariant
                    )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            name.take(1),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (day == goal.today) FontWeight.Bold else null
                        )
                    }
                }
            }
        }
        Text(goal.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
