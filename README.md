# BadmintonBuddy

A Kotlin / Compose Multiplatform badminton training app for Android and iOS. It runs footwork drills with audio, visual and haptic cues, plays technique tutorials from YouTube, guides warm-ups and cool-downs, records or uploads private form videos, gives skill-level equipment advice, and keeps training history, presets and bookmarks. There is no account or sign-in: everything is stored on the device.

## Features

| Area | What it does |
|---|---|
| Today | The first tab. **Today's session** at the top is the next session of the player's **training plan**, with its day and length. Without a plan it is picked from the player's own history (`TodaysSession`): a drill that favours the weakest corner of the last 4 weeks, by average speed against the corner opposite, or a match when none was scored for two weeks. When both apply they take turns by day. **Quick start drill** (one set of 20 reps to all six corners at a steady 2-second pace) is the row under it, and the main button itself for a new player ("Your first drill") or when nothing stands out. **Continue match** appears while a match is unfinished (`UnfinishedMatch`): the one on the scoreboard, or else the last saved one, for 7 days. The **This week** card shows sessions, reps and matches since Monday (a training plan session counts as one), the day streak, the days trained towards the **weekly goal** (three unless changed in Settings) and the speed headline, and opens Progress. It fits on one screen of a normal phone. |
| Training plans | Three four-week plans (Beginner, Intermediate, Advanced) that adapt to the player instead of getting harder by the calendar. Starting one asks for 2 to 4 days a week and an optional reminder time, and offers to match the weekly goal and turn the daily reminder off. A session runs warm-up, 3 or 4 drills with rests, cool-down, then a summary that asks how it felt and shows the next pace. The plan page has the next session, the days, every past session with its drills, and **Repeat this week**, **Restart plan** and **Stop plan**. See [Training plans](#training-plans). |
| Footwork drills | The Train tab, with **Warm-up** and **Form videos** at the top. Configurable rep/time/endless drills with sets, rests, random timing and fake cues. Setup fits on about one screen: corners are chosen by tapping the **court** and nowhere else (**Quick picks** sets several at once), each number has −/+ buttons and a menu of common values, an extra shows its own settings only while it is on, and **Start drill** stays at the bottom with the drill's length. **Saved setups**, patterns and call options slide up when asked for. A running drill goes full-screen: a large arrow readable from across the court, with Pause/Resume and End controls. On Android, corners can be called aloud (names or numbers 1–6), with an optional split-step tick before each call, and the drill keeps running with the screen off. Group mode gives a bigger arrow and call for a phone on a stand or a speaker. See [Drill calls and pocket mode](#drill-calls-and-pocket-mode). **Drill patterns** play a set sequence instead of random corners: eight are built in, and you can build your own or import one. Patterns and presets can be shared as a code or QR code. See [Drill patterns and sharing](#drill-patterns-and-sharing). Optional motion sensing: live movement speed, then average/top speed overall and per direction, and an estimated **reaction time** per corner. **Smart** mode calls your weaker corners more often. See [Reaction times and Smart mode](#reaction-times-and-smart-mode). |
| Match history | Every scored match is saved automatically after each game. Browse past matches with scores game by game, see head-to-head records (matches, games and points) per opponent or doubles pair, and reopen a finished match to add more games to the same record. **Edit scores** corrects a finished match's game scores and player names: each game is checked against the match's format (one winner, nothing past the cap, so 21–20 is a valid 3×15 game and 22–20 isn't), the winner is recomputed, the match is labelled "Edited", and head-to-head and Progress follow the corrected data. |
| Scorekeeping | The Match tab, with **Match history** and **Rules** at the top. Match scoreboard: singles or doubles, optional player names, and undo. Three formats: **BWF 3×15 (from 2027)**, the new standard (games to 15; at 14-all win by 2, capped at 21), **BWF 3×21 (classic)**, still approved (games to 21; at 20-all win by 2, capped at 30), and **Custom** (best of 1 or 3, games to 11/15/21 or 1–99, optional win-by-2 with a cap). New installs start on 3×15; phones upgraded from an earlier build keep 3×21 and see a one-time tip with **Switch to 3×15**; the last-used format is remembered. **Interval and end-change prompts** (on by default): a dismissible 60-second interval banner when the leading score first reaches the halfway point (8 in 3×15, 11 in 3×21, ceil(target / 2) for Custom), change ends after each game and at that point in the deciding game (including a one-game match), and a 120-second break between games, each with a short haptic and, when voice scoring's spoken confirmations are on, a spoken "Interval" / "Change ends". The court diagram swaps ends to match where the players stand. Undo is consistent: undoing below the interval point re-arms it, and the same moment never prompts twice. Shows who serves to whom and from which court, with a manual "Switch server" override. Setup is one **Match settings** card that stays closed and says how the match is set up; starting over is behind **More**, and Undo takes it back. The screen stays on while a match is under way. A mini court diagram (**Court positions**, open by default) shows where each player stands, following BWF doubles rotation (the serving side swaps courts when it wins a rally; the receiving side never moves). Optional hands-free **voice scoring** (Android): say "Point to Dillon", "Take a point off B", "Undo", "Switch server", "What's the score?" or "Stop listening"; each command shows a confirmation with Undo and can read the new score aloud. Once switched on it keeps listening, without repeated start/stop beeps, until you switch it off or leave the screen. Turned sideways, or with the full-screen button, the score fills the screen (`FullScoreboard`): each half shows one side's points and adds one when tapped, with Undo below. Prompts and voice scoring carry on. |
| Badminton Rules | Eight headings on one screen, each opening to its short answers: lines (a shuttle is "In" if any part of it touches a boundary line on landing), serve rules (1.15 m height), net lets/faults and common faults. |
| Technique videos | On the Learn tab, with the equipment guide and the rules. YouTube Data API search per category, cached in SQLite for 24 hours, with stale results still listed offline for up to 30 days (the most YouTube's rules allow). Videos stream from YouTube, so playback needs a connection; offline, the player is replaced by a "You're offline" notice with Retry, and each category has a bundled written step-by-step guide (`TechniqueGuides.kt`) that works offline. There is no hardcoded fallback video list: with no API key or no connection and nothing cached, the screen shows only an internet-required notice and the written guide. |
| Warm-Up & Stretches | Dynamic pre-match warm-up and post-session cool-down, with focus areas, form cues and a countdown for each exercise. One button starts the routine; the exercise being done opens by itself, its time and controls stay at the bottom, and it can go straight on to the next one hands-free. Each exercise is called by name and its last 3 seconds are counted down, so the phone doesn't have to be watched (`RoutineCues`; beeps without an English voice, silent with drill sound off). |
| My Form Videos | Record clips with the system camera, or upload an existing video from the phone (Photo Picker, up to 500 MB; the original is left untouched). Clips are stored encrypted in app-private storage and played back in-app; the list shows whether each was Recorded or Uploaded. Clips can be renamed, tagged (e.g. Smash, Serve) and deleted. **Video review** (Android): 0.1×–1× speed, one-frame steps, fine scrubbing, an A–B loop and mirroring; lines, freehand, angles and circles drawn on a frame; timestamped notes; **Share still**; and two clips compared side by side, locked together on a sync point. See [Video review](#video-review). |
| Equipment guide | Advice for **Racquets**, **Strings**, **Shoes**, **Shuttles** and **Grips**. Pick a category, skill level and budget tier (Value / Balanced / Premium) to see one focused recommendation for that combination; it never mixes skill levels or categories. |
| Progress | **Your progress** (from the You tab, or the **This week** card on Today) shows whether you're improving, using only data the app already records (no new permissions or tracking). Pick **4 weeks / 12 weeks / All time** (remembered, and included in the automatic backup). It shows: a headline such as "Average speed up 0.3 m/s compared with the previous 4 weeks"; the weekly goal, with tiles for this week, current and longest streak, and totals; weekly line charts of average/top speed (one for each mix of corners), moves per minute and reaction time; a six-corner comparison that names your weakest corner, with **Train this corner**; and monthly win rate plus records against regular opponents. See [Progress](#progress). |
| You | All-time figures that open Progress, then Training History (a card for each month), saved items (drill setups and favourite guides), Settings and About. **Recent activity** lists the latest three drills, plan sessions and matches, newest first; tapping one opens its details. |
| Settings | Groups that show what they are set to and open in place: player, drill calls, display (theme, high contrast, text size), backup and export, Health Connect, and **Reset all app data** (behind a confirmation dialog). Daily practice reminders are an on/off switch; the app does not show a reminder time. |
| Health Connect | Off by default, Android 9+. Settings → **Health Connect** → "Save workouts to Health Connect" adds each finished drill, training plan session and match as a badminton workout with its start and end time. Write-only: the app asks only to write exercise and can't read health data. A one-off **Add my last 30 days** follows. See [Health Connect](#health-connect). |
| Share results | **Share** after a drill or match, and in session and match details, makes a 1080×1350 image card plus the same result as text, and opens the share sheet (Android). Drills: corners, reps and sets, top speed and reaction time if measured, and the streak. A training plan session is one card. Matches: game scores, winner and format. "Include names" is on for matches; "Include my name" is off for drills. |
| Automatic backup | Nothing to set up: drills, matches, training plans, presets, your own patterns, bookmarks and settings are backed up by the phone's Google backup (Android Auto Backup) and restored automatically when the app is installed on a new phone or reinstalled; onboarding is skipped and a one-time "Welcome back" message says what came back. Form videos aren't included. Settings → **Backup** shows a read-only note, plus optional **Export / Import form videos** (a password-encrypted `.bbbackup` file) and **Export history as CSV**. Android only; iOS shows "Backup is available on Android". |
| Onboarding | The first launch asks for a player name (optional) and skill level, then opens Today. Later launches open Today directly. |

## Architecture

Changing the code? [docs/code-guide.md](docs/code-guide.md) lists the pieces to re-use, where each area lives, and the steps for adding a screen, setting or database column.

- **`shared`**: almost all of the app. This is the Compose UI, view models (`FootworkViewModel`, `WarmUpViewModel`, `PracticeClipsViewModel`), and the repositories.
  - `commonMain`: shared UI and logic, with `expect` declarations for platform APIs (audio, text-to-speech, database driver, reminders, movement sensor, practice-clip storage/camera/player).
  - `androidMain` / `iosMain`: the `actual` implementations.
- **`androidApp`**: Android entry point. It reads `YOUTUBE_API_KEY` into `BuildConfig` and passes it to `App()`. Its manifest declares the `FileProvider` used for camera capture, shared result cards and shared stills.
- **`iosApp`**: Xcode/SwiftUI entry point that hosts the shared Compose UI.
- **SQLDelight**: the app-private SQLite database for drill history, saved presets, patterns and bookmarks, and cached YouTube results. The schema is at version 13; `12.sqm` adds the training plan tables (`PlanEnrollment`, `PlanSessionLog`). Migration `11.sqm` adds the reaction-time and fake-cue columns to `DrillHistory` (NULL for existing rows). Migration `10.sqm` adds the `SavedDrillPattern` table (the player's own and imported patterns). Migration `9.sqm` adds `MatchRecord.editedAtMillis` (NULL for existing rows) for corrected matches. Migration `8.sqm` moves every row to one fixed local owner (`'local'`): an older build that had per-account data (`5.sqm`–`7.sqm` added an `ownerEmail` column) keeps all of its history, matches, presets, bookmarks and cached tutorials, visible without signing in. The column is kept so old databases upgrade in place, but queries no longer filter on it. Where two old owners had the same bookmark, or both cached a tutorial category, the newest copy is kept. Migration `4.sqm` added the `MatchRecord` table (match history, one row per match/series; continuing a match updates the same row). Migration `3.sqm` added per-session details (active time, goal, zones, fake cues, movements, moves per minute, average/top/per-direction speed).
  - Every new column has a default, so existing installs upgrade in place. The tutorial cache is the exception: it starts empty after `7.sqm` and refills on the next online visit.
  - Older sessions show as summary-only (`detailVersion = 0`).
  - Tapping a session in Training History opens its full breakdown, with Share and Delete, and Back returns to the list.
- **YouTube Data API (Ktor)**: tutorial search for each technique category. Results are cached for 24 hours, and stale cached videos are still served if a refresh fails.
- **Movement sensor (Android)**: during a footwork drill, `MovementSensor` reads `TYPE_ACCELEROMETER` from `SensorManager`. `MovementPulseDetector` in common code turns each burst of acceleration above gravity into one "movement pulse".
  - **Speed:** read from the fused `TYPE_LINEAR_ACCELERATION` sensor (gravity removed using the gyroscope), or from the accelerometer through `GravityFilter` if that sensor is missing. `MovementSpeedEstimator` integrates it into an estimated speed in m/s, capped at 20 m/s (`DEFAULT_MAX_SPEED_MS`; anything higher is treated as sensor error). To stop drift, the speed slowly decays toward zero and resets to zero whenever the phone is still.
  - **Live readout:** the drill screen shows the current speed, refreshed every 150 ms.
  - **Per-direction stats:** `MovementSpeedTracker` gives each true cue a measurement window and records that window's peak speed against the cued direction. Fake cues aren't credited to any direction. Speed left over from the move before isn't credited to the next corner: only a rise in speed counts, and if you're still moving when a call comes, its first 500 ms (at most half the gap) are skipped. Waiting and stationary time never lowers an average: a pause inside a move doesn't change its peak, and a window whose peak stays under 0.3 m/s (`MIN_MOVE_SPEED_MS`) isn't counted as a move. A session with no measured moves saves no average, and history screens show no figure rather than 0.0 m/s. The summary after a drill shows average and top speed, and a per-direction table (moves, average, top). The table there and in session details lists every direction in the drill; one without a measured move shows 0 moves and 0.0 m/s (`SessionMetrics.directionFigures`).
  - **Summary:** the screen after a drill leads with one result, chosen by `DrillHeadline`: a first drill, the fastest average yet or this month, the most reps, the weekly goal, a longer streak, or else how the average compares with the month's best. A record needs earlier drills to the same corners to beat and at least 10 measured moves. Reaction time never decides it. The figures, the table and the drill's settings follow, with Share, **Done** and **Go again**.
  - **Fallback:** the sensor is optional. Without an accelerometer, on iOS, or in host tests it is a no-op, and drills behave exactly as before.
- **Camera (Android)**: `ActivityResultContracts.CaptureVideo` writes to a temporary file in `cacheDir/clip_capture/`, shared with the camera app only through a non-exported `FileProvider`. The file is encrypted into private storage and the temporary copy is deleted.
- **Upload (Android)**: `ActivityResultContracts.PickVisualMedia` with `VideoOnly` (the system Photo Picker, falling back to the document picker on older devices), so no storage permission is requested. `PracticeClipStore.importUpload` reads the picked `Uri` with `ContentResolver.openInputStream` on `Dispatchers.IO` and encrypts it straight from the stream into the same v2 format as recordings (per-clip key wrapped by the Keystore key, 256 KB AES-256-GCM chunks, encrypted index entry). No plaintext copy is written. Empty or unreadable files, files over 500 MB and low free storage are refused with a message. The title defaults to the file name without its extension.
- **Voice scoring (Android)**: `VoiceScoreListener` wraps `android.speech.SpeechRecognizer` (`ACTION_RECOGNIZE_SPEECH`, free-form model, 5 alternatives, `EXTRA_PREFER_OFFLINE`). On Android 12+ it uses `createOnDeviceSpeechRecognizer` when on-device recognition is available, otherwise the standard recogniser. Continuous listening has two paths:
  - **Segmented session (Android 13+)**: one session with `EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`. The app records the microphone itself (`AudioRecord`, 16 kHz mono PCM) and streams it to the recogniser through a pipe; each phrase arrives in `onSegmentResults`, and the session ends only when the app closes the stream. So it stays open through any silence and the recogniser never plays its start/stop sound. On a Pixel 7 the other segmented types (`EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS`, `…COMPLETE_SILENCE_LENGTH_MILLIS`) still ended after 12–36 s of silence with a sound each time, which is why the audio-source type is used. If the recogniser ignores or rejects segmented sessions, the listener switches to the fallback.
  - **Quiet restarts (Android 12 and below, or no segmented support)**: one session per phrase, restarted after each result and after silence. It asks for long silence timeouts (`EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS` 15 s, complete/possibly-complete silence 2 s; many recognisers ignore them) and mutes only the notification stream, which the recogniser's sound plays on, for under 2 s around each restart. It never mutes while a confirmation is being spoken and always unmutes: after the timeout, on stop and release, and before an uncaught exception. A flag saved before muting lets the next launch unmute if the process was killed mid-mute.
  - Silence, no-match, busy, client, audio and other transient errors restart silently with a capped backoff (0.5 s doubling to 5 s) and no visible change. Only a revoked microphone permission, a missing recogniser, or three network/server/language failures in a row (no offline model) switch voice scoring off with a message. `parseScoreCommand` (pure common Kotlin) picks the first alternative that parses. Sides are "A"/"B" ("side B", "team A", "player B"), the default "Player 1"/"Player 2" or "P1"–"P4" labels while a name is blank, or any name from Edit names (either partner in doubles). Names allow small mis-hearings (≤1 edit up to 5 letters, ≤2 for longer; 1–2 letter names must match exactly), and anything ambiguous (no side, both sides, a name that fits both sides) changes nothing. Commands run through `ScorekeepingViewModel` exactly like taps, so deuce, caps, game/match completion, doubles rotation, undo and match saving are unchanged. When "Speak the new score" is on (default), `TextToSpeechSpeaker` reads the result without closing the session; results that arrive while it speaks and for 1.5 s afterwards are ignored, so the app never scores its own voice (on a Pixel 7 the echo of a confirmation arrived 1.1–1.2 s after speech ended). The switch is kept in `ScorekeepingViewModel`, so it survives rotation and leaving and returning to Scorekeeping; a lifecycle observer stops the microphone on `ON_STOP` and resumes it on `ON_START`, and leaving the screen releases the recogniser. A finished game or match doesn't stop listening: point commands say the match is over, while "undo" and "what's the score" still work. While the switch is on, `KeepScreenOn()` holds `FLAG_KEEP_SCREEN_ON` on the window (no wake lock or extra permission). iOS shows "Voice scoring is available on Android".
- **Single on-device profile**: there are no accounts. `SettingsRepository` stores one set of settings. On the first launch after upgrading from a build that had accounts, it keeps one profile's settings (a single account's, or an onboarded one if there were several) and removes the old per-account keys. Form videos are all listed, and the old encrypted account record is deleted at startup (`removeLegacyAccountRecord`). **Reset all app data** in Settings erases history, matches, training plans, presets, patterns, bookmarks, the tutorial cache, form videos and settings, then returns to onboarding.
- **Navigation**: startup shows onboarding on the first launch (or after a reset) and Today otherwise. There are five tabs: **Today, Train, Match, Learn, You**. They are a Material 3 `NavigationBar` at the bottom, or a `NavigationRail` at the side in windows at least 600 dp wide and on phones turned sideways (`WindowShape`). Google's own default keeps the bottom bar on a sideways phone, but there it would hide much of the court.
  - `AppNavigator` holds the whole state, the current tab plus a stack of open sub-screens for each tab, as plain data with no UI. `App.kt` shows what it says, and `AppScreens.kt` turns each destination into a screen. The state is saved, so it survives Android closing the app in the background.
  - Each tab keeps its sub-screen, scroll position and opened cards while another tab is on show (`KeepingPlaces`), until the sub-screen is closed. Tapping the tab you are on goes to its first screen, then to the top of it. The pattern builder asks before losing changes.
  - **Back** goes up within the tab, then to Today, and leaves the app from Today. A page opened from another tab, such as Progress from Today, goes back to where it was tapped. During a drill the first Back pauses, the second ends the drill and shows its summary, and Back from the summary returns to drill setup.
  - The tabs make way for a running drill, its summary, a whole training plan session and the full-screen scoreboard.
  - The daily and training plan reminders open Today, and the running drill's notification opens Train (`TabIntents`). While a drill is on screen, it comes before a reminder.

## Drill calls and pocket mode

- **One engine, outside the screen.** `DrillSessionController` (common code, one per app process) owns the drill loop, timers, motion sensing and history saving. `FootworkViewModel` is a thin adapter over it, so closing or rotating the screen doesn't touch a running drill. `DrillTiming` holds all the timing rules as pure, tested functions.
- **Cue styles** (Settings → Drill calls, or Train → Calls): **Beep**, **Corner names** ("Front left", "Back right") and **Numbers** (1 front left, 2 front right, 3 middle left, 4 middle right, 5 back left, 6 back right). New players start on Corner names, so the phone can go in a pocket from the first drill; anyone who used the app before keeps their style (`SettingsStore.completeOnboarding`). Fake cues are spoken too: the fake corner, then the real one.
- **Fake cues look real.** On screen a fake has the same colour, rep count and (with shots on) a shot line as the call that follows it, so players learn to recover instead of spotting it. **Show which are fake** (under Fake cues, off by default) turns the arrow red with a question mark, for learning them.
- **No live speech during a drill.** `PlatformDrillSounds` (Android) renders each phrase once with `TextToSpeech.synthesizeToFile`, trims the silence (`WavClip`), stores it in `cacheDir/spoken_cues/` per voice and language, and plays it with `SoundPool`. A changed voice or language renders a new set. If rendering isn't possible, the drill uses beeps and says so once. Calls are in English: the phone's default voice if it is English, otherwise an English one.
- **Call shots** (off by default) adds a stroke to each corner: "Back left, smash" aloud, and the stroke under the arrow. In a pattern it is the shot set on the step. In a random drill it is picked from the shots that suit the corner (`ShotType.forCorner`): clear, drop or smash at the back, drive or block in the middle, and net shot, lift, push or kill at the front. Aloud, a fake names only its corner, because the real call comes before a shot could be heard. Shot clips are rendered only once the option is on. If a shot clip isn't ready, the plain corner call is used.
- **Playing hand and corner labels** (Settings → Drill calls): corners can be named Left / Right (default) or Forehand / Backhand, on screen and aloud. The forehand side follows the playing hand. History is stored by corner, so changing this relabels old sessions too; the CSV export always says left and right.
- **Calls that don't fit.** Each clip's length is measured. If one is longer than the gap minus 150 ms, Footwork setup warns and suggests Numbers or a slower pace.
- **Left/right ear** (off by default) plays left-side corners in the left ear and right-side corners in the right. Group mode ignores it.
- **Every drill is kept.** A drill that is ended by hand is summed up and saved like a finished one, as long as it has at least one rep, so Endless drills reach the history, the streak and the weekly figures too. It is stored with the sets it really played and the time it stopped; ended from a pause, that is when the pause began. Session details say when a goal wasn't reached (`TrainingSessionDetail.endedEarly`). Resetting the app's data saves nothing.
- **Countdown.** Start counts down 5 seconds (3 to 10 in Settings → Drill calls or Train → Calls), so there is time to pocket the phone and reach base before the first call. The last 5 seconds are counted aloud with Corner names, and ticked with Beep and Numbers, where "three, two, one" would sound like corners. Carrying on after a pause, or skipping a rest, counts 3 seconds. A rest that runs out goes straight into the next set. The countdown isn't part of the active time, the set's clock or the movement figures.
- **Split-step tick** (off by default): a short tick 150–400 ms (default 250) before each call, fake or real. It never changes the pace: on short gaps the lead shrinks, and the tick is skipped if less than 150 ms would fit.
- **Pocket mode (Android).** `DrillService`, a `mediaPlayback` foreground service, runs while a drill is running or paused. Its notification shows the set and rep, with Pause/Resume and End. For drills with an end (reps or time, not Endless) it also has a progress bar with a part for each set, and asks to be a [Live Update](https://developer.android.com/develop/ui/views/notifications/live-update): recent versions of Android 16 then show a chip such as "12/20" in the status bar and pin it to the lock screen. A partial wake lock is held only while the drill is running. It has a 2-minute timeout that cues and rest ticks renew, so a stalled drill can't keep the phone awake. A drill left running for 3 hours pauses itself. Swiping the app away from Recents ends the drill, and saves it.
  - The service starts with the drill, while the app is on screen, and stays up through pauses. Android 17 silently blocks background sound for apps targeting API 37 unless a foreground service was started that way ([background audio hardening](https://developer.android.com/about/versions/17/changes/bg-audio)).
- **Music.** Each spoken call briefly takes transient "may duck" audio focus, so other apps' music dips and comes straight back. "Lower music during calls" turns this off. Beeps and ticks never duck.
- **Group mode** turns off the movement sensor, speed figures and reaction times. Bluetooth speakers add a short delay.
- **Keep screen on during drills** is on by default.
- **iOS** has beeps only, and says spoken calls and screen-off drills are Android only.

**Before release:** Play Console needs a foreground service declaration for `mediaPlayback` (App content → Foreground service permissions), with a description and a short video of the feature.

## Reaction times and Smart mode

**Every figure is an estimate.** Keep the phone in a snug pocket or an armband; a loose phone moves late, or by itself.

- **What is timed.** From the cue to the first movement. The cue is the moment a spoken call is played, or the arrow appearing in Beep mode. Android doesn't tell the app when a sound leaves the speaker, so that small, steady delay is included.
- **Start of a move.** `ReactionTime.kt`: linear acceleration of 1.5 m/s² or more for at least 2 samples in a row, after the player has been settled (under 1.0 m/s² for 100 ms). All limits are named constants in `ReactionRules`, ready to tune on real data.
- **What counts.** A reaction is valid from 100 ms after the cue to 1.5 s, or to the next cue if that is sooner. Under 100 ms is "started too early"; a settled player who doesn't move in time is a miss.
- **What is left out.** Cues that can't be judged count as nothing: the player was still moving when the cue came, the sensor paused for over 100 ms, or the drill was paused or ended first. At a fast pace, or when landing a split step on the call, many cues are left out this way.
- **Fake cues.** Starting to move during a fake counts as fooled.
- **Not recorded** when drill sound goes to Bluetooth (unknown delay; checked at every set and at the end) or in group mode. The summary says which. Before Android 13 the app can only see that a Bluetooth audio device is connected.
- **Stored** per drill: median, best, valid, early and missed counts, per-corner medians, and fakes shown and fooled. They are in backups, the CSV export and result cards.
- **Smart** (Footwork setup, random drills with at least 3 corners) goes by average movement speed, not reaction time, so it also works with Bluetooth sound. A corner's share of cues is in inverse proportion to its average speed against the average of it and the corner opposite, between half and twice an even share (at most 45%), and no corner comes twice in a row. Middle corners are a shorter move with a lower speed, so held against all corners they would nearly always look weak. A corner whose opposite isn't in the drill, or a pair the player hardly moves to, is held against the whole drill. A call you don't move for counts as 0 m/s here (the averages on screen leave it out), so a corner you never get to is called more. It uses the drill in progress once every chosen corner has been called 5 times, and adds the last 10 drills with measured moves until then; with fewer than 5 calls per corner in all, it plays evenly. It isn't saved in presets. "Train this corner" and patterns take priority over it. Code: `SmartCues.kt`.

## Training plans

- **Content.** `TrainingPlans.kt`: four weeks with up to four sessions each. A player who picks fewer days gets the first ones, which matter most. Every week has the same sessions; what changes is how hard they are for this player. The plans are in code, not the database, so an update can correct one.
- **Two things adapt**, both only between sessions: the **pace** (seconds between calls, within limits for each plan) and each session's **step** (0 to 3: reps, random timing and fake calls).
- **Speed.** After a session, the average speed to each corner is compared with the player's usual speed there over the 10 drills before it (`KeepUp`). A call they didn't move for counts as 0 m/s, and calls after a fake are left out. A corner with fewer than 5 earlier moves has no usual speed yet, so there only missed calls count. Reaction time is never used.
- **"How did it feel?"** is asked after every session. Speed alone never makes a plan faster: a player at their usual speed every time would otherwise be pushed to the fastest pace within weeks.

  | Speed against usual | Too easy | About right, or no answer | Too hard |
  |---|---|---|---|
  | 110% or more | 0.2 s faster | same | 0.1 s slower |
  | 95 to 110% | 0.1 s faster | same | 0.1 s slower |
  | 85 to 95% | same | same | 0.1 s slower |
  | 70 to 85% | 0.1 s slower | 0.1 s slower | 0.1 s slower |
  | Under 70% | 0.2 s slower | 0.2 s slower | 0.2 s slower |
  | Not measured | 0.1 s faster | same | 0.1 s slower |

  "Not measured" is fewer than 20 calls to judge, or under 30% of the usual speed (the phone probably wasn't on the player). The player can also change the next pace by hand.
- **Steps.** A session goes up a step for its next week when it was completed at 85% or more, or unmeasured and not "too hard". Under 70%, or ended early, takes it down one. "Too hard" never earns a step. A step that would make a session longer than 30 minutes waits.
- The percentages are in `PlanRules`. They are starting values that haven't been tuned on real drills.
- **Missed days** change nothing: the next session waits for the next chosen day (`PlanSchedule`). A session ended early comes up again. One plan is active at a time; starting another stops it.
- **Running a session.** `PlanSessionRunner` goes through warm-up, drills, cool-down and summary. `DrillSessionController.startBlocks` plays the drills as one run, so it also works with the screen off. Each drill is saved to the training history as usual, and the plan's record points to them by finish time, because a restored backup gives rows new ids. The session is recorded when its drills end, so closing the app during the cool-down loses nothing.
- **One session, one workout.** The drills keep their own rows, but `PlanWorkouts` groups them wherever the history is shown or counted: Training History and Recent activity list the session by name, Today and Progress count it once, Health Connect gets one workout, and the summary and the session's page (`PlanWorkoutScreen`) share one card. The page lists each drill. Deleting it deletes its drills, not the place in the plan.
- **One goal, one reminder.** The set-up offers to set the weekly goal to the plan's days and to turn the daily reminder off (`PlanFit`), and does so when the plan starts. Both are on by default, except that a goal above the plan's days isn't lowered unasked. **Days and reminder** offers the same later, off unless more days were picked.
- **Safety.** A line above **Start plan** says to stop if something hurts and to ask a doctor first with an injury or a health condition. About says it too.
- **Tuning.** `plan-sessions.csv` in the CSV export has everything the plans adapt by, so the percentages can be tuned on real sessions.
- **Reminder.** One notification at the chosen time on the chosen days, not on a day that already had a session. It is worked out from local time, so it stays at that time when the clocks change. `TrainingPlanSession.startReminders` sets it again whenever the stored plan changes, also after a restore. It can arrive a little late, like the daily one, because the app doesn't use exact alarms.

## Drill patterns and sharing

- **Cue sources.** `CueSource` decides what each cue is: `RandomCues` (the original behaviour, with exactly the same picks for the same seed), `WeightedCues` (random, favouring a focus corner) or `PatternCues` (in order, looping). Fake cues and corner choices apply to random drills only.
- **Running a pattern.** Pace, timing variance, sets, reps or time and rests work as in any drill. Each set starts from step 1, and a pause carries on from the next step.
- **Built-in patterns** (`BuiltInPatterns.kt`): Front–back straight, Front–back diagonal, Side-to-side defence, Four corners clockwise, Four corners anticlockwise, Diagonal X, Smash and rush the net, and Clear, drop, net. They are in code, not the database, so an update can correct one. **Copy and edit** makes an own copy.
- **Pattern builder.** Tap corners on a court to add steps, choose a shot per step, and play an animated preview. The step list under the court does everything without the court: Add step, Move up, Move down, Delete and the shot. Each control has a TalkBack label. A pattern has 1–60 steps and a name of up to 40 characters, and leaving with unsaved changes asks first.
- **Share codes** (`DrillShare.kt`): `BB1:` followed by Base64URL of a small versioned JSON object, for a pattern or a preset. **Share** opens the share sheet with a one-line explanation, copies the code, or shows it as a QR code. The QR code is drawn on the phone ([qrose](https://github.com/alexzhirkevich/qrose)), with no network.
- **Importing.** Paste a message or code, accept the offer when a code is on the clipboard (read only while the Import screen is open), or scan a QR code. Scanning uses Google's code scanner in Play services, so the app has no camera permission; Play services downloads the scanner once.
- **Imports are untrusted.** Length, version, names, step count, corners, shots and every number are checked, and unknown fields are refused, with a message saying what is wrong. A preview is shown before anything is saved. A name already in use becomes "Name (2)"; nothing is overwritten.
- **iOS** can copy and paste codes and show QR codes. The share sheet and scanner are Android only.

## Health Connect

- **What is written.** One `ExerciseSessionRecord` (`EXERCISE_TYPE_BADMINTON`) per finished drill, training plan session or match, titled "Footwork drill", "Footwork session" or "Badminton match", with start and end times and the zone offset in force at each. Names, scores and speeds are never included. The only permission is `android.permission.health.WRITE_EXERCISE`.
- **Times.** The database stores when a drill finished and when a match was saved, not when they started. `HealthConnect` watches the drill engine from outside and `ScorekeepingViewModel` notes the first and last rally, so new workouts have real times. A match starts at the end of its first rally. Older ones get an estimated start, and their note says "Start time estimated". A game added to a match more than an hour later is its own workout. A training plan session runs from the start of its first drill to the end of its last; its drills wait until it is over, so they aren't first written one by one.
- **No duplicates.** Record IDs are `drill-<finish time>`, `plan-<finish time>` and `match-<first save time>` (`-2`, `-3` for later sittings), not database row IDs: row IDs restart after a reinstall and are renumbered by a restore, which would overwrite the wrong workout. An estimate has version 0, so it never replaces a recorded time.
- **Syncing.** `HealthSync` compares the history with what it already wrote, after every change and at app start. It retries after 10 s, 1 min and 5 min, then at the next change or launch. Deleting a drill or match, or **Reset all app data**, deletes the records too, even with the switch off (as long as the permission is still allowed). Turning the switch off keeps what was written.
- **State** (the switch, play times and record IDs) is in its own preferences file and isn't in the automatic backup, so a new phone starts with the switch off.
- **Android versions.** On Android 14+ Health Connect is built in. On Android 9–13 it is an app, and the switch offers to install or update it. The library needs API 26, but `minSdk` stays 24: the manifest overrides the library's minimum and nothing calls it on older versions, where Settings says it isn't available.
- **Privacy screen.** `HealthPrivacyActivity` opens from Health Connect's permission screen (through an activity alias on Android 14+). It summarises the Health Connect part of the privacy policy and links to the full one.

**Before release:** complete the **Health apps declaration** in Play Console (App content), declaring write access to exercise. See `docs/release-checklist.md`.

## Video review

Opening a clip in My Form Videos shows the video with its tools below (beside it in landscape). iOS has no clip playback yet, so the tools are Android only.

- **Player.** `ExoClipPlayer` wraps Media3 ExoPlayer (it replaced `MediaPlayer`, which can't step by frame or seek exactly on Android 7). `EncryptedClipMediaSource`, a custom Media3 `DataSource`, reads through `EncryptedClipReader`, which decrypts one 256 KB chunk at a time. Decrypted video exists only in memory: no Media3 cache is configured. ExoPlayer's buffer is capped at 32 MB (16 MB per clip when comparing) because its default can pass 100 MB. Going to the background stops the player and frees the decoder.
- **Speed.** 0.1×, 0.25×, 0.5× and 1×. Sound plays at 1× only; below that the sound track is switched off, so stretching it costs nothing.
- **Frames.** A step goes to the next or previous real frame, not a fixed time jump. Forward steps use the timestamp of the frame on screen, so they are exact even where the camera skipped frames. Backward steps use the clip's average frame rate, so where a phone recorded unevenly one can land a frame off. The frame number is worked out from the average rate too. The maths is in `FrameTiming.kt`.
- **Drawings and notes.** Drawings belong to the frame they were made on and show whenever that frame is on screen; the list under the video jumps to each one. Points are stored as fractions of the picture, so they fit any screen size and stay in place when mirrored. Every line has a black edge, and high-contrast mode uses purer shades and thicker lines. Changes are saved as they are made, inside the encrypted clip index (`PracticeClip.review`).
- **Storage format.** `ClipReviewCodec` writes `{"version":1,"drawings":[…],"notes":[…]}`. A review from a newer version, or a damaged one, is locked with a message instead of being overwritten, and can't make the clip list unreadable. Form-video exports carry drawings and notes too (inside the password-encrypted file); importing never changes a clip that is already on the phone, including its drawings.
- **Share still.** After a warning that the picture isn't encrypted, the frame and its drawings are saved as a JPEG in `cacheDir/shared_stills/` and offered through the share sheet with a one-off read permission. The app keeps at most the latest still: it is deleted when the next one is made, when a clip is next opened, and by Reset all app data.
- **Compare.** Each clip gets a sync point, such as the hit. `PairedPlayback` plays the part both clips have: the second clip follows the first, with its speed nudged by up to 10% if it drifts by more than half a frame, and both wait if either stalls. Pausing lines both up exactly. Each clip mirrors separately, and comparisons are silent.
- **Phones that can't decode two videos.** The comparison starts as, or switches to, **One after the other** (`SequentialPlayback`: the same stretch of each clip in turn) when the phone is low on memory, reports a single decoder, or a decoder fails. If many frames are dropped, or the clips keep losing each other, it suggests that layout instead.

## Automatic backup

Android Auto Backup (Google backup) does the work; the app has no backup settings to manage.

**What is backed up.** Only `filesDir/auto_backup/`, which holds a consistent snapshot the app keeps up to date:

```
auto_backup/snapshot.json   formatVersion (7; formats 1 to 6 still import), schemaVersion, createdAtMillis, appVersion, onboarded,
                            counts {drills, matches, presets, bookmarks, patterns, plans},
                            data {drills, matches (incl. editedAtMillis), presets, bookmarks, patterns, plans (with their sessions)}   (same JSON as a .bbbackup's data.json)
auto_backup/settings.json   player name, skill level, weekly goal, budget, audio cues, reminders, theme,
                            high contrast, text scale, spoken voice confirmations, Progress range,
                            interval and end-change prompts, drill call options (same JSON as its settings.json)
auto_backup/unrestored/     a copy of a snapshot that couldn't be imported (only if that happened)
auto_backup/staging/        temp files while writing (excluded)
```

**What is not backed up.** The live database (`badminton.db` and its `-wal`/`-shm` files: a copy taken mid-write could be inconsistent, so the snapshot is used instead), all SharedPreferences (settings travel inside the snapshot), `practice_clips/` (form videos encrypted with this phone's Keystore key, unreadable on another phone), caches, the YouTube tutorial cache and any leftover credential files. `res/xml/data_extraction_rules.xml` (Android 12+, `<cloud-backup>` and `<device-transfer>`) and `res/xml/backup_rules.xml` (Android 11 and below) include only `auto_backup/`, so everything else is excluded.

**Encryption.** Cloud backup uses `disableIfNoEncryptionCapabilities="true"` (Android 12+) and `requireFlags="clientSideEncryption"` (Android 9–11): Google only uploads the backup when it can encrypt it end to end with the phone's screen lock. With no screen lock, nothing is uploaded. Google backup must also be turned on in the phone's Settings.

**Size.** Auto Backup stores at most 25 MB per app. The snapshot is plain JSON with no videos (a few hundred KB even for years of history), and the app logs a warning (`AutoBackup` tag) if it ever passes 10 MB.

**When the snapshot is refreshed.** Off the main thread, after any change to drills, matches, training plans, presets, patterns, bookmarks or backed-up settings (observed through SQLDelight and settings flows). Changes are coalesced: the first write comes ~2 s after a change, then at most once every 30 s. Any pending change is written when the app goes to the background, and a WorkManager job refreshes it once a day as a safety net. Each file is written atomically (temp file in `staging/`, `fsync`, rename), so a crash never leaves a half-written snapshot. After each write the app calls `BackupManager.dataChanged()`. "Reset all app data" rewrites the snapshot straight away, so a relaunch can't bring erased data back.

**Restore on install.** Auto Backup puts the files back before the app first runs. On the first launch of an install (behind a brief loading screen, before onboarding) the app imports the snapshot only if **the database has no user data** and the snapshot is valid. Later launches leave it alone, because by then it is the app's own copy:
- Checked first: both files present and parseable, format version, schema version, and that the counts match the rows (a partial file fails).
- All rows go in **one SQLDelight transaction**, which re-checks that the database is still empty. Settings and "onboarding done" are applied only after it commits. Then Today opens with the restored name and skill level, and a message says e.g. "Welcome back: restored 42 drills and 7 matches from your Google backup. Form videos aren't included in automatic backups." It shows once per install, and only when something was restored. The marker for this (`restore_checked`) is in SharedPreferences, which aren't backed up, so only deleting the app resets it; "Reset all app data" doesn't.
- Any failure rolls the transaction back (no partial data), keeps the snapshot (and a copy in `unrestored/`), and onboarding runs as normal. The app never crashes over a bad snapshot.
- An older schema imports with defaults for missing fields. A newer format or schema (the app is older than the data) is skipped with a log message; the copy in `unrestored/` is retried at later launches, so it comes back once the app is updated (if there is still no user data).
- If the database already has data, the live data wins and the snapshot is simply overwritten by the next refresh.
- Nothing is written to the snapshot until this check has run, so a fresh install can't overwrite the restored snapshot first.

Code: `AutoBackup.kt` (shared: format, checks, throttle, restore status), `AutoBackupStore.kt` (Android: files, snapshot writer, restore), `AutoBackup.android.kt` (Android: startup, change observers, WorkManager `AutoBackupWorker`, `BackupManager`).

## Exporting form videos (optional)

Form videos aren't in the automatic backup. To move them to another phone, **Settings → Backup → Export form videos** saves a password-encrypted `.bbbackup` file (the videos plus the training data) anywhere the system file picker reaches, and **Import form videos** on the other phone adds what isn't there yet (merge only: nothing is deleted and settings don't change). Everything goes through the Storage Access Framework, so no storage permission is needed.

- **Export**: asks for a password (twice, show/hide toggle, warning that it can't be recovered), then a location. The work runs on `Dispatchers.IO` with a step + percentage progress dialog and **Cancel**. A cancelled or failed export deletes the partial file.
- **Import**: pick the file, enter the password. The whole file is decrypted and checked first (header, every chunk, ZIP CRCs, JSON, format version), and its videos are re-encrypted into a staging folder for this phone's Keystore. Then it merges: drills match on `completedAtMillis` + goal mode, sets, reps and zones; matches on creation time + the four player names; presets on name + settings and patterns on name + steps (a clash becomes "Name (2)"); bookmarks on section ID; videos on clip ID. All rows go in one SQLDelight transaction with the staged videos moved into place as its last step; any failure rolls everything back.
- **Export history as CSV**: one ZIP (`BadmintonBuddy-history-YYYY-MM-DD.zip`) with `drills.csv`, `plan-sessions.csv` and `matches.csv`. `plan-sessions.csv` has a row for each session of a training plan: plan, week, session, result, step, pace, speed against usual, how it felt, and its drills' totals. `drills.csv` says which session a drill belongs to. Readable headers, ISO-8601 local date-times, speeds in m/s to one decimal, RFC 4180 quoting, a UTF-8 BOM, and a `'` prefix on any cell starting with `=`, `+`, `-`, `@`, tab or CR (formula-injection guard).

**File format** (`.bbbackup`):

```
header (plain, authenticated):  "BBBK" | container version u16 | PBKDF2 iterations u32 | salt length u8 | salt | chunk size u32
body: AES-256-GCM chunks, each IV(12) + ciphertext + tag(16), AAD = header + chunk index (u64) + is-last (u8)
plaintext = ZIP (stored entries):
  manifest.json     format version, app version, DB schema version, creation time, item counts, includesVideos
  settings.json     player name, skill level, weekly goal, budget, audio cues, reminders, theme, high contrast, text scale, spoken voice confirmations, Progress range
  data.json         drills (with session details, per-direction speeds and reaction times), matches, presets, bookmarks, patterns, training plans; named JSON fields, all with defaults
  clips/index.json  id, title, tag, date, size, Recorded/Uploaded, drawings and notes   (only with videos)
  clips/<id>.mp4    the video                                       (only with videos)
```

Code: `BackupModels.kt`, `BackupCrypto.kt`, `BackupZip.kt`, `BackupArchive.kt`, `BackupRestore.kt`, `HistoryCsv.kt`, `BackupUi.kt` (shared); `Backup.android.kt`, `BackupSection.android.kt`, plus the backup functions in `PracticeClipStore.android.kt`; `Backup.ios.kt` (stub).

## Security and privacy

- **Result cards** are written to `cacheDir/result_cards/` and shared through the non-exported `FileProvider`, which grants read access to that one image. The receiving app may read it after the share sheet closes, so files are deleted once they are ten minutes old: by a timer, at the next share or at the next app start.
- **No personal account data**: the app collects no email address or password. The player name is optional.
- **Practice clips**: stored only in `filesDir/practice_clips/`, never in the gallery or shared storage. Each file is encrypted in 256 KB AES-256-GCM chunks with a random per-clip key, and only that key is encrypted with a Keystore key (envelope encryption). This keeps playback fast, while the file still can't be decrypted without the device's Keystore. The per-clip key is held in app memory while a clip is being saved or played. Each chunk is bound to its position, so a tampered or cut-short file fails to play. Playback decrypts in memory, so no unencrypted copy is written to disk. The clip list (titles, tags, dates, drawings and notes) is encrypted too. The one exception is **Share still**, which writes a single unencrypted picture to the app's cache after a warning (see [Video review](#video-review)).
- **System backup covers the snapshot only**: `android:allowBackup="true"`, but the backup rules include only `filesDir/auto_backup/` (see Automatic backup). Cloud copies are end-to-end encrypted by Google with the screen lock, and aren't uploaded at all without one. Keystore-encrypted form videos, the live database, preferences and caches are never backed up.
- **Form-video exports (`.bbbackup`)**: encrypted with a password the user chooses (8+ characters, entered twice), never with the Keystore, so a new phone can open them. The key is PBKDF2-HMAC-SHA256 (600,000 iterations, random 16-byte salt, derived off the main thread with cryptography-kotlin) → AES-256-GCM. The file is written in 256 KB chunks like form videos, each with a random IV and AAD = header + chunk index + is-last flag, so a wrong password, edited byte, reordered or missing chunk, or a truncated file is rejected ("Wrong password or damaged file.") before anything changes. The password is never stored; **a forgotten password means the backup can't be recovered**. Videos are decrypted chunk by chunk straight into the encrypted backup stream, and on restore re-encrypted with the new phone's Keystore-wrapped keys; no plaintext touches disk. Backups don't include the YouTube cache, Keystore material, onboarding state or any leftover account data. CSV exports are plain text by design (no passwords or videos).
- **Not encrypted**: the SQLDelight training database (drill history, training plans, presets, patterns, bookmarks, video cache) is app-private SQLite but not encrypted. Settings such as player name and skill level are stored in plain app-private preferences.
- **Voice scoring**: the microphone is used only while voice scoring is on or after the mic button is tapped, and only while the Scorekeeping screen is visible. Listening stops when you switch it off, leave the screen, or the app goes to the background (including the screen being turned off); it resumes when you come back with the switch still on. The app never listens in the background. Audio goes only to the speech recogniser to recognise score commands and is never recorded or saved by the app. Offline/on-device recognition is requested; on devices without it, the system speech service (usually Google) may process audio online under its own privacy terms.
- **Permissions**: internet, network state (to detect offline mode for tutorials), notifications (asked at runtime), Live Updates (granted at install), boot-completed (to restore reminders), foreground service (media playback) and wake lock (both only for a drill in progress), and microphone (`RECORD_AUDIO`, asked at runtime only when you turn voice scoring on, after an explanation; denying it leaves tap scoring unchanged). There is no `CAMERA` permission, because recording is done by the system camera app and QR codes are scanned by Google Play services.
- **Drill sharing**: a code holds only the drill (name, description, steps or preset settings), never history or the player name. It leaves the phone only when you share, copy or show it.

## Progress

All the maths is in `ProgressStats.kt` (pure common Kotlin, unit-tested). The screen is `ProgressScreen.kt`, and the charts are drawn with Compose `Canvas` in `ProgressCharts.kt` (no chart library).

- **Data.** `DrillHistoryRepository.observeProgressData(from)` loads, off the main thread:
  - drills and matches from the start of the range, through date-range queries (`selectDrillsSince`, `selectMatchesUpdatedSince`) that use the existing `(ownerEmail, time)` indexes;
  - every drill and match time, for streaks.

  It re-emits after any drill or match is saved, so the screen is up to date when you come back from one.
- **Weeks and days are local.** Weeks start on Monday. Each timestamp uses the UTC offset in force at that moment (`localUtcOffsetMillisAt`), so sessions stay on the right day across clock changes.
- **Like for like** (`LikeForLike`). A step to the net and a run to the back reach different speeds, so a different mix of corners could look like progress. Speeds are only compared between drills to the same corners, or corner by corner.
- **Speed trend.** One for each set of corners, with a choice between them (up to 4) when there is more than one; the one with the most weeks comes first. For each week: the mean of the session average speeds, and the best top speed. Only drills with the motion sensor on and a measured average count. Weeks without one are gaps (the line breaks), never zeros.
- **Reaction time.** For each week, the mean of the session medians. Lower is quicker.
- **Moves per minute.** For each week, the mean over drills that recorded it (sensor on, at least 10 s active, above zero).
- **Corners.** Per-direction speeds are averaged per corner over the range, weighted by moves.
  - Only speed is compared. Reaction times are shown in the table and the trend, and decide nothing.
  - Each corner is compared only with the one opposite: left with right at the same depth. The weakest is the one furthest behind, in percent.
  - A pair is compared once both corners have at least **5 moves over 3 drills**.
  - A gap under 5% (`MIN_CORNER_GAP`, a starting value not tuned on real drills) doesn't count. If two corners are equally far behind, or left and right are about equal, none is named.
  - **Train this corner** starts the Quick Start drill on all six corners, at the pace of your last drill, with that corner favoured.
- **Focus drill.** `DrillConfig.focusDirection` defaults to null, so presets and existing drills are unchanged.
  - `DrillRules.nextDirection` sends about 40% of true cues to the focus corner and spreads the rest evenly.
  - The no-immediate-repeat rule still applies, which caps any one corner at 50%.
  - Footwork setup shows the focus with **Clear focus**. Changing corners or loading a preset clears it.
- **Consistency.**
  - Weekly goal: days with a drill or a match, Monday to Sunday, out of 1 to 7 (**Settings › Player**, 3 by default). Rest days don't break it, unlike the streak. "Weeks in a row" holds earlier weeks to today's goal, and this week counts once it is met (`WeeklyGoal`).
  - Sessions and matches this week (Monday to now). A session is a drill, or a training plan session with all its drills.
  - Current streak: consecutive local days with a drill or match. It still counts if the last one was yesterday.
  - Longest streak (all time).
  - Sessions, reps and active minutes in the range. Older summary-only drills have no active time, and a continued match only records the day it started and the day it was last played.
- **Matches.**
  - Matches have no "this is me" field, so your side is the one where a player's name matches your player name in Settings (ignoring case and spaces).
  - Matches where the name is blank, on neither side or on both aren't counted, and the screen says how many were left out.
  - Win rate is grouped by the month the last game was played. Level series and unfinished matches are excluded.
  - Per-opponent records reuse the head-to-head grouping and appear from 3 finished matches against the same opponent.
- **Headline.** Compares average speed over this week and the 3 before with the 4 weeks before that. Only corners with at least 5 measured moves in both periods count, each the same however often it was called. It only appears when both periods have at least 3 drills with a measured speed, and a corner in common. A finished plan's speed change is worked out the same way.
- **Accessibility.**
  - Every chart has a TalkBack summary ("Average speed, last 12 weeks: rose from 2.1 to 2.6 m/s; best week 17 Nov.") and a **Show as table** toggle with the same numbers.
  - Charts use the theme's colours, so they follow dark and high-contrast modes, and they grow with the text size.
  - Colour is never the only cue: top speed is a dashed line with square markers, average is a solid line with dots, and the weakest corner's bar is also hatched and labelled "(weakest)".
  - With fewer than 2 weeks of data, a chart shows a short hint instead.

## Accessibility

- Settings for the theme (**System**, the default, follows the phone's dark mode; **Light** and **Dark** don't), high contrast, and text size: a slider that snaps to 0.2× steps from 0.8× to 2×, with tick marks, and resizes the app live while dragged. The tab labels are always shown and stay on one line at any size (they shrink just enough to fit); TalkBack reads each tab's name and whether it is selected.
- Progress charts have TalkBack summaries, a "Show as table" alternative, and markers and line styles so colour is never the only cue (see [Progress](#progress)).
- Content descriptions and state descriptions on interactive controls for TalkBack, including court zones, bookmark buttons (which name the video, category or equipment advice they save), technique video cards ("Play video"), form-video cards ("Open form video …") and the written guide's expand icon.
- Video review controls are large and labelled; the speed, loop and position are announced to TalkBack when they change (the position only while paused). The fine-scrub ruler is hidden from TalkBack because the one-frame buttons do the same job. Drawing needs touch, but notes don't.
- One tap on Today starts today's session or a Quick start drill, for users who don't want to configure a drill.
- At large text sizes, things that sit side by side go under each other, and menus and sheets follow the app's own text size.
- Drills work without audio (visual and haptic cues), or without looking (Android): spoken calls cover every corner, set change, rest, pause and the finish. While they are on, the drill screen makes no TalkBack announcements of its own, so nothing is read twice.
- Warm-Up timers can run hands-free.
- Built-in text-to-speech: a "Read Aloud" / "Stop Reading" button on text-heavy views (the Equipment Guide recommendation, Badminton Rules, and the offline Technique written guides), via the `expect/actual` `TextToSpeechSpeaker` adapter (Android `TextToSpeech`; on iOS it is currently a no-op and the button is hidden). Playback stops automatically when you leave the screen, when the app goes to the background, or when the equipment selection changes.

## Setup

1. Install Android Studio (with the KMP plugin), JDK 17+, and Xcode for iOS.
2. Add your YouTube Data API v3 key to `~/.gradle/gradle.properties`, which keeps the key out of version control. The project-level `gradle.properties` also works but should not be committed with a key.
   ```properties
   YOUTUBE_API_KEY=your_api_key_here
   ```
   If the key is missing, the app still builds, but technique video search won't work. Previously cached videos are still listed (and play when online); with nothing cached, each category shows an internet-required notice and its written technique guide. No fallback videos are bundled.

## Build & test (Windows; use `./gradlew` on macOS/Linux)

| Task | Command |
|---|---|
| Run shared tests (Android host; iOS simulator on macOS only) | `.\gradlew.bat :shared:allTests` |
| Assemble shared module | `.\gradlew.bat :shared:assemble` |
| Build Android debug APK | `.\gradlew.bat :androidApp:assembleDebug` |
| Build Android release bundle (for Play) | `.\gradlew.bat :androidApp:bundleRelease` |
| Build installable release APK (R8, for testing) | `.\gradlew.bat :androidApp:assembleRelease` |
| iOS app | Open `iosApp/` in Xcode and run |

See [TESTING_AND_DEMO.md](./TESTING_AND_DEMO.md) for test coverage, the manual demo checklist and the bugs fixed.

## Release builds

The Play application ID is **`app.badmintonbuddy.android`** and can't change after the first upload. The
Kotlin package and namespace stay `com.example.badmintonbuddy`. Release builds run **R8** (code and
resource shrinking; rules in `androidApp/proguard-rules.pro`), aren't debuggable, and strip `Log.v/d/i`.
Set `versionCode` (raise it by 1 for every upload) and `versionName` in `androidApp/build.gradle.kts`.
Play paperwork is in [`docs/`](./docs): privacy policy, Data safety, store listing and the release checklist.

**Upload key (once).** Create it outside the repository (`*.jks` is git-ignored anyway). `keytool` ships with
the JDK (Android Studio's is `"C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"`):

```powershell
keytool -genkeypair -v -keystore ..\badmintonbuddy-upload.jks -storetype PKCS12 `
  -alias upload -keyalg RSA -keysize 4096 -validity 10000 `
  -dname "CN=Your Name, O=Badminton Buddy, C=GB"
```

It asks for a keystore password (with PKCS12 the key password is the same). Then copy
`keystore.properties.example` to `keystore.properties` in the project root (git-ignored) and fill it in:

```properties
storeFile=../badmintonbuddy-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

**Back up the `.jks` file and both passwords in a password manager** (and keep a copy of the file somewhere
other than this PC). With Play App Signing, Google holds the app signing key, so a lost upload key can be
reset through Play support, but that takes days and blocks updates in the meantime.

For CI, set `BB_KEYSTORE_FILE`, `BB_KEYSTORE_PASSWORD`, `BB_KEY_ALIAS` and `BB_KEY_PASSWORD` instead
(decode the keystore from a secret into a file first). Without `keystore.properties` or those variables,
release builds are **signed with the debug key** and Gradle warns about it. They install and run, but Play
rejects them.

Outputs: `androidApp/build/outputs/bundle/release/Badminton Buddy-release.aab` (upload this) and
`androidApp/build/outputs/apk/release/Badminton Buddy-release.apk` (sideload for testing). Keep
`androidApp/build/outputs/mapping/release/mapping.txt` for each released version.

## Continuous integration

[![CI](https://github.com/Akuto2904/Badminton-Buddy/actions/workflows/ci.yml/badge.svg?branch=no-accounts)](https://github.com/Akuto2904/Badminton-Buddy/actions/workflows/ci.yml)

The badge only shows for people with access, because the repository is private.

[`.github/workflows/ci.yml`](./.github/workflows/ci.yml) runs on every push to `no-accounts`, on pull requests, and on demand (**Actions → CI → Run workflow**). A newer push cancels the run already in progress. On `ubuntu-latest` with JDK 17 it:

1. checks that the Gradle wrapper hasn't been tampered with;
2. runs `./gradlew :shared:testAndroidHostTest`, which covers the common tests and the Android host database tests (iOS targets can't build on Linux, so they are skipped);
3. builds `./gradlew :androidApp:assembleDebug` with no YouTube API key, so video search shows its "API key not configured" state;
4. runs `:androidApp:lintDebug`, which is informational only and never fails the run.

No secrets are needed. There is no iOS job: macOS minutes cost 10 times as much on a private repo. The workflow file explains how to add a manual-only macOS job.

**Downloading the APK:** open the run under the **Actions** tab and scroll to **Artifacts**. Download `badminton-buddy-debug-<short-sha>` (kept for 14 days), unzip it and install `Badminton Buddy-debug.apk`.

**When tests fail:** the same run uploads `test-reports-<short-sha>`. Unzip it and open `reports/tests/testAndroidHostTest/index.html`. That page lists failed tests by class, and each one links to its stack trace and output. The failing step's log also names the test. The lint report is uploaded as `lint-report-<short-sha>`.

## Known limitations and platform scope

- **Android is the primary target.** On iOS, practice-clip recording/upload/playback and video review, the accelerometer, spoken drill calls, screen-off drills, Health Connect and result cards are stubs that explain they are unavailable. The rest of the app is shared.
- **Backup relies on Google backup**: the app has no cloud sync of its own. Training data and settings come back on a new phone or after a reinstall only if Google backup is on and the phone has a screen lock. Auto Backup runs about once a day (when the phone is idle, charging and on Wi-Fi), so the newest changes may not be in it yet. Form videos are never in it; use Export form videos. Backup is Android-only for now. Form-video exports over 4 GB (plain ZIP limit) are refused.
- **Recording depends on the device's camera app.** Devices without a camera or camera app show a message instead of the Record button working.
- **Video search depends on the YouTube API key and its daily quota.** Cached results are listed offline; otherwise the written guides are the offline content.
- **iOS is compile-verified, not runtime-tested.** iOS source compilation is verified through the KMP `commonMain`/`iosMain` target configuration (`:shared:allTests` compiles and runs the common tests for the iOS simulator); runtime execution of the app was tested on Android.
- **Movement speeds are estimates.** A phone accelerometer can't measure speed precisely, especially when the phone rotates in a pocket. The numbers are best for comparing moves and directions within your own sessions, not as absolute measurements. Moves per minute is only shown after at least 10 seconds of active drilling.
- **Reaction times are estimates** too, and depend on how firmly the phone is held. The limits in `ReactionRules` haven't been tuned on real recordings yet.
- **The training database is not encrypted** (see Security and privacy).
- **Voice scoring depends on the phone's speech recogniser.** Noisy sports halls (squeaking shoes, other courts, echo) cause missed or misheard commands; speak close to the phone after the rally. Devices without on-device recognition need a network connection or a downloaded offline speech pack. On Android 13+ phones whose recogniser supports segmented sessions there are no repeated beeps; on older phones (or recognisers without segmented support) the quiet-restart fallback briefly mutes the notification stream around each restart, which can't catch every sound (a recogniser that times out by itself plays its stop sound before the app is told), and a notification arriving in that moment is silent. Names that sound very different from their spelling (e.g. "Dylan" for "Dillon", 3 edits) may not be recognised.

## Design deviations from initial proposal

- **No accounts instead of Firebase/Supabase sign-in.** The app opens straight into training with a single on-device profile. It works on courts with poor signal, has no backend latency or cost, and follows strict GDPR data minimisation: no email or password is collected and no personal data leaves the device.
- **Kotlin Multiplatform + Compose Multiplatform instead of Expo/React Native.** Domain logic (drill rules, scoring, speed estimation) is shared and type-safe, and `expect/actual` gives direct native access to Android Keystore, `SensorManager` and Media3 for encrypted clip playback, without a JavaScript bridge.
- **Streamlined navigation and added modules.** Five tabs (Today, Train, Match, Learn, You) replace the proposed layout, and the scope grew to include Warm-Up/Cool-Down, encrypted Form Videos, BWF "Start Match" scorekeeping, Badminton Rules, and text-to-speech Read Aloud.

## AI assistance

AI coding assistants were used during development. How AI was used, and how its output was reviewed, is acknowledged in the project report as the assessment brief requires.
