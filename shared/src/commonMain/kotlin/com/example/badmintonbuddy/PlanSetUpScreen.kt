package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch

/** Setting up a plan before it starts; the plan's id follows. */
internal const val PLAN_SET_UP_PREFIX = "Plan set-up/"
internal const val PLAN_SCHEDULE_DESTINATION = "Plan days and reminder"

internal fun planSetUpDestination(plan: TrainingPlan) = PLAN_SET_UP_PREFIX + plan.id

private val DEFAULT_DAYS = setOf(0, 2, 4)
private const val DEFAULT_REMINDER = 18 * 60
/** The latest reminder: a quarter to midnight. */
private const val LAST_REMINDER = 23 * 60 + 45

/** How the weekly goal and the daily reminder can be brought in line with a plan. Null parts already are, or don't clash. */
internal data class PlanFit(
    /** The weekly goal, when the plan has another number of days. */
    val goalNow: Int?,
    /** Offer to turn the daily reminder off: with the plan's own there would be two on a training day. */
    val dailyReminder: Boolean
) {
    companion object {
        fun of(planDays: Int, goalDays: Int, planReminder: Boolean, dailyReminder: Boolean) = PlanFit(
            goalNow = goalDays.takeIf { it != planDays && planDays in PlanRules.DAYS },
            dailyReminder = planReminder && dailyReminder
        )
    }
}

/** Choosing the days and the reminder of a new plan, with what a week of it holds. */
@Composable
internal fun PlanSetUpScreen(planId: String, onBack: () -> Unit, onStarted: () -> Unit) {
    val plan = TrainingPlans.byId(planId)
    if (plan == null) {
        LaunchedEffect(planId) { onBack() }
        return
    }
    val active by rememberStored<PlanEnrollment?>(null) { plans.observeActive() }
    ScheduleScreen(
        title = plan.title,
        days = DEFAULT_DAYS,
        reminder = DEFAULT_REMINDER,
        button = "Start plan",
        isNew = true,
        onBack = onBack,
        save = { plans, days, reminder -> plans.start(plan, days, reminder) },
        onSaved = onStarted
    ) { days ->
        item {
            TitledCard("Your week", spacing = 8.dp) {
                val sessions = plan.sessions(0, days.coerceIn(PlanRules.DAYS))
                sessions.forEachIndexed { index, session -> Text("${index + 1}. ${session.title}", style = MaterialTheme.typography.bodyLarge) }
                MutedText("For ${plan.weeks.size} weeks. Sessions get harder only when you handle them well.")
            }
        }
        active?.let { item { MutedText("This takes the place of ${it.plan.title}. Drills you've done stay in your history.") } }
    }
}

