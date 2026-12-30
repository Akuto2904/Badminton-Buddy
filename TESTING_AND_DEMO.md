# Testing and demo log

## Automated checks

| Check | Result |
|---|---|
| `:shared:testAndroidHostTest` (as CI runs it) | Passed: 623 test functions (556 common + 67 Android host), 0 failures. The six improvements around the plans added `PlanWorkoutsTest` (6), `RoutineCuesTest` (5), four `ProgressStatsTest` cases, and one case each in `DrillHeadlineTest`, `SmartCuesTest`, `HistoryCsvTest` and `TrainingPlanHostTest`. Before that, 604. Training plans added `TrainingPlansTest`, `PlanTextTest`, `TrainingPlanHostTest`, `PlanSessionHostTest`, and cases in `DrillSessionControllerTest` and `TodaysSessionTest`. Before that, 558. The five tabs added `AppNavigatorTest` (19) and `UnfinishedMatchTest` (4); the three Back cases in `PracticeClipRulesTest`, `TrainingSessionsTest` and `MatchHistoryTest` moved into the first. Before that, 538. The new layouts added `FootworkSetupTest` (7), four `FormattingTest` cases, and one case each in `ProgressStatsTest`, `RecentActivityTest` and `ScoringFormatTest`. Before that, 483. Sharing the date, number and corner formatting added `FormattingTest` (4) and removed one `PracticeClipRulesTest` case it replaces. Before that, 480. Listing every drilled direction added one `TrainingSessionsTest` case. Before that, 479. Smart mode going by average speed, and learning during a drill, added two `SmartCuesTest` cases, one `MovementSpeedTest` case and one `DrillSessionControllerTest` case. Before that, 475. Leftover speed no longer going to the next corner added two `MovementSpeedTest` cases. Before that, 473. Reaction times and Smart mode added 29: `ReactionTimeTest` (13), `SmartCuesTest` (5), `ReactionTimeHostTest` (3), five `DrillSessionControllerTest` cases, two `ProgressStatsTest` cases and one `ShareCardsTest` case. Before that, 444. The "Welcome back" fix added 3 to `AutoBackupHostTest` (now 12): a new user is never told data was restored, a restore is reported once per install, and a backup that couldn't be read still comes back after an update. Video review added 52: `FrameTimingTest` (14), `ClipSyncTest` (16), `ClipReviewTest` (18) and `ClipEncryptionHostTest` (4). Before that, 389. Health Connect and result cards added 28: `HealthWorkoutsTest` (8), `HealthSyncTest` (8), `ShareCardsTest` (7) and `HealthConnectHostTest` (5). Before that, 361. Drill patterns and sharing added 33: `CueSourceTest` (5), `ShotTypeTest` (4), `DrillPatternsTest` (6), `DrillShareCodeTest` (8), `DrillPatternHostTest` (6) and more cases in existing classes. Before that, 328. Spoken calls and pocket mode added 36: `DrillTimingTest` (10), `DrillSessionControllerTest` (17), `WavClipTest` (7) and two `SettingsStoreTest` cases. Before that, 292. The 3×15 scoring work added 32: `ScoringFormatTest` (18), `MatchEditTest` (5), three `SettingsStoreTest` cases, two `VoiceScoringTest` cases and `MatchEditHostTest` (4). |
| `:shared:allTests` | Passed earlier: 260 test functions run on the Android host (234 common + 26 Android host), 0 failures. The text-size slider changes added two `SettingsStoreTest` cases, and the Footwork preset summary added `DrillPresetSummaryTest` (3). The Progress screen added 30: `ProgressStatsTest` (21), `FocusDrillTest` (5), one `SettingsStoreTest` case and `ProgressDataHostTest` (3). Before that: 225 (202 common + 23 Android host). Automatic backup added 16: snapshot format checks (7, common) and host database/file tests (9: round trip, settings, never over existing data, empty snapshot, corrupt/partial/newer skipped and kept, mid-import rollback, atomic write, throttle, change observer). Backup & restore had added 35 before that |
| `:androidApp:lintDebug` | Passed, no findings for `backup_rules.xml` or `data_extraction_rules.xml` |
| `:androidApp:assembleDebug` | Passed |
| `:androidApp:assembleRelease` (R8) | Passed, 2.8 MB (2.2 MB before video review and Media3) |
| iOS source compilation through `:shared:allTests` | Passed: `compileKotlinIosSimulatorArm64` and `compileTestKotlinIosSimulatorArm64` compile `commonMain`/`iosMain` and the common tests for iOS. Executing them (`iosSimulatorArm64Test`) needs macOS, so on the Windows build host it is skipped; runtime execution was tested on Android |
| Emulator deployment | Passed on `emulator-5556` (before the Warm-Up, Form Videos and Equipment-tier changes) |
| Landscape inspection | Passed for the scrollable welcome screen; device orientation was restored afterward |

`commonTest` runs on the Android host, and also on the iOS simulator when built on macOS:

