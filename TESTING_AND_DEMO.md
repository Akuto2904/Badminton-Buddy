# Testing and demo log

## Automated checks

| Check | Result |
|---|---|
| `:shared:allTests` | Passed: 130 test functions run on the Android host (118 common + 12 Android host), 0 failures |
| `:androidApp:assembleDebug` | Passed |
| iOS source compilation through `:shared:allTests` | Passed: `compileKotlinIosSimulatorArm64` and `compileTestKotlinIosSimulatorArm64` compile `commonMain`/`iosMain` and the common tests for iOS. Executing them (`iosSimulatorArm64Test`) needs macOS, so on the Windows build host it is skipped; runtime execution was tested on Android |
| Emulator deployment | Passed on `emulator-5556` (before the Warm-Up, Form Videos and Equipment-tier changes) |
| Landscape inspection | Passed for the scrollable welcome/login screen; device orientation was restored afterward |

`commonTest` runs on the Android host, and also on the iOS simulator when built on macOS:

| Test file | Tests | Covers |
|---|---|---|
| `SharedCommonTest` | 10 | Rep-limit boundaries, non-rep goals, set/rest transitions, movement and fake-cue variance clamping, YouTube HTML entity decoding, signed-out session on startup, accelerometer pulse detection (still phone ignored, bursts debounced) |
| `RecentActivityTest` | 2 | Drills and matches merged newest-first (empty matches skipped, limit respected), concise match/drill summaries that omit unrecorded stats |
| `MatchHistoryTest` | 10 | Custom target clamping/parsing, deuce and cap with a custom target, continuing a completed match for one more set, level series and repeated continuation, no-op on unfinished matches, restoring saved and interrupted matches, set-score encoding, head-to-head grouping (side order, case, doubles partner order, level and in-progress counts), Back from match detail |
| `TrainingSessionsTest` | 7 | Moves-per-minute edge cases (zero movement, zero/short duration, no sensor), rate and duration formatting, per-direction speed encode/decode (tolerates bad data), detailed and legacy row mapping, no-sensor sessions, Back from session detail |
| `ScorekeepingTest` | 14 | Point increment/decrement (never below zero), set win at target with 2-point lead, deuce and 30-point cap, first-to-target mode, best-of-3/best-of-1 match end, score locked after match, serve side parity, reset set, caps per target, singles even/odd service court, doubles serving-side swap, doubles service-over positions, new-game line-up reset and manual overrides, player name defaults and custom names |
| `DailyTrainingTest` | 3 | Same pick all day, all three options appear across days, local-date calculation respects the timezone offset |
| `MovementSpeedTest` | 7 | Speed from integrated acceleration, zero-reset when still, sensor gaps skipped and maximum clamped, gravity removal, peaks credited to cued directions (fakes ignored), slow moves excluded, speed formatting |
| `WarmUpRoutinesTest` | 6 | Both routines complete (timer, cues, focus), unique exercise IDs, countdown stops at zero, pause/resume, auto-advance to next exercise, time formatting |
| `PracticeClipRulesTest` | 7 | Title/tag cleaning, newest-first ordering, UTC date formatting, encrypted chunk-size maths (with and without the wrapped-key header), per-chunk position/final-chunk binding, Back from a clip returns to the clip list |
| `BiometricLoginPolicyTest` | 3 | Biometric button shown only for an existing, opted-in account on enrolled hardware (hidden on Create Account, without an account, or on unsupported/un-enrolled devices); enabling needs a signed-in user; Settings text keeps the password fallback |
| `TechniqueGuidesTest` | 2 | Every Technique category has a bundled offline guide with a summary, steps and common mistakes; lookup ignores case/whitespace and rejects unknown categories |
| `TutorialLoadPolicyTest` | 5 | With no API key, a failed fetch or an empty result and nothing cached, no videos are served (no bundled fallback list) and the internet-required notice is shown; cached videos are still listed with a "saved tutorials" notice; every category has a written guide for the no-video state; the Home Quick Start drill is a simple one-set, all-corner rep drill with no fake cues or variance |
| `EquipmentAdviceTest` | 12 | Budget labels match saved values (with fallback), chosen budget listed first, every tier has picks or a note at every level, advice scoped to one skill level, grips apply to all budgets, bookmark ID format unchanged, focused view shows only the selected tier and never mixes levels or categories, Shoes and Shuttles are selectable categories with a distinct pick for every tier and skill level, shoe/shuttle guidance covers the essentials (non-marking soles, ankle support, durable nylon for beginners) |
| `ReadAloudTest` | 7 | Read Aloud/Stop Reading toggle, finished and stale callbacks, release stops and shuts down once and blocks further speech, unsupported devices and blank text never speak, text cleaned for speech (ranges, bullets, tied scores), long text split into engine-sized chunks without losing words, spoken text matches what each screen shows |
| `LocalAuthManagerTest` | 12 | Multiple accounts created and switched, duplicate email refused, biometric opt-in per account, password change needs sign-in and the current password, deleting an account removes only that account (and erases its history before its credentials), deleting the last account, legacy single-account record migrated, current email follows the signed-in account, only the original account inherits pre-account history, session listeners run before the UI sees the new account |
| `SettingsStoreTest` | 7 | Profile, onboarding and display settings per account, signed-out defaults persist nothing, sign-in screen uses the last signed-in account's display settings, reminders per account (schedule follows the last account), legacy device settings move only to the original account, deleting an account removes only its settings |
| `PracticeClipOwnershipTest` | 4 | Each account sees only its own clips, legacy clips go only to the original account, edits and deletions affect only the owner's clips |