/** Changing the days and the reminder of the active plan. */
@Composable
internal fun PlanScheduleScreen(onBack: () -> Unit) {
    // Null until loaded; an empty list without an active plan.
    val loaded by rememberStored<List<PlanEnrollment>?>(null, whenClosed = emptyList()) { plans.observeAll() }
    val all = loaded ?: return
    val plan = all.firstOrNull { it.status == PlanStatus.ACTIVE }
    if (plan == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    ScheduleScreen(
        title = "Days and reminder",
        days = plan.weekdays,
        reminder = plan.reminderMinute,
        button = "Save",
        isNew = false,
        onBack = onBack,
        save = { plans, days, reminder -> plans.setSchedule(plan.id, days, reminder) },
        onSaved = onBack
    ) { days ->
        if (days < plan.days) item {
            MutedText("With fewer days, each week keeps its most important sessions and leaves out the last ones.")
        }
    }
}

@Composable
private fun ScheduleScreen(
    title: String,
    days: Set<Int>,
    reminder: Int?,
    button: String,
    /** A new plan suggests the changes to the weekly goal and daily reminder; an old one leaves them off. */
    isNew: Boolean,
    onBack: () -> Unit,
    save: suspend (TrainingPlanRepository, Set<Int>, Int?) -> Unit,
    onSaved: () -> Unit,
    /** Shown under the choices; gets the number of days picked. */
    below: LazyListScope.(days: Int) -> Unit
) {
    // Saved as text, which Android can keep.
    var dayText by rememberSaveable { mutableStateOf(PlanSchedule.encodeWeekdays(days)) }
    val picked = PlanSchedule.decodeWeekdays(dayText)
    var reminderOn by rememberSaveable { mutableStateOf(reminder != null) }
    var minute by rememberSaveable { mutableStateOf(reminder ?: DEFAULT_REMINDER) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ready = picked.size in PlanRules.DAYS
    val goal by SettingsRepository.weeklyGoalDays.collectAsState()
    val dailyReminder by SettingsRepository.remindersEnabled.collectAsState()
    val fit = PlanFit.of(picked.size, goal, reminderOn, dailyReminder)
    // Null until the player decides. A goal above the plan's days was set for more than this plan, so it isn't lowered unasked.
    var goalAnswer by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val matchGoal = goalAnswer ?: (goal < picked.size && (isNew || picked.size != days.size))
    var reminderAnswer by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val oneReminder = reminderAnswer ?: isNew

    Scaffold(
        bottomBar = {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Here rather than in the list, where it could be scrolled past.
                if (isNew) MutedText(SAFETY_NOTE, style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        saving = true
                        scope.launch {
                            val done = planChange { save(it, picked, minute.takeIf { reminderOn }) }
                            saving = false
                            failed = !done
                            if (done) {
                                if (fit.goalNow != null && matchGoal) SettingsRepository.setWeeklyGoalDays(picked.size)
                                if (fit.dailyReminder && oneReminder) SettingsRepository.setRemindersEnabled(false)
                                if (reminderOn) NotificationPermissionHelper.requestPermissionIfNeeded()
                                onSaved()
                            }
                        }
                    },
                    enabled = ready && !saving,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                    shape = RoundedCornerShape(16.dp),
                    // Says what is missing, so it has to stay readable.
                    colors = ButtonDefaults.buttonColors(disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) { Text(if (ready) button else "Pick 2 to 4 days first", style = MaterialTheme.typography.titleMedium) }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ScreenHeader(title, onBack) }
            if (failed) item { WarningText("That couldn't be saved. Try again.") }
            item {
                TitledCard("Which days?", spacing = 8.dp) {
                    WeekdayChips(picked) { dayText = PlanSchedule.encodeWeekdays(it) }
                    MutedText(if (picked.size == PlanRules.DAYS.last) "That's the most: take one off to swap a day." else "Pick 2 to 4. A rest day between sessions helps.")
                }
            }
            item {
                TitledCard("Reminder", spacing = 8.dp) {
                    LabelledSwitch("Remind me on these days", "Skipped once that day's session is done", reminderOn) { reminderOn = it }
                    if (reminderOn) {
                        ValueStepper(
                            label = "Time",
                            value = minute,
                            range = 0..LAST_REMINDER,
                            step = 15,
                            common = (6..22).map { it * 60 },
                            text = ::timeOfDayText,
                            onChange = { minute = it }
                        )
                        PlanNotificationHint()
                    }
                }
            }
            if (fit.goalNow != null || fit.dailyReminder) item {
                TitledCard("One goal, one reminder", spacing = 8.dp) {
                    if (fit.goalNow != null) LabelledSwitch(
                        "Set my weekly goal to ${counted(picked.size, "day")}", "It's ${counted(fit.goalNow, "day")} now", matchGoal
                    ) { goalAnswer = it }
                    if (fit.dailyReminder) LabelledSwitch(
                        "Turn off the daily reminder", "Otherwise you get two on training days", oneReminder
                    ) { reminderAnswer = it }
                }
            }
            below(picked.size)
        }
    }
}

/** Monday to Sunday as chips; once the most days are picked, the others can't be. */
@Composable
private fun WeekdayChips(picked: Set<Int>, onChange: (Set<Int>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WeeklyGoal.DAY_NAMES.forEachIndexed { day, name ->
            val selected = day in picked
            FilterChip(
                selected = selected,
                enabled = selected || picked.size < PlanRules.DAYS.last,
                onClick = { onChange(if (selected) picked - day else picked + day) },
                label = { Text(name.take(3), Modifier.semantics { contentDescription = name }) },
                leadingIcon = if (selected) { { Icon(Icons.Default.Check, contentDescription = null) } } else null
            )
        }
    }
}

/** Reminders can't show while the phone blocks the app's notifications. */
@Composable
internal fun PlanNotificationHint() {
    var allowed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        allowed = NotificationPermissionHelper.isAllowed()
        onPauseOrDispose { }
    }
    if (!allowed) Column {
        MutedText("Notifications are off for this app, so the reminder can't show.")
        TextButton(onClick = NotificationPermissionHelper::requestPermissionIfNeeded) { Text("Allow notifications") }
    }
}