| Test file | Tests | Covers |
|---|---|---|
| `SharedCommonTest` | 9 | Rep-limit boundaries, non-rep goals, set/rest transitions, movement and fake-cue variance clamping, YouTube HTML entity decoding, accelerometer pulse detection (still phone ignored, bursts debounced) |
| `TrainingPlansTest` | 22 | Every plan, step and number of days makes valid drills within 30 minutes; the pace and step rules; a player who stays the same keeps their pace; choosing days, repeating a week; missed days, UK clock changes and reminder times; the finished-plan summary |
| `PlanWorkoutsTest` | 6 | A plan session with its drills as one entry in the history, one workout in the week's count, one share card and one Health Connect workout once it is over; deleted drills leave the rest of it; what a new plan offers for the weekly goal and the daily reminder |
| `RoutineCuesTest` | 5 | The warm-up can be followed by ear: names, the last 3 seconds and the end; quiet while paused and with sound off; beeps and ticks without a voice |
| `PlanTextTest` | 3 | What the summary, the plan page and a finished plan say |
| `AppNavigatorTest` | 19 | Switching tabs keeps each tab's open screens; tapping the tab on show goes to its first screen; Back goes up within a tab, then to Today, then leaves the app; a page opened from another tab goes back there; double taps do nothing; notifications open the right tab, and a drill on screen comes first; everything is restored after Android closes the app, and a damaged or unknown saved place is ignored; where the tabs move to the side |
| `UnfinishedMatchTest` | 4 | Today's **Continue match**: the match on the scoreboard first, else the newest saved one if it is unfinished and at most 7 days old |
| `RecentActivityTest` | 3 | Drills and matches merged newest-first (empty matches skipped, limit respected); a match row leads with the result, and a drill row leaves out what wasn't recorded |
| `MatchHistoryTest` | 9 | Custom target clamping/parsing, deuce and cap with a custom target, continuing a completed match for one more game, level series and repeated continuation, no-op on unfinished matches, restoring saved and interrupted matches, game-score encoding, head-to-head grouping (side order, case, doubles partner order, level and in-progress counts) |
| `TrainingSessionsTest` | 10 | Moves-per-minute edge cases (zero movement, zero/short duration, no sensor), rate and duration formatting, per-direction speed encode/decode (tolerates bad data, drops zero rows), detailed and legacy row mapping, no-sensor sessions, a stored 0/below-threshold/NaN average shows as no average, every drilled direction listed even without movement |
| `ScoringFormatTest` | 19 | The closed Match settings card sums up the setup; formats derived from settings and presets; caps (15 → 21, 21 → 30) and interval points (8, 11, ceil(target / 2)); stored-settings round trip; game winners at 14–14 then 16–14 and 20–20 then 21–20 (3×15) and 29–29 then 30–29 (3×21); interval at 8 (3×15) and 11 (3×21) once per game; the mid-game change of ends only in the deciding game, including best-of-one; end of game raises change ends + 2-minute break, end of match raises match over; the court diagram's ends follow each change and Undo; Undo and point removal across the interval point (re-armed, same moment never prompts twice); a game-winning point undone drops the break; prompts setting off; announcement text; the scoreboard starts on and reports the chosen format |
| `MatchEditTest` | 5 | Valid and invalid final scores for 3×15, 3×21 and Custom (unfinished, past the cap, would have ended earlier, no winner, negative); numbered problems and game count; corrected games recompute the winner and head-to-head, and a corrected name moves the match to the right pairing |
| `ScorekeepingTest` | 14 | Point increment/decrement (never below zero), game win at target with 2-point lead, deuce and 30-point cap, first-to-target mode, best-of-3/best-of-1 match end, score locked after match, serve side parity, reset game, caps per target, singles even/odd service court, doubles serving-side swap, doubles service-over positions, new-game line-up reset and manual overrides, player name defaults and custom names |
| `MovementSpeedTest` | 15 | A phone shaken for some corners only gives no figures for the others; speed from integrated acceleration, zero-reset when still, sensor gaps skipped and clamped at the 20 m/s cap, a 12 m/s move no longer clamped at the old 8 m/s, gravity removal, peaks credited to cued directions (fakes ignored), slow moves excluded, zero/below-threshold windows don't change the average, an all-zero session has no average, speed formatting |
| `WarmUpRoutinesTest` | 6 | Both routines complete (timer, cues, focus), unique exercise IDs, countdown stops at zero, pause/resume, auto-advance to next exercise, time formatting |
| `PracticeClipRulesTest` | 5 | Title/tag cleaning, newest-first ordering, encrypted chunk-size maths (with and without the wrapped-key header), per-chunk position/final-chunk binding |
| `TechniqueGuidesTest` | 2 | Every Technique category has a bundled offline guide with a summary, steps and common mistakes; lookup ignores case/whitespace and rejects unknown categories |
| `TutorialLoadPolicyTest` | 5 | With no API key, a failed fetch or an empty result and nothing cached, no videos are served (no bundled fallback list) and the internet-required notice is shown; cached videos are still listed with a "saved tutorials" notice; every category has a written guide for the no-video state; the Home Quick Start drill is a simple one-set, all-corner rep drill with no fake cues or variance |
| `EquipmentAdviceTest` | 12 | Budget labels match saved values (with fallback), chosen budget listed first, every tier has picks or a note at every level, advice scoped to one skill level, grips apply to all budgets, bookmark ID format unchanged, focused view shows only the selected tier and never mixes levels or categories, Shoes and Shuttles are selectable categories with a distinct pick for every tier and skill level, shoe/shuttle guidance covers the essentials (non-marking soles, ankle support, durable nylon for beginners) |
| `ReadAloudTest` | 7 | Read Aloud/Stop Reading toggle, finished and stale callbacks, release stops and shuts down once and blocks further speech, unsupported devices and blank text never speak, text cleaned for speech (ranges, bullets, tied scores), long text split into engine-sized chunks without losing words, spoken text matches what each screen shows |
| `ProgressStatsTest` | 28 | Today's "This week" counts the same Monday-to-Sunday week as Progress; local calendar maths (civil dates, Monday weeks, "3 Nov" labels); weekly buckets split at Sunday/Monday midnight; sessions bucketed by their own UTC offset across the UK October and March clock changes; range lengths and load start; zero, null, sensor-off and legacy speeds excluded, and empty weeks left as gaps; weekly mean and best top speed; moves per minute only from sessions that have it; one speed trend for each mix of corners; weakest-corner thresholds (left against right at the same depth, 5 moves over 3 drills for both, a gap of 5% or more), move-weighted averages, ties and all-equal, and reaction times not affecting it; streaks across local midnight, a missed day resetting the current streak, the longest kept, yesterday still counting; this-week and range totals; headline only when both periods have 3 qualifying drills, over the corners both share, with "up", "down" and "steady" wording; finding the player's side from the profile name (case, spacing, doubles, both sides, blank); monthly win rate counting only identifiable decided matches; per-opponent records from 3 matches, from the player's point of view in both head-to-head orientations; TalkBack trend summary |
| `DrillHeadlineTest` | 13 | The one result a drill summary leads with: a first drill, the fastest average yet or this month (with enough earlier drills to the same corners to beat and at least 10 moves), the most reps, the weekly goal, a longer streak, or what there is to beat; reaction time never decides it |
| `WeeklyGoalTest` | 5 | Days trained since Monday, the wording on screen and for TalkBack, more days than the goal, and weeks in a row: the current week counts once met and never breaks the run early; earlier weeks are held to today's goal |
| `TodaysSessionTest` | 6 | Today's main button: the next session of an active training plan, with its day; without one, Quick start for new players, the weakest corner of the last 4 weeks at the last drill's pace, a match after two weeks without one, and taking turns by day when both apply |
| `DrillTimingTest` | 10 | Split-step lead limits and shrinking on short gaps, the 350 ms minimum between cues, fake-cue timing, whether a call fits the pace and the fastest pace that does |
| `ReactionTimeTest` | 13 | Finding the start of a move in synthetic samples: clean reactions, anticipation, no movement, short spikes, gaps, a player still moving, late samples, cut-short cues; fooled by fakes; medians per corner and across sessions; the stored form |
| `SmartCuesTest` | 8 | Shares follow average speeds, each corner against the one opposite, within half to twice even; plays exactly like random without enough data; 10,000 seeded picks match the shares with no repeats; random drills only |
| `DrillSessionControllerTest` | 46 | Training plan drills played as one run; the drill engine on a virtual clock with fake sounds, sensor and background service: cues, rests, sets, pause and resume, ending, announcements, group mode and release of resources; reaction times measured and saved, and left out with Bluetooth sound or in group mode; Smart mode, including corners the player moves to slowly or not at all; the countdown before the first call and after a pause; drills ended early kept or, with no reps, dropped; the summary, going again and Back; the notification's text and progress |
| `CueSourceTest` | 5 | Random cues give the original picks for the same seed; pattern cues play in order and loop; the focus corner is favoured; fakes are for random drills only |
| `ShotTypeTest` | 5 | Shots offered for each corner; forehand and backhand labels for right- and left-handers; spoken phrases |
| `DrillPatternsTest` | 6 | The built-in patterns, step and name limits, stored steps, unique names and builder edits |
| `DrillShareCodeTest` | 8 | Share codes round-trip; wrong versions, oversized text, garbage and out-of-range values are refused with a message |
| `WavClipTest` | 7 | WAV length, silence trimming and the generated tick |
| `HealthWorkoutsTest` | 8 | Drill and match mapping for Health Connect: observed and estimated start times, a zone offset for each end of a workout (including a clock change in the middle), end always after start, unfinished matches skipped, no names, stable IDs, a game added much later becomes its own workout, a recorded time outranks an estimate |
| `HealthSyncTest` | 8 | With a fake Health Connect: off by default, only new workouts after turning it on, a retry after a lost answer makes no duplicates, deleting from the app deletes the records (retried, and with the switch off), a reopened match keeps its record, the 30-day backfill, and Reset |
| `ShareCardsTest` | 8 | Card text for drills and matches, singles and doubles, with and without names; unmeasured figures left out; level series; the streak on the day of the workout |
| `FocusDrillTest` | 5 | The focus corner gets 40% ± 5% of 10,000 picks (three seeds) and the other five about 12% each; never an immediate repeat, with or without a focus (two corners alternate, which caps the focus at 50%); a null focus gives exactly the original pick sequence for the same seed; a focus outside the selected corners is ignored; defaults and Quick Start have no focus |
| `FootworkSetupTest` | 7 | −/+ go to the next multiple and stay in range, also from a value between two steps; the line above the court names a quick pick or counts the corners, and follows the corner labels; a pattern numbers each corner by its steps; the drill length on the start button is every rep plus the rests between sets; the Calls row says what is on |
| `FormattingTest` | 8 | Tenths keep their sign and never read "-0.0"; dates across leap years, and "Today", "Yesterday", "3 Nov" or "31 Dec 2025"; "1 match" but "12 matches"; the one-line summaries of saved items and display settings; corners survive being stored |
| `DrillPresetSummaryTest` | 3 | Pace values round to one decimal rather than truncating (0.79999995 shows as 0.8); saved setups are summarised in plain words for rep, time and endless goals ("20 reps × 2 sets • 1.5 s between calls • 2 corners: Front-Left, Back-Right"); unknown stored goal or direction names are skipped, not shown raw |
| `SettingsStoreTest` | 23 | New installs start on 3×15 without the tip; an upgraded phone keeps 3×21 and sees the tip until dismissed; the last-used format and the prompts setting persist and Reset returns to 3×15; fresh-install defaults need onboarding, settings persist across restarts, a text-size preview applies live but is only saved when the drag ends, slider stops are 0.2× apart and include 1.0× (later launches skip onboarding), the player name is optional, the reminder schedule follows the toggle, Reset clears everything and returns to onboarding; upgrades keep one profile's settings: a single old account, an onboarded one when there were several, the earlier no-accounts build's profile, or device-wide settings from before accounts (including old key names); the Progress range persists, travels in backups, is left alone by older backups and falls back to 12 weeks if unreadable; dark mode as System, Light or Dark, with older backups; spoken calls for new players only; the countdown and marked fakes; the weekly goal |
| `PracticeClipUploadTest` | 7 | Upload title from file name (extension, path and whitespace removed, fallback), 500 MB limit, empty and unknown sizes, low-storage refusal, encrypted size maths, Recorded/Uploaded labels (old index entries default to Recorded), edits keep the source |
| `VoiceScoreCommandsTest` | 16 | Every add/remove/undo/switch-server/score/stop phrase in singles and doubles, custom and multi-word names, either doubles partner, default "Player 1"/"P1" labels, names that look like filler words, near-miss names within the edit distance (and too-far ones), command words never fuzzy-matched as names, ambiguous and empty input (no side, both sides, name on both teams, near miss to both), first parsable alternative wins |
| `VoiceScoringTest` | 33 | "Interval" is spoken in the same utterance as the confirmation (inside the ignore window, so the app never scores from it) and not repeated by the screen; a tapped prompt is spoken only with voice scoring and spoken confirmations on, through the confirmation path; voice commands match taps exactly through deuce, the 30-point cap and doubles rotation; game and match wins announced; point commands ignored after the match; remove and undo; switch server and read score; the spoken confirmation keeps the microphone open, and results while speaking or within the 1.5 s grace period are dropped while later ones are applied; speech setting; unparsed speech changes nothing and shows what was heard, empty segments show nothing; second alternative used; single-command mode; stop listening; a finished game or match keeps listening (point commands refused, "undo" and "what's the score" work, next match scores); switching on over a finished match; background stops and foreground resumes; a spoken confirmation is cut off by backgrounding; the switch survives leaving and returning; a revoked permission on return switches off; listener give-up message; unavailable device; release ignores late callbacks; retry policy (silence restarts, transient errors recover forever with a capped backoff, a single command gives up, network failures stop, hopeless errors stop at once); Android error-code mapping; help phrases use current names and all parse |
| `FrameTimingTest` | 14 | Stepping visits every frame both ways at common frame rates, is right across a gap in the recording, counts quick taps and stops at both ends; saved timestamps reopen on the same frame; seeking to the end shows the last frame; impossible frame rates fall back to 30; the four speeds; fine-scrub distances; A–B loop rules; when dropped frames count as struggling; times and frame numbers |
| `ClipSyncTest` | 16 | Sync offsets and the stretch both clips share, including sync points at the very start or end; clips stay within a frame when one runs 2% fast, at every speed; both wait for each other at the start and after a stall; repeated stalls are reported and occasional ones are not; pausing and stepping keep both on the same moment; repeat; a failed or paused player stops the comparison; one-after-the-other playback |
| `ClipReviewTest` | 18 | Every tool and colour survives saving; the stored format is versioned and stable; newer or damaged reviews are locked rather than lost and never hide the clip list; exports carry reviews; drawings belong to their frame; undo and clear; notes; the shape limit; angles allow for the video's shape; long strokes are thinned; accidental taps draw nothing; every colour stands out from its black edge |
| `PracticeClipIndexTest` | 3 | Edits change only a clip's title and tag, an index from a build with accounts lists every clip (and drops the old owner field when rewritten), an unreadable index decodes as empty |