The 12 SQLDelight repository tests run in `androidHostTest` with JDBC's in-memory driver. They:
- save a match after its first set, update the same record as it finishes, continue it with an extra set, remove it when undone to zero sets, and re-create it if deleted;
- insert, read, aggregate and clear drill history;
- save a detailed session with movement metrics and read it back as a session detail;
- save a no-sensor session without speed figures;
- keep drill history, bookmarks, presets and cached tutorials separate per account (deleting one account's history leaves others untouched), give pre-account history only to the original account, and rebuild the old device-wide bookmarks table so its bookmarks go to the original account;
- migrate a real version-3 table to the current schema, confirming old sessions survive as summary-only rows and the match history table is created. JDBC is a JVM driver, so those database tests cannot run from the multiplatform `commonTest` source set. There are no iOS-only tests (the template's placeholder test was removed).

Not covered by automated tests: Keystore encryption and decryption, camera capture, and video playback. These need a real device and are in the manual checklist below.

## Manual device checks for the demo

These checks are a checklist for the presentation device; they have not all been run.

**Accounts and security**
- [ ] Create an account, sign out, sign in again, and restart the app. Confirm it returns to the sign-in screen after restart (sessions are in-memory only by design) and that the same credentials sign in successfully.
- [ ] Create a second account, switch between them from the sign-in screen, change one account's password, then delete it: the other account and its data remain.
- [ ] On Sign-In, Sign-Up and Change Password, tap the eye icon: the password shows and hides, and TalkBack reads "Show password" / "Hide password".
- [ ] Check the Android auth record is ciphertext in app-private preferences and that the password itself is never stored. On iOS, confirm the record is in Keychain.

**Footwork and sensors**
- [ ] Rotate while a drill is active. Confirm the active target, court map, start/stop control, and scroll area remain reachable; check that no content sits behind the system bars.
- [ ] Run a drill on a phone and move: the pulse dot and move count update, and "Speed now (est.)" rises during each lunge and drops back to 0.0 when you stand still. During rest the speed readout is hidden.
- [ ] Finish a rep-goal drill: the dialog appears one interval after the final cue (so the last move is measured). It shows average and top speed, and "View speed by direction" lists each direction used, with moves, average and top speed. With fake cues on, totals only count true cues.
- [ ] On an emulator or device without an accelerometer, confirm the drill runs normally and the completion dialog has no speed section.
- [ ] Turn audio cues off and verify a drill remains visual and haptic without audio.
- [ ] Finish a drill, restart the app, and confirm progress remains in Training History.
- [ ] In Training History, tap a session: the detail screen shows date/time, mode and goal, active time (excluding rest and pauses), zones, fake cues, movements, moves per minute, and average/top speed with the per-direction table. Back returns to Training History. A session saved before this update shows "Not recorded" for the new fields. Install over an older build to confirm the database upgrades without losing history.

**Biometric sign-in (device with a fingerprint or face unlock enrolled)**
- [ ] Sign in with your password, open Settings and turn on "Sign in with fingerprint or face". The system prompt confirms it's you; cancelling leaves the switch off.
- [ ] Restart the app: it opens signed out. "Sign in with Biometrics" appears under "Log in" and signs you in. Tap "Use password" in the prompt and confirm password sign-in still works.
- [ ] On "Create an account", or on a device with no enrolled biometrics, the biometric button is hidden and the Settings switch is disabled with an explanation.

**Saved items and reminders**
- [ ] Save a drill preset and technique/equipment favourites, restart, then load/remove them from Profile.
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

**Warm-Up & Stretches**
- [ ] Start a timer, pause, resume and stop it. With auto-start on, let one exercise finish and confirm the next starts on its own.
- [ ] Switch between Warm-Up and Cool-Down while a timer runs; the timer stops cleanly.

**Equipment guide**
- [ ] Change category, skill level and budget: one recommendation card shows for that combination only, with a tier badge (every category, including Grips, now has a pick per budget), and the skill level and budget persist after restart.
- [ ] Select Shoes, then Shuttles, and step through each skill level and budget tier: each combination shows one distinct pick (beginner shuttles are durable nylon at every budget).
- [ ] Tap "Read Aloud" on the recommendation: it reads the card and the button changes to "Stop Reading". Tap it to stop. Change the category, tier or level while it is reading: speech stops.

**Read Aloud (text-to-speech)**
- [ ] On Rules (whole page and a single section) and on an offline Technique written guide, tap "Read Aloud", then "Stop Reading": speech starts and stops, and TalkBack announces what will be read.
- [ ] Start reading on Equipment, Rules and a Technique guide, then press Back or send the app to the background: speech stops each time.

**Full-screen drill, Home, Scorekeeping and Rules**
- [ ] Start a drill on the Footwork tab: the bottom bar disappears and the arrow fills the screen. Pause freezes cues and the timer, Resume continues after a short get-ready delay, and End returns to setup. Rotate to landscape and confirm the arrow and controls still fit.
- [ ] Press Back during a drill: the first press pauses, the second ends it.
- [ ] Set the phone's screen timeout to 30 seconds, then run a drill for over a minute (and leave it paused for a while): the screen stays on. After ending the drill, the screen times out normally again.
- [ ] Tap "Quick Start Drill" on Home: the Footwork tab opens with a 20-rep, all-corner drill already running full-screen. Check it in dark mode, high contrast and 2× text.
- [ ] Home "Recent Activity": finish a drill and score a match. Both appear newest-first with timestamps. Tapping the match opens its breakdown (Back: Match History, then Home), and tapping the drill opens its session detail.
- [ ] Tap the "Your Weekly Progress" card: it expands to list previous footwork sessions with date/time, mode, sets/reps, duration and movement stats (TalkBack announces expanded/collapsed). Tap a session for its detail, or use the Training History link. Tap the card again to collapse it.
- [ ] Tap anywhere on the "Today's Training" card and confirm it opens Footwork, the scoreboard or Technique to match its text. The pick stays the same all day.
- [ ] Scoreboard: play to 20–20 and confirm 21–20 doesn't end the set but 22–20 does. Undo a set-winning point. Changing best-of or points starts a new match.
- [ ] Custom target: type 7 (and try 0, 150 and blank), and use −/+. The value stays within 1–99, and a 7-point set at 6–6 needs 8–6.
- [ ] Match history: name both players and finish a match. It appears in Match History (from Scorekeeping, Home and Profile) with set-by-set scores. Open it, tap "Continue match / Add set", play one set, and confirm the same record now shows the extra set and the head-to-head updates. Back from history returns to where it was opened from. An abandoned "Add set" leaves the record completed.
- [ ] Doubles: switch to Doubles mid-match (the score is kept), enter four names, and turn on "Show court positions". Score A, A, B, A and check the diagram against the status line after each rally. A's two players swap only when A wins while serving, and B never moves while receiving. Try "Switch server" and "Swap … sides". Repeat with dark mode, high contrast and maximum text size.
- [ ] Open Rules, Scorekeeping and Equipment from Home, and confirm Back returns to Home. From an equipment guide, Back returns to Equipment.
- [ ] Home layout: there is no Technique card (Technique is on the bottom bar) and no "Practice reminders & settings" button at the bottom. Settings opens from the gear icon at the top.
- [ ] Rules: the court-lines section states that a shuttle touching any part of a boundary line on landing is "In".

**Navigation and accessibility**
- [ ] Press system Back from each sub-screen (Warm-Up, Form Videos list, a clip, an equipment guide, a technique category, Settings). From a clip it returns to the clip list; elsewhere it returns to the tab. From the Technique, Footwork or Profile tab, Back returns to Home. Only Back on Home exits the app.
- [ ] With TalkBack enabled, move through the court zones and bookmark buttons. Confirm each zone announces its direction and active/selected state.
- [ ] Turn on high contrast and open Equipment, Warm-Up and Form Videos: cards and badges stay dark with yellow/white text (no purple), and selected chips are readable.
- [ ] Set text scale to the maximum and check the new screens still scroll and nothing is clipped.

## User testing

Record short sessions (3–5 people) here before submission: who tested (role only), the tasks given, what went wrong, and what was changed as a result.

| Tester | Tasks | Issues observed | Change made |
|---|---|---|---|
| | | | |

## Bugs addressed

- HTML entities in YouTube titles/descriptions are decoded before display and caching (covered by a common test).
- The variance label no longer uses JVM-only `String.format`, and repository dispatchers use the multiplatform dispatcher. This fixed iOS simulator compilation.
- The bottom navigation uses a full-width Material 3 `NavigationBar`; the Footwork screen's CTA remains in a Scaffold bottom bar so list content receives its insets.
- The welcome/auth form uses a scrollable layout and safe drawing insets. A landscape emulator inspection confirmed the form remains scrollable and the system insets are respected.
- **Practice clips loaded very slowly (found in device testing).** Every 256 KB chunk was decrypted by the hardware-backed Keystore key, which is slow and costs a secure-hardware call each time. Only one decrypted chunk was kept, so the player decrypted the same chunks again as it jumped between the MP4 index and the video data. Fixed with envelope encryption: a random software AES-256 key per clip, wrapped by the Keystore key, so there is one Keystore call per clip. Also added a 12-chunk (~3 MB) cache, opened the clip off the main thread, and added a loading spinner. Clips saved in the old format still play.
- High-contrast mode had no colours set for highlighted cards and selected chips, so Material's default purple showed through (found in a code review against the accessibility criteria). Dark containers with yellow/white text are now set.
- **Recording a clip failed with "Couldn't start recording: Can only use lower 16 bits for requestCode" (found in device testing).** `MainActivity` extends `FragmentActivity` (needed for `BiometricPrompt`), and `androidx.biometric` 1.1.0 only pulled in `androidx.fragment` 1.2.5. That version's `startActivityForResult` rejects request codes over 16 bits, but the camera launcher (`rememberLauncherForActivityResult(CaptureVideo())`) uses larger ones. Fixed by adding an explicit `androidx.fragment` 1.8.9 dependency (1.3.0+ routes these through the Activity Result API); no recording code changed.

Issues headed off during implementation (design decisions rather than observed failures):

- A rep-goal drill completed the instant the final cue appeared, so the final move could never be measured. Completion now waits one movement interval after the final cue.
- The sensor delivers about 50 samples a second, and putting each one into UI state would redraw the drill screen 50 times a second. Every sample still feeds the speed statistics, but the live readout only updates every 150 ms and only when the rounded value changes.

- The existing Back handler always returned to the tab root, which would have skipped the clip list from a clip. Back now uses a routing function that returns to the clip list (covered by a common test).
- Equipment tests avoid `SettingsRepository`, whose platform settings may not start on the test host, and use a fixed list of skill levels instead.
- Some camera apps report failure even after saving a recording. The app checks whether the file has content rather than trusting the result code, so such recordings are not lost.

## Technical challenges to explain

1. **Kotlin Multiplatform platform APIs:** shared UI and drill logic call `expect/actual` adapters for native audio, SQLDelight drivers, daily reminder scheduling, secure credential storage, the accelerometer, and clip storage/camera/playback. Android stores the local auth record encrypted with an AES-GCM key held by Android Keystore; iOS stores the record in Keychain.
2. **The drill loop and UI updates:** coroutines in `FootworkViewModel` choose targets, enforce rep/set boundaries, and apply bounded timing variance. Compose observes the resulting state; the view model owns the timers and rest transitions.
3. **Offline tutorials and API quotas:** successful YouTube searches are saved per category in SQLDelight. A fresh cache is reused for 24 hours to avoid repeated searches; stale cached videos remain listed if refresh fails. With no API key or connection and nothing cached, no videos are shown (there is no hardcoded fallback list): the screen shows an internet-required notice and the written technique guide.
4. **Encrypted video playback:** encrypting a whole video in one AES-GCM operation would force decrypting everything before playing and prevent seeking. Clips are instead encrypted in independent 256 KB chunks, each bound to its position, and a custom `MediaDataSource` decrypts only the chunk the player asks for, in memory. The first version used the Keystore key for every chunk and was far too slow. Switching to envelope encryption (a per-clip software key wrapped by the Keystore key) plus a small chunk cache fixed this without storing unencrypted video.

## Authentication and storage scope

Authentication is device-local, with no cloud sync, email verification, or password recovery. `LocalAuthManager` / `LocalAuthRepository` support multiple email/password accounts on one device: users can switch between saved accounts, change their password, and delete their account (which erases only that account's history, bookmarks, presets, form videos and settings). Passwords are never persisted; a salted PBKDF2-HMAC-SHA256 verifier is derived off the main thread and saved inside the protected platform vault. Practice clips are encrypted in 256 KB AES-256-GCM chunks with a random per-clip software key, and that key is wrapped by the Android Keystore master key (envelope encryption). The local SQLDelight training database remains app-private SQLite and is not encrypted.
