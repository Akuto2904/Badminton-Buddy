# Code guide

Where things are and what to re-use, for anyone changing the app. What each feature does, and why, is in the [README](../README.md); tests and phone checks are in [TESTING_AND_DEMO.md](../TESTING_AND_DEMO.md).

Almost everything is in `shared/src/commonMain/kotlin/com/example/badmintonbuddy/`. Files ending in `.android.kt` or `.ios.kt` hold the platform halves of the `expect` declarations there.

## How a screen gets its data

```
SQLite ── DrillHistoryRepository ── rememberStored { … } ──┐
                                                           ├── screen
SettingsRepository (StateFlows) ── collectAsState() ───────┘
```

- **History, presets, patterns, bookmarks:** `val presets by rememberStored(emptyList()) { observeDrillPresets() }` (`StoredState.kt`). The screen redraws when the data changes. Pass whatever the query depends on as a key: `rememberStored(null, id) { matches.observe(id) }`.
- **Settings:** `val theme by SettingsRepository.themeMode.collectAsState()`.
- **A running drill:** `FootworkViewModel`, a thin layer over `DrillSessionController`, which owns the drill and outlives the screen.
- **Rules and maths** are plain functions with no UI (`ScoreRules`, `DrillTiming`, `ProgressStats`, `SmartWeights`, `FrameTiming`), so tests can call them directly. Put new logic in one of these, not in a composable.

## Re-use these