`ProgressDataHostTest` (3 tests, `androidHostTest`) checks the Progress date-range loader against real SQLite:
- only rows from the start time are loaded, while every drill and match time is still returned for streaks;
- the latest pace is returned, and an empty database loads cleanly;
- `EXPLAIN QUERY PLAN` uses the `DrillHistory_owner` and `MatchRecord_owner` indexes.

The 10 SQLDelight repository tests run in `androidHostTest` with JDBC's in-memory driver. They:
- save a match after its first game, update the same record as it finishes, continue it with an extra game, remove it when undone to zero games, and re-create it if deleted;
- insert, read, aggregate and clear drill history;
- save a detailed session with movement metrics and read it back as a session detail;
- save a no-sensor session without speed figures;
- upgrade a version-8 database whose rows belong to two accounts, pre-account rows (`''`) and the earlier no-accounts build (`'local'`): after `8.sqm` every drill, match, preset, bookmark and cached tutorial is visible, duplicate bookmarks are merged, the newest tutorial cache per category is kept, and the upgraded rows can still be edited;
- round-trip bookmarks, presets and the tutorial cache, and erase every table for "Reset all app data";
- rebuild the old device-wide bookmarks table (`6.sqm`) and keep its bookmark and preset visible;
- migrate a real version-3 table to the current schema, confirming old sessions survive as summary-only rows and the match history table is created. JDBC is a JVM driver, so those database tests cannot run from the multiplatform `commonTest` source set. There are no iOS-only tests (the template's placeholder test was removed).

`DrillPatternHostTest` (6 tests, `androidHostTest`) checks drill patterns against real SQLite: a schema-10 database migrates with `10.sqm` and keeps its data, and patterns are saved, imported, backed up, restored and reset.

`ReactionTimeHostTest` (3 tests, `androidHostTest`) checks reaction times against real SQLite: a schema-11 database migrates with `11.sqm` and keeps its drills with no reaction time, Smart mode reads the latest 10 drills that have speeds, and reaction times survive a backup and restore (a format-4 snapshot still imports).

`MatchEditHostTest` (4 tests, `androidHostTest`) checks editing saved matches against real SQLite:
- a schema-9 `MatchRecord` (no `editedAtMillis`) migrates with `9.sqm`, keeps its games and shows as not edited, and can then be corrected;
- invalid corrections (past the cap, unfinished, a game removed) are refused and change nothing; a valid one recomputes the winner and game counts, keeps the play time, updates names, and head-to-head and the Progress loader read the corrected row;
- in-progress matches can't be edited;
- the edit time travels in the automatic-backup snapshot (now format 5) and survives a restore, and a format-1 snapshot without the field still imports.

`TrainingPlanHostTest` (12 tests, `androidHostTest`) checks training plans against real SQLite: the upgrade from schema 12, one active plan at a time, moving on, answers applied once, repeating, restarting, changed days, the links to drill history after a backup is restored, and a plan session counted and deleted as one workout.

`PlanSessionHostTest` (4 tests, `androidHostTest`) plays whole plan sessions on the real drill engine: warm-up to summary, ending early, leaving before the first call, and the reminder.

`HealthConnectHostTest` (5 tests, `androidHostTest`) checks the real `ExerciseSessionRecord` (exercise type, title, times, offsets, ID, version), that the only permission is write exercise, and that the scoreboard reports when a match was played, not when it was saved. It also deletes one drill from real SQLite and checks that only that drill and its Health Connect record go. Writing to Health Connect itself needs a phone.

The older migration tests now migrate to version 9 only, since `Schema.create` already includes `9.sqm`'s column.

`ClipEncryptionHostTest` (4 tests, `androidHostTest`) checks clip encryption with a software key in place of the Keystore one:
- the clip index round-trips with drawings and notes, and none of the text appears in the encrypted bytes;
- a changed or cut-short index is refused;
- `EncryptedClipReader` returns the right bytes for reads that start anywhere, cross chunks or reach the end;
- a tampered or shortened clip fails instead of playing.

Not covered by automated tests: the Keystore itself, camera capture, the Photo Picker upload, video playback and decoding, the share sheet, and live speech recognition and the microphone permission (the parser, command handling and retry policy are unit-tested with fakes). These need a real device and are in the manual checklist below.

## Manual device checks for the demo

Before testing on device, check the latest CI run is green.

These checks are a checklist for the presentation device; they have not all been run.

**Startup, upgrade and app data**
- [ ] Fresh install: the first launch asks for a name (optional; Continue works with it blank) and skill level, then opens Today. Close and reopen the app: it opens Today directly. Back on Today exits the app.
- [ ] Then tap **Quick start drill**: the corners are called by name. Install over an older build that was on Beep: it still beeps.
- [ ] Install over an older build that had accounts (with some drills, matches, presets, bookmarks, form videos and settings): the app opens Today without any sign-in, and the history, matches, presets, bookmarks, form videos, name, skill level and display settings are all still there.
- [ ] Settings → Reset all app data → Cancel: nothing changes. Reset again and confirm: the app returns to onboarding, and afterwards Training History, Match History, Saved items and Form Videos are empty and the settings are back to their defaults.
- [ ] You and Settings show no sign-in, Sign out, password, biometric or account labels.

**Drills and sensors**
- [ ] Rotate while a drill is active. Confirm the active target, court map, start/stop control, and scroll area remain reachable; check that no content sits behind the system bars.
- [ ] Do a fast lunge or sprint during a drill: the top speed can now read above 8 m/s (the cap is 20 m/s).
- [ ] Run a drill and stand still for a few cues in the middle: the completion average matches the moves you made and isn't pulled down by the still cues. A drill where you never move shows no average or top speed (not 0.0 m/s) in the summary, Training History and Recent activity.
- [ ] Run a drill on a phone and move: the pulse dot and move count update, and "Speed now (est.)" rises during each lunge and drops back to 0.0 when you stand still. During rest the speed readout is hidden.
- [ ] Finish a rep-goal drill: its summary opens one interval after the final cue (so the last move is measured). One result leads, such as "Fastest average this month", with reps, active time, average and top speed under it. "By direction" lists each direction used, with moves, average and top speed; a direction you didn't move for shows 0 moves and 0.0 m/s. With fake cues on, totals only count true cues.
- [ ] On the summary, tap around the page: nothing closes it. **Go again** starts the same drill with its countdown. **Done** and Back both return to setup, and the share icon opens the result card. Finish a drill with the app in the background and reopen it: the summary is there.
- [ ] On an emulator or device without an accelerometer, confirm the drill runs normally and the summary has no speeds and no "By direction" card.
- [ ] Turn audio cues off and verify a drill remains visual and haptic without audio.
- [ ] Finish a drill, restart the app, and confirm progress remains in Training History.
- [ ] End a 3-set drill during its second set, and an **Endless** drill after a minute: both show the summary and are in Training History, with the reps done. The first one's details say "ended early". A drill ended during its countdown isn't saved. Repeat with End on the notification, and by swiping the app away.
- [ ] In Training History, tap a session: the detail screen shows date/time, mode and goal, active time (excluding rest and pauses), corners, fake cues, movements, moves per minute, and average/top speed with the per-direction table. Back returns to Training History. A session saved before this update shows "Not recorded" for the new fields. Install over an older build to confirm the database upgrades without losing history.

**Saved items and reminders**
- [ ] Save a drill setup and technique/equipment favourites, restart, then load them from You → Saved items. Remove one from its "⋮" menu and tap **Undo**: it stays. Remove it again and press Back: it is gone when you return.
- [ ] Enable daily reminders, grant notifications if asked, and confirm a reminder notification is delivered each day. Also test the denied-permission path. The Settings text must not mention a specific time of day.

**Technique videos (API)**
- [ ] Fetch each Technique category once while online, then disable networking and reopen it. Confirm the cached tutorial list still appears and the UI labels the cached state. Videos stream from YouTube, so offline they show "You're offline" with Retry instead of a blank player, cards say "Needs internet to play", and the written guide opens expanded. Reconnect and confirm the list refreshes and videos play.
- [ ] Without a `YOUTUBE_API_KEY` (or offline) and with no cached results, open a category: no videos are listed, only the internet-required / "You're offline" notice and the written guide.
- [ ] Each Technique category shows a "Written guide • works offline" card (collapsed when online) with steps and common mistakes; TalkBack announces expanded/collapsed.
- [ ] Check a title containing `&amp;` appears as `&`; the unit test covers the decoder.

**My Form Videos (camera)**
- [ ] Record a clip, return to the app, and confirm "Saved … securely" and the new clip in the list.
- [ ] Open the clip: it plays, Pause/Play works, and the seek bar moves through the video.
- [ ] Rename and tag the clip, restart the app, and confirm the clip, title and tag remain and still play.
- [ ] Delete the clip: it disappears from the list and the app returns to the list.
- [ ] Open the camera and press Back without recording: "Recording cancelled" appears and no empty clip is saved.
- [ ] Confirm no clip appears in the phone's Gallery/Photos app.

**My Form Videos (upload)**
- [ ] Tap "Upload a video": the system Photo Picker opens showing videos only, and no storage permission prompt appears.
- [ ] Press Back in the picker: nothing happens (no message, no clip).
- [ ] Pick a gallery video: the button shows "Saving…" while it imports, then "Imported … securely" appears. The clip is titled after the file name (no extension) and its subtitle starts with "Uploaded"; recorded clips say "Recorded".
- [ ] Open the uploaded clip: it plays, Pause/Play works, and seeking forwards and backwards works.
- [ ] Delete the uploaded clip, then open the Gallery/Photos app: the original video is still there, plays, and is unchanged.
- [ ] Try a video over 500 MB: it is refused with a message and no clip is added.

**Video review**

Tried on an Android 11 emulator with uploaded 30 and 60 fps test clips: frame steps, seeking, slow motion (0.1× measured as 0.100×), the loop, mirroring, all four drawing tools, undo and clear, a note, reopening after the app was killed, the share sheet and its picture, comparing in all three layouts, high contrast and landscape. Not tried: a camera recording, TalkBack, leaving the app and coming back, sending a still to another app, or how smoothly it plays (the emulator has no video acceleration).
- [ ] Recorded clip: play at 0.1×, 0.25×, 0.5× and 1×. The picture moves evenly at 0.1×, sound plays only at 1×, and pausing holds the frame.
- [ ] Recorded clip: tap **+1 frame** ten times, then **−1 frame** ten times. Each tap moves one frame and you end on the frame you started from (on an unevenly recorded clip, back steps can be one frame off).
- [ ] Repeat both on an uploaded clip, ideally a 60 fps one.
- [ ] Drag the seek bar and the fine-scrub ruler: the picture follows, and stays where you let go. Let a clip play to its end, then drag back: it stays paused.
- [ ] Set A and B around a shot: it repeats between them at each speed. Clear loop plays on. Mirror flips the picture.
- [ ] Draw a line, a freehand mark, an angle (three taps, shows degrees) and a circle. Undo removes the last one; Clear frame empties the frame and Undo brings it back. Add a note.
- [ ] Close the app fully and reopen the clip: drawings and notes are still there, and **Go to** jumps to the right frame. Turn on high contrast: the drawings stay easy to see.
- [ ] **Share still**: the warning appears first; Cancel shares nothing. Share to a chat or email app: the picture shows the frame with its drawings, mirrored if the video was.
- [ ] **Compare with another clip**: set the sync point at the hit in each clip, then play at 0.1×, 0.5× and 1×. Both reach the hit together and stay together through several repeats. Try Side by side, Stacked and One after the other, and mirror only one clip.
- [ ] While two clips play, watch for stutter, heat or the app closing, especially on a mid-range phone and with 4K or 60 fps clips. If the phone can't manage, the app switches to or suggests One after the other.
- [ ] Leave the app during playback and come back: the clip is paused on the same frame. Rotate the phone: the frame, drawings and controls are still there.
- [ ] TalkBack: every control says what it does; changing speed is announced ("Playing at one tenth speed"), as are the loop and, while paused, the position. Notes can be added and opened without sight.

**Warm-Up & Stretches**
- [ ] Tap **Start warm-up**, then Pause, Resume, Next and Stop. The exercise being done opens and scrolls into view, and the screen stays on while the timer runs. With "Go straight on to the next exercise" on, let one exercise finish and confirm the next starts on its own.
- [ ] Do the whole warm-up without looking at the phone, through the speaker and then through earphones: each exercise is called by name, the last 3 seconds are counted, and the end is said. Music gets quieter for each call only if **Lower music during calls** is on. Pause: nothing is said. Drill sound off: silent. The first time, the voice may need a few seconds to get ready, with beeps until then.
- [ ] Switch between Warm-Up and Cool-Down while a timer runs; the timer stops cleanly.

**Equipment guide**
- [ ] Change category, skill level and budget: one recommendation card shows for that combination only, with a tier badge (every category, including Grips, now has a pick per budget), and the skill level and budget persist after restart.
- [ ] Select Shoes, then Shuttles, and step through each skill level and budget tier: each combination shows one distinct pick (beginner shuttles are durable nylon at every budget).
- [ ] Tap "Read Aloud" on the recommendation: it reads the card and the button changes to "Stop Reading". Tap it to stop. Change the category, tier or level while it is reading: speech stops.

**Read Aloud (text-to-speech)**
- [ ] On Rules (whole page and a single section) and on an offline Technique written guide, tap "Read Aloud", then "Stop Reading": speech starts and stops, and TalkBack announces what will be read.
- [ ] Start reading on Equipment, Rules and a Technique guide, then press Back or send the app to the background: speech stops each time.

**Drill calls and pocket mode**
- [ ] Run each cue style (Beep, Corner names, Numbers) at the fastest pace allowed (0.6 s). Beeps keep up. Setup warns if a spoken call won't fit, and the pace it suggests gives whole calls.
- [ ] Start a drill and put the phone in your pocket: 5 seconds is enough to reach base before the first call. Corner names counts "four, three, two, one" aloud; Beep and Numbers tick. Pause and resume: 3 seconds. Try 3 and 10 seconds under Calls.
- [ ] Turn on the split-step tick: it feels right before each call at 250 ms. Try 150 and 400 ms, and a drill with fake cues.
- [ ] Run a 3-set drill with rests and the screen off, phone in a pocket: calls, rest and set announcements continue, and Pause, Resume and End work from the lock-screen notification.
- [ ] Play music from another app: it dips under each call and comes back. With "Lower music during calls" off, it doesn't dip.
- [ ] On a phone with a recent Android 16, start Quick start and leave the app: a chip such as "5/20" is in the status bar, and the lock screen shows a progress bar with one part per set. Pause shows "Paused". An Endless drill has the ordinary notification. On older versions the notification has a plain progress bar.
- [ ] Group mode with a Bluetooth speaker: calls are clear across the court, the arrow and text are large, and no speed figures show during or after the drill.
- [ ] TalkBack on, with spoken calls: the whole drill can be followed without looking, and TalkBack doesn't repeat the corner on each cue.
- [ ] Left/right ear with headphones: left-side corners play on the left, right-side corners on the right.
- [ ] Change the phone's text-to-speech voice and return to Train: the next drill uses the new voice.

Run on an API 37 emulator (17 December 2026), by system state rather than by ear: 28 spoken clips rendered; calls kept their 2 s pace with the screen off and the phone forced into deep idle; audio focus was requested and released around each call; Pause released the wake lock and Resume took it back; End and removing the app's task released the wake lock and service; group mode left the sensor off; the pace warning appeared at 0.6 s; Numbers kept a 0.6 s pace. Sound quality, music dipping, Bluetooth, TalkBack and real movement sensing still need a phone.

**Reaction times and Smart mode** (not yet fully run on a phone)
- [ ] Turn on the three left corners and Middle-Right, and move only for the left ones: Middle-Right shows 0 moves (or far fewer than the left corners) under "By direction" in the summary and in session details. Run one without moving at all: every direction is listed with 0 moves.
- [ ] Install over the previous build: old drills are still there, and their details say "Not measured" under Reactions.
- [ ] Phone in a snug pocket, 3 s pace, all 6 corners, standing still before each call. React slowly to one corner on purpose: its reaction time under "By direction" in the summary and in session details is clearly the longest.
- [ ] Repeat with **Corner names**: times are similar to Beep mode, not much longer.
- [ ] Turn on fake cues with **Show which are fake** off: you can't tell a fake from the arrow's colour, the corner, the rep count or the progress bar until the real call comes. Turn it on: fakes are red with a question mark.
- [ ] Turn on fake cues and move on some fakes on purpose: "Fake cues: fooled … of …" counts them. Stand still for a few real calls: they count as missed.
- [ ] After 3 drills moving slowly to one corner and normally to the one opposite, left or right (at least 5 measured moves for both), Progress names the slow one as the weakest and its bars show speed. The middle corners aren't named just for being a shorter move. Reaction times are in "Show as table" and don't change which corner is named.
- [ ] Turn on **Smart** with all 6 corners, move clearly slower to one of them and run 60 or more reps: that corner is called clearly more often, and never twice in a row.
- [ ] Smart, the three left corners and Middle-Right, 2 or more sets of 20 at a 3 s pace, moving only for the left ones and standing still before each call: the first set isn't weighted by this drill yet, then Middle-Right comes up about 9 times in 20.
- [ ] Connect a Bluetooth speaker and run a drill: there are no reaction times, and the summary says why. Disconnect it: they come back.
- [ ] Group mode: no reaction times, and the summary says why.

**Drill patterns and sharing** (not yet run on a phone; needs a second phone with the app)
- [ ] Train → Pattern → Change: run each built-in pattern with Cue style on **Corner names** and **Call shots** on. Every
      call names the right corner and shot, the shot shows under the arrow, and the pattern loops:
      Front–back straight; Front–back diagonal; Side-to-side defence; Four corners clockwise; Four corners anticlockwise;
      Diagonal X; Smash and rush the net; Clear, drop, net.
- [ ] With two sets and a rest, the second set starts at step 1. Pause and Resume carries on from the next step.
- [ ] **Random corners** returns to random drills, with fake cues and corner choices as they were, and **Pattern** brings back the last pattern.
- [ ] With Call shots on, a random drill with fakes on calls a sensible shot for each real corner. A fake shows a shot on screen too, but the voice says only its corner.
- [ ] Settings → Drill calls: choose Left-handed and Forehand / Backhand. Screens and spoken calls change to match.
- [ ] **TalkBack on:** create a pattern using only the step list (Add step, shot, Move up, Move down, Delete), preview it,
      save it, then edit and rename it. Every control is announced with its step.
- [ ] Create a pattern by tapping corners, then press Back before saving: it asks before discarding.
- [ ] Share a pattern over WhatsApp to a second phone. Copy the message there and open Train → Saved setups → Import a shared drill:
      it offers the copied code. Preview, save and run it. Repeat with a saved preset.
- [ ] Import the same code again: it is saved as "Name (2)" and the first one is unchanged.
- [ ] Show the QR code on one phone and use Import drill → **Scan QR code** on the other. No camera permission is asked for.
      The first scan may need an internet connection. Also try the longest pattern you can make (60 steps), and with dark mode on.
- [ ] Change one letter of a code and import it, then import ordinary text: a clear message each time, no crash.
- [ ] Install over the previous version: history and presets are still there. After a backup and reinstall, your own patterns
      come back.

**Full-screen drill, Today, Match and Rules**
- [ ] Start a drill on the Train tab: the tabs disappear and the arrow fills the screen. Pause freezes cues and the timer, Resume continues after a short get-ready delay, and End returns to setup. Rotate to landscape and confirm the arrow and controls still fit.
- [ ] Press Back during a drill: the first press pauses, the second ends it.
- [ ] With "Keep screen on during drills" on (the default), set the phone's screen timeout to 30 seconds, then run a drill for over a minute (and leave it paused for a while): the screen stays on. After ending the drill, the screen times out normally again.
- [ ] Tap **Quick start drill** on Today: the Train tab opens with a 20-rep, all-corner drill already running full-screen. Check it in dark mode, high contrast and 2× text.
- [ ] "Recent activity" on You: finish a drill and score a match. Both appear newest-first with the day. Tapping the match opens its breakdown and tapping the drill opens its session detail; Back returns to You.
- [ ] "This week" on Today: sessions, reps and matches match the "This week" tile on Progress, and the day streak matches "Current streak". Tapping the card opens Progress.
- [ ] Change **Weekly goal** in Settings › Player: Today and Progress show the new number of days. Train on a new day: its circle fills in. TalkBack reads the row of circles as one sentence.
- [ ] Today's main button: on a new install it is **Quick start drill**. With at least 3 drills in the last 4 weeks and a weakest corner on Progress, it is **Train** that corner and starts the drill at once; with no match for two weeks it is **Play a match**. If both apply they swap each day. Quick start is then the row under it.
- [ ] Scoreboard: play to 20–20 and confirm 21–20 doesn't end the game but 22–20 does. Undo a game-winning point. Changing best-of or points starts a new match.
- [ ] Custom target: type 7 (and try 0, 150 and blank), and use −/+. The value stays within 1–99, and a 7-point set at 6–6 needs 8–6.
- [ ] Turn the phone sideways on the scoreboard: the score fills the screen and the status and navigation bars go away. Tap each half, then Undo. At 8 (3×15) the interval banner appears under the score. The corner button, or Back, returns to the normal layout, which stays until the phone has been upright again.
- [ ] With the phone's rotation locked, tap the full-screen button at the top of the scoreboard: the screen turns sideways, and closing it turns it back. On a phone with a camera hole, nothing is hidden behind it. With voice scoring on, a spoken point changes the large score and the line under it says what was heard.
- [ ] Match history: name both players and finish a match. It appears in Match History (at the top of Match) with scores game by game. Open it, tap "Continue match / Add game", play one game, and confirm the same record now shows the extra game and the head-to-head updates. Back from history returns to where it was opened from. An abandoned "Add game" leaves the record completed.
- [ ] Doubles: switch to Doubles mid-match (the score is kept), enter four names, and confirm **Court positions** is already open. Score A, A, B, A and check the diagram against the status line after each rally. A's two players swap only when A wins while serving, and B never moves while receiving. Try "Switch server" and "Swap … sides". Repeat with dark mode, high contrast and maximum text size.
- [ ] Rules: all eight headings fit on one screen, and tapping one opens it. The court-lines section states that a shuttle touching any part of a boundary line on landing is "In".

**Voice scoring (Android phone)**
- [ ] Open Match, open **Voice scoring** and turn on "Keep listening": an explanation appears first (audio only used to recognise commands, never recorded or saved). Tap Continue, then **Deny**: a message explains how to allow the microphone in Settings, "Open settings" opens the app's settings page, the switch stays off, and the + / − buttons, Undo and Switch server still work.
- [ ] Allow the microphone (from Settings or by turning the switch on again): the mic button shows the mic icon and "Listening…".
- [ ] Singles with names Dillon and Priya: say "point to Dillon", "Priya scores", "point B", "A point". Each one updates the score and shows e.g. "Point to Dillon — 1–0" with an Undo button.
- [ ] Say "remove point from Priya" and "take a point off A", then "undo": each changes the score as the − and Undo buttons would. Tap the confirmation's Undo too.
- [ ] Say something unrelated ("nice shot"): "Didn't catch that: …" appears and the score doesn't change. Say "point to A and B": nothing changes.
- [ ] Doubles with four names: say each partner's name ("Sam scores") and "point to team B"; check the court diagram rotates exactly as with taps. Give both teams a player with the same name and confirm that name changes nothing.
- [ ] Deuce to 30: score 29–29 by voice, then "point to A": the game ends 30–29 and the confirmation says so. Say "switch server" and "what's the score".
- [ ] With "Speak the new score" on, the score is read aloud while the button keeps showing "Listening…"; the spoken words never trigger another point. Turn the setting off: confirmations are silent, but "what's the score" still answers aloud.
- [ ] Tap the mic with voice scoring off: it listens for one command, then stops.
- [ ] Turn on aeroplane mode and repeat a few commands. On phones with on-device recognition they still work; otherwise a clear message explains that a network connection or offline speech pack is needed.
- [ ] Finish a match by voice and by tap: voice scoring stays on. A point command says the match is over and changes nothing; "undo" and "what's the score" still work, and after New match points score again.
- [ ] TalkBack: the mic button reads "Voice scoring, off" / "Voice scoring, listening", each confirmation is announced, and nothing is announced between commands (no restarts or "stopped" messages). "What to say" opens a sheet listing phrases with the current names.

**Voice scoring: continuous listening (Android phone)**
- [ ] Switch voice scoring on, then stay silent for 2 minutes: no beeps, still "Listening…", and the screen stays on past its normal timeout.
- [ ] Score several points in a row ("point to A", "point to B", …): no beeps between commands.
- [ ] With "Speak the new score" on, the spoken confirmation never scores itself or shows "Didn't catch that" with the app's own words.
- [ ] Finish a game, then the match: still listening.
- [ ] Rotate the phone: still on and listening.
- [ ] Switch off: listening stops (the status-bar microphone indicator goes) and the screen can sleep again.
- [ ] Leave the screen (Back, or another tab), then come back to Match: listening resumes by itself.
- [ ] Background the app (Home button or screen off): listening stops. Return: it resumes.
- [ ] The phone's sound is never left muted: after all of the above, media, notification and ring volumes are unmuted.

Device run (2026-11-29, Pixel 7, Android 17 / API 37, Google on-device recogniser), checked over adb with the system audio log and window flags:
- Path: **segmented session** fed by the app's own microphone stream (`EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`). The other segmented types (`EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS`, `…COMPLETE_SILENCE_LENGTH_MILLIS`) ended after 12–36 s of silence with the recogniser's start/stop sound each time, so they aren't used.
- Passed: 2 minutes 7 s of silence in one session, with no restarts, no recogniser sounds, "Listening…" steady, and `KEEP_SCREEN_ON` holding the screen past its 60 s timeout. Commands spoken from the phone's speaker by a separate TTS ("point to player one/two", "switch server", "undo") were scored. The app's own confirmations echoed back 1.1–1.2 s after speech ended and were dropped by the 1.5 s grace period. Rotation kept the same session. Home stopped the microphone and returning resumed it. Back then reopening Start Match resumed listening. Switching off stopped it and cleared `KEEP_SCREEN_ON`. Media and notification streams were unmuted afterwards.
- Found and fixed during the run: (1) muting the media stream did nothing, because the recogniser's sounds play on the notification stream; and a reinstall in the middle of a 0.6 s mute left media muted. Now the segmented path never mutes, the fallback mutes only the notification stream, and a saved flag unmutes on the next launch after a kill. (2) `KeepScreenOn()` left `FLAG_KEEP_SCREEN_ON` stuck after the app had been in the background, so it now sets and clears the window flag directly. (3) A 500 ms echo window was too short; it is now 1.5 s.
- Fallback (forced for testing): sessions timed out every ~5.6 s despite the long-silence extras. Start sounds were muted, but stop sounds start ~0.3 s before the app hears about the timeout, so they are only partly muted. Speech played from the phone's own speaker wasn't recognised in this mode (the recogniser cancels the device's playback), so fallback recognition still needs a real voice on an Android 12 or older phone.

**Automatic backup (Android Auto Backup)**

Run on a Pixel 7 on 2026-11-30 (results below the steps). Package at the time: `com.example.badmintonbuddy` (now `app.badmintonbuddy.android`; the commands below use the new ID). APK: `androidApp/build/outputs/apk/debug/Badminton Buddy-debug.apk`. The phone needs a screen lock (cloud backup is only uploaded when Google can encrypt it end to end) and Google backup on (Settings › Google › Backup).

1. Check the backup service and transport:
   ```
   adb shell bmgr enabled                  # "Backup Manager currently enabled"
   adb shell bmgr enable true              # only if it was disabled
   adb shell bmgr list transports          # the Google transport is marked with *
   ```
2. Install the APK, finish onboarding (name "Dana", level Advanced), turn on high contrast, complete two drills, save a match, save a preset and a bookmark. Wait ~30 s (or press Home, which writes any pending change), then check the snapshot:
   ```
   adb shell run-as app.badmintonbuddy.android ls -l files/auto_backup
   adb shell run-as app.badmintonbuddy.android cat files/auto_backup/snapshot.json
   adb logcat -s AutoBackup
   ```
   Expected: `snapshot.json` and `settings.json`, no `staging/` leftovers, counts matching what you did, and "Snapshot written" in logcat.
3. Back up now:
   ```
   adb shell bmgr backupnow app.badmintonbuddy.android
   ```
   Expected: "Package app.badmintonbuddy.android with result: Success". A result of "Transport rejected" / "not allowed" usually means no screen lock.
4. Uninstall, then reinstall:
   ```
   adb uninstall app.badmintonbuddy.android
   adb install "androidApp/build/outputs/apk/debug/Badminton Buddy-debug.apk"
   ```
   Open the app. Expected: a brief loading spinner, **no onboarding**, Today greets "Dana", "Welcome back: restored 2 drills and 1 match from your Google backup. Form videos aren't included in automatic backups." shows once, and Training History, Match History, presets, bookmarks, skill level and high contrast are all back. Logcat: `Startup restore check: Restored(...)`.
5. Restore explicitly with a token:
   ```
   adb shell dumpsys backup | grep -i -A2 "token"     # "Current: <token>" / "Ancestral: <token>"
   adb uninstall app.badmintonbuddy.android
   adb install "androidApp/build/outputs/apk/debug/Badminton Buddy-debug.apk"   # don't open it yet
   adb shell bmgr restore <token> app.badmintonbuddy.android
   ```
   Then open the app: same result as step 4.
6. Edge cases:
   - [ ] With data on the phone, run `bmgr restore` from step 5 without uninstalling: the app keeps its live data (logcat `LiveDataKept`), and the next refresh overwrites the snapshot.
   - [ ] New user: delete the app, make sure there is no backup to restore (Google backup off), reinstall and finish onboarding. Close and reopen the app several times without saving a drill or match: "Welcome back" never appears.
   - [ ] After a real restore (step 4): "Welcome back" shows once. Close and reopen the app several times: it doesn't come back. Repeat step 4: it shows once more.
   - [ ] "Reset all app data", then force-stop and reopen: onboarding appears and nothing is restored (the snapshot was rewritten empty).
   - [ ] Corrupt snapshot: on a fresh install that **hasn't been opened yet**, run `adb shell run-as app.badmintonbuddy.android sh -c 'mkdir -p files/auto_backup && echo broken > files/auto_backup/snapshot.json && echo {} > files/auto_backup/settings.json'`, then open the app. Expected: onboarding runs, no crash, logcat "Automatic restore skipped", and `files/auto_backup/unrestored/` holds the bad copy. (Also covered by `AutoBackupHostTest`.)
   - [ ] Form videos are not restored; Settings → Backup shows the read-only note and Export form videos.
   - [ ] Settings → Backup: Export form videos to Downloads, uninstall/reinstall, Import form videos: every video plays with its title, tag, date and Recorded/Uploaded label; the restored history isn't duplicated.

**Does restore-on-reinstall work for a sideloaded APK?** Yes, on the same phone. Pixel 7, Android 17, 2026-11-30 (debug APK, this computer's debug key, screen lock set, Google transport active):
- `bmgr enabled`: enabled. `bmgr backupnow com.example.badmintonbuddy`: Success (about 4.5 KB sent to `com.google.android.gms/.backup.BackupTransportService`). `dumpsys backup`: Current token `345d7efc3432e57d`.
- `adb uninstall` then `adb install`: `BackupManagerService: restoreAtInstall … restoreSet=345d7efc3432e57d`, then "Performing encrypted restore", "Sig + version match; taking data". Only `files/auto_backup/snapshot.json` and `settings.json` came back (no database or preferences). On launch: `Startup restore check: Restored(…)`, no onboarding, Home greeted "Dillon", and the Welcome back message showed once.
- `pm clear`, then `bmgr restore 345d7efc3432e57d com.example.badmintonbuddy`: `restoreFinished: 0`, the files came back, and launch restored the same way.
- Limits of this run: the phone had no drills, matches, presets or bookmarks (0 rows), so it proved the profile restore (name, skill level, settings, skipped onboarding) but not history. The live-data-wins and corrupt-snapshot cases weren't run on the device. Restore of a sideloaded APK on a **different** phone wasn't tested.
- Seen and fixed afterwards: with 0 rows the message read "restored 0 drills and 0 matches" (now zero counts are left out, and a profile-only restore says "restored your profile and settings"); and every first launch after an install wrote the snapshot twice ~1.5 s apart, because the daily WorkManager job ran as soon as it was enqueued (it now has a one-day initial delay).

**Form-video export (Settings → Backup)**
- [ ] Export form videos to Downloads: progress shows a step and percentage; Cancel removes the partial file.
- [ ] Open the `.bbbackup` file in a hex viewer: it starts with `BBBK`, and no names, titles or JSON are readable.
- [ ] Import it on another phone (or after a reinstall): wrong password shows "Wrong password or damaged file." and nothing changes; with the right one, videos are added, nothing is deleted, and settings don't change. Importing the same file twice adds nothing the second time.
- [ ] Export history as CSV, then open `drills.csv`, `plan-sessions.csv` and `matches.csv` from the ZIP in Google Sheets or Excel: readable headers, ISO local dates, speeds like `2.3`, and a player named `=1+1` shows as text, not a formula. `plan-sessions.csv` has a row for each plan session with its pace, speed against usual and how it felt, and the last column of `drills.csv` says which session a drill belongs to.
- [ ] TalkBack: each row (Export form videos, Import form videos, Export CSV) is read as a single control with its label, and the progress percentage is announced.

**Five tabs** (not yet run on a phone)
- [ ] Every old screen is in its new place. Today: today's session, Quick start, This week (opens Progress). Train: drill setup, with Warm-up and Form videos at the top. Match: the scoreboard, with Match history and Rules at the top. Learn: Equipment, Rules and the technique topics. You: Progress, Training history, Saved items, Settings, About and Recent activity.
- [ ] New install: Today shows **Your first drill** above Quick start. On a normal phone at normal text size, Today fits without scrolling.
- [ ] Each tab stays where you left it: open Training history on You and scroll down, go to Learn and open a topic, then switch between the two. Both are where you left them. Tap the tab you are on: it goes to its first screen, and a second tap scrolls to the top.
- [ ] Back from everywhere: from a sub-screen it goes up one page (a clip → Form videos → Train), from the first screen of Train, Match, Learn or You it goes to Today, and from Today it leaves the app. Progress opened from Today goes back to Today.
- [ ] In the pattern builder, change something, then tap Train: it asks before losing the changes. Tap another tab and come back: the changes are still there.
- [ ] Start a warm-up exercise, go to another tab and come back: the timer is paused where it was.
- [ ] Score a few points on Match, then go to Today: **Continue match** shows the score and returns to it.
- [ ] Rotate on each tab, and with a sub-screen open: you stay on the same page and nothing is lost. The tabs move to the side when the phone is sideways, except on Match, where the score fills the screen.
- [ ] On a tablet or a large emulator, the tabs are down the side both ways up.
- [ ] Start a drill, press the phone's home button and tap the drill's notification: the drill is on screen. Tap the daily reminder: Today opens. If a drill is running, the drill stays on screen.
- [ ] Close the app, open it from the daily reminder, open a page, press the phone's home button, then tap the app's icon: the same page is still there.
- [ ] Open a sub-screen on Learn, then have Android close the app (`adb shell am kill app.badmintonbuddy.android` with the app in the background) and reopen it from recent apps: the same page is on show, and the other tabs are where they were.
- [ ] Text size 2×: Today, Train, Match, Learn and You are each on one line and not cut off, upright and sideways. Sideways, the tabs scroll if they don't all fit.
- [ ] TalkBack: each tab is read with its name, that it is a tab and whether it is selected. On every tab, swiping goes from the title, through the links at the top, down the page and then to the tabs (sideways: the tabs first).

**Training plans** (not yet run on a phone)
- [ ] Today → **Follow a training plan**: enrol in each plan in turn (Beginner, Intermediate, Advanced). Pick 2 to 4 days and a reminder time; the start button stays off with 1 day, and a fifth day can't be picked. Today then shows the first session with **Start**. Starting a second plan replaces the first.
- [ ] The line about injuries is above **Start plan** on every plan, and About has **Train safely**.
- [ ] With the weekly goal at 3 and the daily reminder on, pick 4 days and a plan reminder: the card **One goal, one reminder** offers both changes, switched on. Start: Settings shows a goal of 4 and the daily reminder off. Switch both off before starting: Settings doesn't change.
- [ ] Complete a session with the phone in a pocket: warm-up, every drill with its rests, cool-down, summary. The drills run on with the screen off. Today then shows the next session, and the plan page lists this one with its drills, which open in the training history.
- [ ] That session is **one** entry in Training History and Recent activity, and adds 1 to **Sessions** on Today and Progress. Open it: every drill is listed and opens. **Share** makes one card for the whole session. **Delete** removes it with its drills, and the plan stays where it was.
- [ ] On the summary, answer **Too easy** after a session you kept up with: the next pace is faster. After another, answer **About right**: it stays the same. Change it with − and +.
- [ ] Tap **End** during a drill: it pauses and asks. End the session: it comes up again on Today.
- [ ] Skip a day: the same session is still next, and nothing is marked as failed.
- [ ] The reminder arrives on the right day at the chosen time (give or take the phone's own delay), not on other days, and not once that day's session is done. Tapping it opens Today. It still arrives after restarting the phone.
- [ ] Repeat this week, then **Restart plan**: week 1, session 1, at the starting pace. Old drills are still in the training history.
- [ ] Go through a full session with TalkBack: choose a plan, pick the days (each is read as a day, selected or not), start, warm-up, drills, rest, end question, cool-down, the feel question and the pace.
- [ ] Update over the previous version: old drills, matches and settings are still there.
- [ ] Text size 2×, and sideways: Today's session card, the plan page, set-up and the summary can all be read and scrolled.

**Accessibility**
- [ ] With TalkBack enabled, move through the court zones and bookmark buttons. Confirm each zone announces its direction and active/selected state.
- [ ] Turn on high contrast and open Equipment, Warm-Up and Form Videos: cards and badges stay dark with yellow/white text (no purple), and selected chips are readable.
- [ ] Set text scale to the maximum and check the new screens still scroll and nothing is clipped.

**Progress screen** (not yet run on a phone)
- [ ] Fresh install (or after Reset all app data): Today's "This week" card says to finish a drill or score a match. Your progress shows no headline, zero tiles, and the empty-state hints for speed, moves per minute, corners and matches (no blank or broken charts).
- [ ] After several drills with the motion sensor on, over at least two weeks (or with restored history), some to all 6 corners and some to the front only: the speed chart has a choice of corners and never mixes the two. The moves-per-minute chart appears, and **Show as table** lists the same weekly numbers as the dots. The corner bars match the corner table.
- [ ] Turn on high contrast, then dark mode, then set text size to the maximum (2×): axis labels, legends, bars and tables stay readable, nothing is clipped, and the top-speed line is still visibly dashed with square markers.
- [ ] Dragging the text size slider resizes the app live and snaps to the tick marks.
- [ ] Match scoring, at standard size and at 2×: the mic button's label ("Tap to say a command", "Listening…", "Listening for one command…") is shown in full, wrapping onto more lines if needed, with "What to say" underneath.
- [ ] Train, at standard size and at 2×: each saved setup reads like "20 reps × 1 set • 2.0 s between calls • All 6 corners"; no corner name on the court splits in the middle of a word; at 2× the −/+ control moves under its label, and its value (e.g. "1.2 s") stays on one line.
- [ ] TalkBack: each chart is read as one summary (e.g. "Average speed, last 12 weeks: rose from … to … m/s; best week …"), the range chips announce selected or not selected, and each table row is read as one item.
- [ ] When a weakest corner is shown, **Train this corner** opens Train and starts a drill that visibly favours that corner (about 8 of 20 cues). After the drill ends, that corner has a star on the court, with **Clear focus** under it.
- [ ] Back from Progress returns to Today or You, whichever it was opened from.
- [ ] Switching between 4 weeks, 12 weeks and All time updates the totals tile, all charts, the corner comparison and the match results. The choice is still selected after closing and reopening the app.

**3×15 scoring, prompts and editing matches** (not yet run on a phone)
- [ ] 3×15 match: play game 1 to 14–14; 15–14 does not end the game, 16–14 does. In game 2, play to 20–20; 21–20 ends the game at the cap.
- [ ] Interval at 8 (3×15): when the leading score reaches 8, the "Interval" banner appears with a 60-second countdown and the phone buzzes once. Dismiss works; scoring the next rally also clears it. It doesn't appear again in that game. Undo from 8–5 clears it; scoring 8–5 again shows it without a second buzz; undo, then 7–6, 8–6 prompts again.
- [ ] End of a game: "Game over: change ends" with a 2-minute countdown; the court diagram's teams swap ends.
- [ ] Deciding-game end change at 8: at one game all (and in a best-of-1 match), when a side first reaches 8, the banner reads "Interval: change ends" and the court diagram swaps ends; Undo below 8 swaps it back.
- [ ] 3×21 match: the interval and the deciding-game end change prompt at 11, not at 8.
- [ ] Spoken prompts never trigger voice scoring: with voice scoring on and spoken confirmations on, say a command that reaches 8 ("Interval" is spoken after the score) and tap to reach a game end ("Change ends. Two minute break." is spoken). The score doesn't change on its own during or just after either announcement. With spoken confirmations off, nothing is spoken but the banners and buzz still appear.
- [ ] Turning off **Interval and end-change prompts** in Match settings hides the banners, buzz and announcements; the court diagram still swaps ends.
- [ ] Fresh install: Match settings show **BWF 3×15 (from 2027)** selected and no tip. Install over an older build: the scoreboard starts on 3×21 and shows the tip; **Switch to 3×15** switches and the tip never returns. The chosen format is still selected after closing and reopening the app.
- [ ] Rules screen: both systems are described (3×15 standard from January 2027; 3×21 still allowed), and Read Aloud reads them.
- [ ] Editing a saved match updates head-to-head: finish a match between two named players, open it in Match history, tap **Edit scores**, change the games so the other side wins (try 22–20 in a 3×15 game first: it's refused), and save. The match shows "EDITED" and the new winner, the Head-to-head tab shows the corrected record, and Progress match results follow. Correcting a player's name moves the match to that pairing.

**Health Connect** (not yet run on a phone)
- [ ] Settings → Health Connect: the switch is off on a new install. Turn it on: Health Connect asks only to **write exercise**, nothing to read. Allow it: the switch is on.
- [ ] On that permission screen, tap the privacy policy link: "Privacy: Health Connect" opens, and "Read the full privacy policy" opens the published page (a placeholder until `PRIVACY_POLICY_URL` is set). On Android 14+, also open it from the phone's Settings → Health Connect → App permissions → Badminton Buddy.
- [ ] Finish a drill and a match, wait a few seconds, then open Health Connect → Data and access → Exercise: both show as badminton, titled "Footwork drill" and "Badminton match", with the right start and end times and no names.
- [ ] Finish a training plan session: Health Connect shows one workout, "Footwork session", from the start of the first drill to the end of the last, and no separate drills.
- [ ] Finish a drill with the screen off: it appears too, with its start time from before the pauses and rests.
- [ ] Delete the match in Match History: within a few seconds it is gone from Health Connect, and the drill is still there. Then open the drill in Training History → **Delete** → Cancel (nothing changes) → **Delete** again and confirm: you return to Training History, the drill and its reps are gone from the list and totals, and it is gone from Health Connect.
- [ ] Tap **Add my last 30 days**: the message gives a number, older drills and matches appear with "Start time estimated", and nothing appears twice. The button goes away.
- [ ] Turn the switch off, finish a drill: it isn't added, and earlier workouts stay.
- [ ] Refuse the permission: the switch stays off, with "Ask again" and "Open Health Connect". Take the permission away in Health Connect while the switch is on: Settings says workouts aren't being added; allow it again and the missed ones are added.
- [ ] Reset all app data: the dialog mentions Health Connect, and the app's workouts disappear from it.
- [ ] Android 9–13 without Health Connect: turning the switch on offers **Get Health Connect**, which opens the Play Store. After installing, come back and the switch works.

**Share cards** (not yet run on a phone)
- [ ] Finish a drill → Share: the preview shows reps, sets, corners, top speed (only if measured) and streak. "Include my name" is off; tick it and your name appears.
- [ ] Finish a match with names → Share: "Include names" is ticked. Untick it: the card says Player 1 / Player 2 (Team A / Team B in doubles).
- [ ] Share both to WhatsApp: the image arrives with the text as its caption, and it reads well with WhatsApp and the phone in dark mode, and in light mode.
- [ ] Share from Training History → a session, and from Match History → a match.
- [ ] Share to a text-only app (e.g. Messages or Notes): the text makes sense without the image.
- [ ] TalkBack: the preview reads out the whole result, and the names checkbox reads its state.
- [ ] Set the text size to 2×: the card itself doesn't change.

**New layouts** (not yet run on a phone)
- [ ] Train: tap corners on and off, use **Quick picks**, and switch between Random corners and Pattern. Start drill stays at the bottom and says how long the drill takes; with no corner chosen it asks for one.
- [ ] Train: open Saved setups, the pattern list and Calls. Each slides up over the setup, scrolls to its end, and closes with a swipe down and with Back.
- [ ] TalkBack on Train: each corner is read as a tick box with its name, each −/+ button says what it changes, and the new value is announced.
- [ ] TalkBack on Match: each score panel is read once (name, points, games), and the new score is announced after a tap.
- [ ] Settings: open and close each group. With Display open, drag the text size slider from end to end: it follows your finger without letting go.
- [ ] Match: score a few points, then More → New match. A line says Undo brings the old score back, and it does. Leave the phone alone for two minutes mid-match: the screen stays on.
- [ ] Match: turn on **Keep listening** and score by voice. The Voice scoring card stays open while it listens.

**Release build (R8) device check** (run on an emulator on 2026-12-27; not yet run on a phone)

Emulator run (Android 17 / API 37, `assembleRelease`, debug-signed). It found one release-only crash: the app
**crashed on every launch** because R8 removed the constructor of WorkManager's Room database
(`NoSuchMethodException: androidx.work.impl.WorkDatabase_Impl.<init>`). It's fixed with a keep rule in
`androidApp/proguard-rules.pro`. The build and the host tests don't catch this kind of failure, so always
launch the release build. After the fix, with no crashes:

- Passed: onboarding, Home, Quick Start drill (corner names on; sound not listened to), pocket mode (screen off, foreground service,
  notification with Pause/End) and drill completion, YouTube search results, a full 3×15 match, match history
  and details, Progress, Rules, Warm-Up, Equipment, form videos (upload, record, encrypt, play), form-video
  export and re-open with the password, CSV export, About and its privacy link, the notification and
  microphone prompts, dark mode, high contrast, back from sub-screens, and Reset followed by a relaunch.
- **Still needs a real phone:** the embedded YouTube player (the app shows a fallback on emulators), voice
  commands actually being recognised, movement sensing, the reminder arriving, automatic backup and restore of
  the release build, the daily snapshot job running after 24 hours, and the predictive back animation on
  Android 15.

R8 renames and removes code, so some failures (serialization, Ktor engine lookup, reflection, missing
resources) only happen in release builds. Run this before every Play upload, on Android 15 or newer if
possible, with a real `YOUTUBE_API_KEY`.

1. Build and install the release APK (debug-signed unless `keystore.properties` exists, so uninstall any
   other signed copy first):
   ```
   .\gradlew.bat :androidApp:assembleRelease
   adb install -r "androidApp\build\outputs\apk\release\Badminton Buddy-release.apk"
   adb logcat -c
   ```
2. Keep `adb logcat *:W` running throughout and watch for `FATAL EXCEPTION`, `ClassNotFoundException`,
   `NoSuchMethodException`, `SerializationException` and `Failed to find HTTP client engine`.

- [ ] The app opens at all: launch it twice, with a force-stop in between.
- [ ] `adb shell dumpsys package app.badmintonbuddy.android | findstr /i "versionName flags"`: version 1.0.0, and
      the flags don't include `DEBUGGABLE`. `adb shell run-as app.badmintonbuddy.android ls` fails with "not
      debuggable".
- [ ] Onboarding: the name field and Continue stay above the keyboard; in landscape the card scrolls and
      nothing is under the status bar or camera cutout.
- [ ] Today: Quick start drill starts a drill. Every link at the top of Train, Match and Learn, and on You, opens its screen.
- [ ] Train: start a drill with spoken calls and the split-step tick; group mode; lock the screen (pocket
      mode): calls continue and the notification's Pause and End work; finish a drill and its summary
      shows movement stats; save, load and delete a preset; focus-corner drill from Progress.
- [ ] Match: singles and doubles in 3×15, 3×21 and Custom; interval and change-ends prompts; undo;
      switch server; voice scoring (grant mic, "Point to …", "Undo", "What's the score?", "Stop
      listening"). The match appears in Match History; edit scores; head-to-head.
- [ ] Technique: a category loads **video results from the API** (the Ktor + kotlinx.serialization path), a
      video plays in the embedded player, "Watch on YouTube" opens, Read Aloud reads the guide, and
      airplane mode shows the offline notice with cached results.
- [ ] Warm-Up: the countdown auto-advances.
- [ ] Form videos: record with the camera (FileProvider), upload from the photo picker, play, rename, tag
      and delete.
- [ ] Progress, Training History (open a session), Rules, Equipment (every category and level), Saved
      bookmarks.
- [ ] Settings: change every preference (theme, high contrast, text size, drill calls); restart the app
      and they persist. Daily reminder on: the notification permission prompt appears, and the
      reminder notification arrives at its scheduled time and opens the app.
- [ ] Backup: export form videos (password), import them back; export history CSV and open it.
      `adb shell bmgr backupnow app.badmintonbuddy.android` succeeds (see the automatic backup steps above).
- [ ] You › About: the version shows "1.0.0 (1)", the privacy policy and email buttons open a browser
      and mail app (or do nothing, without crashing, if none is installed), and the licences list shows.
      Back returns to You, then Today.
- [ ] Theme: with Settings, Display on **System**, turn the phone's dark mode on and off while a drill or a warm-up
      timer runs: the app changes colour at once and nothing restarts. Start the app with the phone dark: no white
      flash. Then set the app to **Light** and to **Dark**: it stays that way whatever the phone does.
- [ ] Status bar: with the phone on its light theme, set the app to Dark, then High contrast, in Settings; the
      clock and icons stay readable. Repeat with the phone on its dark theme and the app on its light one.
- [ ] Predictive back (Android 15+, gesture navigation; on Android 13–14 turn on "Predictive back animations" in
      Developer options): swiping back from a sub-screen returns
      to its parent (the app has no preview animation of its own there); on Today, the back-to-home preview animation
      shows and the app closes; during a drill, back pauses and then ends it.
- [ ] Edge-to-edge: on every screen, nothing sits under the status bar, the gesture bar or the camera
      cutout, including with the keyboard open in Settings (player name) and in the backup password
      dialog.
- [ ] Reset all app data, then onboarding again: no crash.

## User testing

Record short sessions (3–5 people) here before submission: who tested (role only), the tasks given, what went wrong, and what was changed as a result.

| Tester | Tasks | Issues observed | Change made |
|---|---|---|---|
| | | | |

## Bugs addressed

- HTML entities in YouTube titles/descriptions are decoded before display and caching (covered by a common test).
- The variance label no longer uses JVM-only `String.format`, and repository dispatchers use the multiplatform dispatcher. This fixed iOS simulator compilation.
- The tabs use a full-width Material 3 `NavigationBar`; the drill setup's Start button remains in a Scaffold bottom bar so list content receives its insets.
- The welcome screen uses a scrollable layout and safe drawing insets. A landscape emulator inspection confirmed the form remains scrollable and the system insets are respected.
- **Practice clips loaded very slowly (found in device testing).** Every 256 KB chunk was decrypted by the hardware-backed Keystore key, which is slow and costs a secure-hardware call each time. Only one decrypted chunk was kept, so the player decrypted the same chunks again as it jumped between the MP4 index and the video data. Fixed with envelope encryption: a random software AES-256 key per clip, wrapped by the Keystore key, so there is one Keystore call per clip. Also added a 12-chunk (~3 MB) cache, opened the clip off the main thread, and added a loading spinner. Clips saved in the old format still play.
- High-contrast mode had no colours set for highlighted cards and selected chips, so Material's default purple showed through (found in a code review against the accessibility criteria). Dark containers with yellow/white text are now set.
- **Recording a clip failed with "Couldn't start recording: Can only use lower 16 bits for requestCode" (found in device testing).** `MainActivity` then extended `FragmentActivity`, and the `androidx.fragment` 1.2.5 it pulled in has a `startActivityForResult` that rejects request codes over 16 bits, but the camera launcher (`rememberLauncherForActivityResult(CaptureVideo())`) uses larger ones. Fixed by adding an explicit `androidx.fragment` 1.8.9 dependency (1.3.0+ routes these through the Activity Result API). `MainActivity` is now a plain `ComponentActivity`, which does not go through that fragment code at all; the explicit fragment dependency is kept anyway.

Issues headed off during implementation (design decisions rather than observed failures):

- A rep-goal drill completed the instant the final cue appeared, so the final move could never be measured. Completion now waits one movement interval after the final cue.
- The sensor delivers about 50 samples a second, and putting each one into UI state would redraw the drill screen 50 times a second. Every sample still feeds the speed statistics, but the live readout only updates every 150 ms and only when the rounded value changes.

- The existing Back handler always returned to the tab root, which would have skipped the clip list from a clip. Back now goes up one page at a time in `AppNavigator` (covered by a common test).
- Equipment tests avoid `SettingsRepository`, whose platform settings may not start on the test host, and use a fixed list of skill levels instead.
- Some camera apps report failure even after saving a recording. The app checks whether the file has content rather than trusting the result code, so such recordings are not lost.

## Technical challenges to explain

1. **Kotlin Multiplatform platform APIs:** shared UI and drill logic call `expect/actual` adapters for native audio, SQLDelight drivers, daily reminder scheduling, the accelerometer, and clip storage/camera/playback (with Android Keystore keys for clip encryption).
2. **The drill loop and UI updates:** coroutines in the app-wide `DrillSessionController` choose targets, enforce rep/set boundaries, and apply bounded timing variance. Compose observes the resulting state; the controller owns the timers and rest transitions, so a drill outlives its screen; `FootworkViewModel` only passes state and taps through.
3. **Offline tutorials and API quotas:** successful YouTube searches are saved per category in SQLDelight. A fresh cache is reused for 24 hours to avoid repeated searches; stale cached videos remain listed if refresh fails. With no API key or connection and nothing cached, no videos are shown (there is no hardcoded fallback list): the screen shows an internet-required notice and the written technique guide.
4. **Encrypted video playback:** encrypting a whole video in one AES-GCM operation would force decrypting everything before playing and prevent seeking. Clips are instead encrypted in independent 256 KB chunks, each bound to its position, and a custom Media3 `DataSource` decrypts only the chunk the player asks for, in memory. The first version used the Keystore key for every chunk and was far too slow. Switching to envelope encryption (a per-clip software key wrapped by the Keystore key) plus a small chunk cache fixed this without storing unencrypted video.

## Storage scope

There are no accounts or sign-in, and no cloud sync. Everything belongs to one profile on the device. After upgrading from a build with accounts, all existing data is kept and visible (migration `8.sqm` for the database, plus a one-time settings migration), and the old encrypted account record is deleted. "Reset all app data" erases everything and returns to onboarding. Practice clips are encrypted in 256 KB AES-256-GCM chunks with a random per-clip software key, and that key is wrapped by the Android Keystore master key (envelope encryption). The local SQLDelight training database remains app-private SQLite and is not encrypted.

**Shared screen pieces (code tidy-up)**
- [ ] Drill setup: the −/+ buttons for pace, reps, time, sets, fake cues and random timing stop at the limits, and tapping a value lists common ones.
- [ ] Training History with many sessions: one card for each month, it scrolls smoothly to the end, and tapping a session opens it.
- [ ] Settings → Export form videos, then import: drills, matches and presets match what was exported.
- [ ] TalkBack: screen titles are announced as headings, and rows no longer end with a spoken "›".