| Need | Use | File |
|---|---|---|
| Colours and text size | `AppTheme`, then `MaterialTheme.colorScheme` (never a fixed colour) | `Theme.kt` |
| Title of a tab's first screen | `TabTitle(title)` | `SharedUi.kt` |
| Tapping the tab again scrolls to the top | `ScrollToTopOnReselect(list)` | `AppTabs.kt` |
| Back button and title of a sub-screen | `ScreenHeader(title, onBack)` | `SharedUi.kt` |
| Small capitals label above a group | `SectionLabel("RECENT ACTIVITY")` | `SharedUi.kt` |
| Card with a heading, with or without an icon | `TitledCard(title, icon) { … }` | `SharedUi.kt` |
| Card title with a button beside it (under it at large text) | `CardHeader(title, detail) { … }` | `SharedUi.kt` |
| Card of facts, name on the left and value on the right | `FactsCard(title, facts, note)` | `SharedUi.kt` |
| Group that opens when tapped and shows its value while closed | `ExpandableCard(title, summary, icon) { … }` | `SharedUi.kt` |
| Rows that open something, together on one card | `RowsCard(rows) { LinkRow(…) }` | `SharedUi.kt` |
| Row that picks something, with less common actions behind "⋮" | `PickRow(…)` | `SharedUi.kt` |
| Removing a row with Undo | `rememberRemovals { … }`, `RemovedRow` | `SharedUi.kt` |
| Equal tiles, as at the top of Train | `TileGrid(listOf(TileItem(…)))` | `SharedUi.kt` |
| Figures that open the screen behind them | `FiguresCard(label, onOpen) { StatRow(…) }` | `SharedUi.kt` |
| Week against the goal, as seven circles | `WeeklyGoalRow(goal)` | `WeeklyGoal.kt` |
| Drop-down menu, or sheet from the bottom | `AppMenu`, `AppSheet` (plain Material ones lose the app's text size) | `SharedUi.kt` |
| Hint, caption or empty state | `MutedText(text)` | `SharedUi.kt` |
| Line of a bulleted list | `BulletText(text)` | `SharedUi.kt` |
| Figure over its caption | `StatColumn("42", "Sessions")` | `SharedUi.kt` |
| "›" on a row that opens something | `Chevron()` | `SharedUi.kt` |
| Label and switch as one touch target | `LabelledSwitch(…)`, or `Modifier.switchRow(…)` for your own layout | `SwitchRow.kt` |
| Number with −/+ buttons and a menu of common values | `ValueStepper(…)` | `Steppers.kt` |
| One choice out of two to four | `ChoiceRow(…)` (becomes chips where it doesn't fit) | `Steppers.kt` |
| One choice out of more | `ChoiceChips(…)` (ticks the choice; a plain `FilterChip` shows it by colour alone) | `Steppers.kt` |
| The court, seen from above | `CourtGrid { corner, modifier -> … }` | `FootworkCourtCards.kt` |
| Large buttons for the video tools | `ControlButton`, `ChoiceButton`, `ToggleRow` | `ClipReviewControls.kt` |
| Line and bar charts with a table for TalkBack | `TrendLineChart`, `CornerBarChart`, `ChartTable` | `ProgressCharts.kt` |
| Read a page aloud | `rememberReadAloudController`, `ReadAloudButton` | `ReadAloud.kt` |
| "1 match", "4 matches" | `counted(count, "match", "matches")` | `Formatting.kt` |
| "2:00" | `formatDuration(seconds)` | `Formatting.kt` |
| "2.4" from tenths, "1.2" from seconds | `formatTenths`, `formatIntervalSeconds` | `Formatting.kt` |
| "2.4 m/s", "240 ms" | `formatSpeed`, `formatReaction` | `MovementSpeed.kt`, `ReactionTime.kt` |
| Date and time in the phone's format | `formatDateTime(millis)` | `LocalDays.kt` |
| Local days, weeks and months | `LocalDays`, `UtcOffsetAt.device` | `LocalDays.kt` |
| Corner names as the player set them | `cornerNaming().name(corner)` | `DrillCueSettingsUi.kt` |
| Corners to and from stored text | `CourtDirection.encode`, `CourtDirection.decode` | `CourtDirection.kt` |

Two lookalikes are separate on purpose: `SessionMetrics.formatDuration` writes "1m 35s" for a finished drill, while `formatDuration` writes "1:35" for a timer.

## Where each area lives

| Area | Files |
|---|---|
| Start-up, and what Back does | `App.kt` |
| Where the player is: the tab, and the open sub-screens of each | `AppNavigator.kt` (the rules, with no UI), `NavigationState.kt` (holds and saves it, and keeps each screen's scroll position) |
| Tabs along the bottom or down the side | `AppTabs.kt` |
| Which screen each destination opens | `AppScreens.kt` |
| Tabs opened from a notification | `TabRequests` in `AppNavigator.kt`, `TabIntents.kt` (Android) |
| Today | `TodayScreen.kt`; its main button is chosen by `TodaysSession.kt`, and **Continue match** by `UnfinishedMatch.kt` |
| Training plans | Content and rules: `TrainingPlans.kt`, `PlanSchedule.kt`. Storage: `TrainingPlanRepository.kt`. The session: `PlanSession.kt`, `PlanSessionScreens.kt`. The plan page and set-up: `TrainingPlanScreen.kt`, `PlanSetUpScreen.kt`. Words: `PlanText.kt`. A session shown and counted as one workout: `PlanWorkouts.kt`, `PlanWorkoutScreen.kt` |
| Warm-up and cool-down | `WarmUpRoutines.kt`, `WarmUpScreen.kt`, `WarmUpViewModel.kt`; spoken cues in `RoutineCues.kt` |
| Learn | `LearnScreen.kt`, `TechniqueVideoScreen.kt`, `EquipmentScreen.kt`, `RulesScreen.kt` |
| You, Settings | `YouScreen.kt`, `SettingsScreen.kt` (stored by `SettingsRepository.kt`) |
| Footwork setup | `FootworkScreen.kt` puts the cards in order: `FootworkCourtCards.kt` (corners, or the pattern, on the court), `FootworkPaceAndGoalCards.kt`, `FootworkCueCards.kt` (calls, Smart, fake cues, random timing). The sheets that slide up: `FootworkPresets.kt`, `DrillPatternsUi.kt`, `DrillCueSettingsUi.kt` |
| Running drill and its summary | `FootworkFocusView.kt`, `FootworkSummary.kt`; the summary's one result is chosen by `DrillHeadline.kt` |
| Drill engine | `DrillSessionController.kt`, `DrillRules.kt`, `CueSource.kt`, `SmartCues.kt`, `DrillSounds.kt` |
| Speed and reactions | `MovementSensor.kt`, `MovementSpeed.kt`, `ReactionTime.kt` |
| Patterns and sharing drills | `DrillPatterns.kt`, `PatternBuilderScreen.kt`, `DrillShare.kt`, `DrillShareScreens.kt` |
| Training history and Progress | `TrainingHistoryScreen.kt`, `TrainingSessionDetailScreen.kt`, `SessionFigures.kt` (the cards it shares with the summary), `TrainingSessions.kt`, `ProgressScreen.kt`, `ProgressStats.kt`. Comparing speeds: `LikeForLike.kt` |
| Matches and voice scoring | `Scorekeeping.kt`, `ScorekeepingScreen.kt`, `FullScoreboard.kt` (sideways and full screen), `MatchHistory.kt`, `MatchHistoryScreen.kt`, `VoiceScoring.kt` |
| Form videos | `PracticeClips*.kt`, `ClipReview*.kt`, `ClipCompareScreen.kt`, `PairedPlayback.kt` |
| Backup | `AutoBackup.kt`, `BackupModels.kt`, `BackupRows.kt`, `BackupRestore.kt` |

## Common changes

**Add a sub-screen.** Give it a `…_DESTINATION` constant next to the screen, add a branch to `SubScreen` in `AppScreens.kt`, and open it with `navigation.open` and that constant, never the text. Start the screen with `ScreenHeader(title, onBack = close)`. Back, the tab it belongs to and its scroll position need nothing more: it opens in the tab it was tapped in.

**Switching to another tab** is `navigation.goTo(AppTab.MATCH)`. Use it when the player moves on to something else, such as starting a drill, not to show a page they will want to come back from.

**Keep what a screen was doing.** Use `rememberSaveable` for what the player opened or typed, and `rememberStored` for data. Both are still there when they return to the tab; plain `remember` isn't.

**Add a setting.** Add the key, flow and setter in `SettingsRepository.kt`. If it should survive a new phone, add it to `BackupSettings` too, with a default so older backups still load.

**Add a database column.**
1. Change the table in the `.sq` file and add the next numbered `.sqm` migration (the last is `12.sqm`), with a default for existing rows.
2. Add the field, with a default, to the `Backup…` class in `BackupModels.kt`, and to both functions for that table in `BackupRows.kt`. A field missed there is silently lost when a player changes phone.
3. Raise the backup format version, as the last few migrations did.
4. Add a host test that migrates the old schema (see `ReactionTimeHostTest`).

**Keep a screen short.** Show what people change every time, and put the rest behind an `ExpandableCard`, a sheet or a "More" menu that says what it is set to. Set each thing in one place: corners are only chosen on the court.

**Say it once to TalkBack.** A row with a full `contentDescription` of its own needs `clearAndSetSemantics`; with `semantics(mergeDescendants = true)` its text is read out again after it. Put `liveRegion` on the text that changes, not on the row around it, or the change isn't announced.

**Long lists.** Give each row its own `items` entry in a `LazyColumn`. One `item` that loops over everything builds every row at once. `TrainingHistoryScreen` shows how to keep the look of a single card.

## Comments

Every screen and shared function has a short `/** … */` saying what it is for. Inside functions, comment only what the code can't say: why a limit exists, or what goes wrong without it. Use the words the player sees in the app.
