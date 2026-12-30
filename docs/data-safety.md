# Play Console: Data safety draft

Proposed answers for Play Console › App content › **Data safety**, based on the code on the
`no-accounts` branch (app ID `app.badmintonbuddy.android`, version 1.0.0). **Decided on
2026-12-27: declare both voice audio and the YouTube player.** Answers for Google's QR scanner library were added on 2026-12-30 (decision 5). Re-check this whenever a permission, SDK or network call is added.

## 1. Permissions

Declared in `androidApp/src/main/AndroidManifest.xml`:

| Permission | Used for | Runtime prompt? |
|---|---|---|
| `INTERNET` | YouTube Data API search; YouTube embedded player (WebView) | No |
| `ACCESS_NETWORK_STATE` | "You're offline" notice (`NetworkStatus.android.kt`) | No |
| `POST_NOTIFICATIONS` | Daily and training plan reminders; running-drill notification | Yes (Android 13+) |
| `POST_PROMOTED_NOTIFICATIONS` | Show a running drill as a Live Update on Android 16 | No |
| `RECEIVE_BOOT_COMPLETED` | Re-schedule the reminders after a reboot (`ReminderBootReceiver`) | No |
| `FOREGROUND_SERVICE` | `DrillService`: keep a drill running with the screen off (pocket mode) | No |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Foreground service type for `DrillService` (it plays the spoken calls) | No |
| `WAKE_LOCK` | Keep drill timers firing with the screen off (released on pause and at the end) | No |
| `RECORD_AUDIO` | Voice scoring only, when the user switches it on | Yes |
| `android.permission.health.WRITE_EXERCISE` | Health Connect: save finished drills and matches as workouts, when the user switches it on. Write-only | Yes (Health Connect's own screen) |

Added by libraries in the **merged** manifest (all already declared above, or internal):

| Permission | Source |
|---|---|
| `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` | WorkManager (daily auto-backup snapshot job) |
| `app.badmintonbuddy.android.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX Core: a signature-level permission internal to the app |

**Health Connect was added after the check below.** The merged debug manifest was read on 2026-12-27 and its
only new permission is `WRITE_EXERCISE`.

**Verified on 2026-12-27 (before Health Connect):** the R8 release build was installed on an Android 17 (API 37) emulator, and
`adb shell dumpsys package app.badmintonbuddy.android` listed exactly the permissions above and nothing else
(no `AD_ID`). After changing a dependency, check again that way or with:

```
%ANDROID_HOME%\cmdline-tools\latest\bin\apkanalyzer.bat manifest permissions "androidApp\build\outputs\apk\release\Badminton Buddy-release.apk"
```

or in Android Studio: open `AndroidManifest.xml` › **Merged Manifest** tab (release variant). Anything not
in the tables above needs an entry here.

Not used: camera permission (recording goes through the system camera app via `CaptureVideo` and a
`FileProvider`; QR codes are scanned by Google Play services' own code scanner), storage/media permissions (Android photo picker and the Storage Access Framework), location,
contacts, activity recognition, reading from Health Connect, advertising ID.

## 2. Network calls and SDKs

| What | Where in code | What leaves the device | Recipient |
|---|---|---|---|
| YouTube Data API v3 `search` (Ktor, HTTPS) | `YouTubeApiClient.kt` | A fixed search phrase built from the technique category (never user-typed), the app's API key, IP address, user agent | Google |
| YouTube embedded player (`youtube.com/embed`, WebView with JavaScript, DOM storage and third-party cookies enabled) | `YouTubePlayer.android.kt` | Whatever YouTube's player collects: IP, device/browser info, video viewed, cookies, playback interactions | Google (YouTube) |
| "Watch on YouTube" link | `YouTubePlayer.android.kt` | Opens the YouTube app/browser: from then on, that app's own policy | Google |
| Speech recognition (`SpeechRecognizer`) | `VoiceScoreListener.android.kt` | Microphone audio, while voice scoring is on. On Android 13+ continuous listening, the app itself reads the microphone (`AudioRecord`) and streams it, in memory only, to the recogniser; otherwise the recogniser reads the mic. On-device recogniser when available (Android 12+); otherwise the system recogniser with `EXTRA_PREFER_OFFLINE` (a hint, not a guarantee), which **may** send audio to the recogniser's provider | The phone's speech service (usually Google) |
| Text-to-speech | `TextToSpeechSpeaker.android.kt`, `DrillSounds.android.kt` | Drill calls and rules/guide text; with voice scoring's spoken confirmations on, also the score and the **player names the user typed** (`spokenScore` in `VoiceScoring.kt`) | The phone's TTS engine (may use an online voice, depending on the phone's settings) |
| Android Auto Backup | `backup_rules.xml`, `data_extraction_rules.xml` | Snapshot of history and settings (incl. player name) to the user's Google account, end-to-end encrypted on Android 9+ | User's Google account (not the developer) |
| Sharing a drill (share sheet, copied code or QR code) | `DrillSharing.android.kt`, `DrillShareScreens.kt` | Only when the user shares: the drill's name, description and steps or preset settings. No history, no player name. The clipboard is read only while the Import screen is open, and stays on the phone | The app or person the user picks |
| Scanning a drill QR code (Google code scanner, `play-services-code-scanner`) | `DrillSharing.android.kt` | Google Play services shows the camera and gives the app only the code's text. It downloads the scanner module once. The library also sends Google diagnostics and usage analytics, with device and installation identifiers (decision 5) | Google (Play services) |
| Health Connect (opt-in) | `HealthConnect.android.kt` | Nothing leaves the device: exercise type, a generic title, start and end times are written to Health Connect on the phone. Other apps the user allows there can read them | Health Connect on the device |
| Share result card (user-initiated) | `ShareCardUi.android.kt` | One image and its text, to the app the user picks in the share sheet. Player names only if ticked (ticked by default for matches) | User's choice |
| User-initiated export (`.bbbackup`, CSV) | `BackupSection.android.kt` | Only to a location the user picks via the system file picker | User's choice |

Bundled SDKs with no network or data collection of their own: Compose, AndroidX (Activity, Core,
Fragment, Lifecycle, WorkManager, Navigation Event), kotlinx (coroutines, serialization), SQLDelight,
Multiplatform Settings, cryptography-kotlin, QRose (draws QR codes on the phone). **No analytics, crash reporting or ads SDKs of our own.** The
QR scanner library does include Google's ML Kit common code and its metrics uploader (decision 5).

## 3. Proposed answers

### Data collection and security

| Question | Proposed answer | Reasoning |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | Voice scoring audio, the YouTube player and Google's QR scanner library (below). Everything else stays on the device, which Play doesn't count as collection. |
| Is all of the user data collected by your app encrypted in transit? | **Yes** | The YouTube API and player use HTTPS only, and Google says the QR scanner library does too. The app never sends audio over the network itself; if the phone's speech service does, that connection is the service's own. |
| Do you provide a way for users to request that their data is deleted? | **No** | The app can delete what's on the phone (**Reset all app data**, Clear storage or uninstalling), and we hold nothing on servers. It can't delete what YouTube, Google's QR scanner library or the phone's speech service received; users manage that in their Google account. "No" is the accurate answer, and the store page still links to the policy, which explains how to delete everything. |

### Data types to declare

| Data type | Collected / shared | Purpose | Optional? | Ephemeral? |
|---|---|---|---|---|
| Audio › Voice or sound recordings | Collected | App functionality | Optional: only when the user uses voice scoring | **No**: the app only holds it in memory, but it can't promise what the phone's speech service does |
| App activity › App interactions (videos watched; QR scanner events) | Collected and shared (Google/YouTube) | App functionality, Analytics | **Required**: videos are optional, but the scanner library may collect without a scan (decision 5) | No |
| Device or other IDs (YouTube cookies; the scanner's device and installation identifiers) | Collected and shared (Google/YouTube) | App functionality, Analytics | **Required**: as above | No |
| App info and performance › Diagnostics (QR scanner) | Collected | Analytics | **Required**: as above | No |

Why "collected and shared" for YouTube: Play counts data sent off the device by a web view the app controls as
collected, and it goes to a third party. Audio is marked collected only, because the user starts it and the
app shows a notice first (Play's exemption for user-initiated sharing). If the form's wording doesn't fit that,
tick shared too. Diagnostics is marked collected only, because Google says it doesn't transfer the scanner's data to
third parties.

Don't declare: name (but see decision 4), photos/videos (form videos never leave
the device; a "Share still" picture leaves only when the user picks an app to send it to, after a warning, which
is Play's exemption for user-initiated sharing), location, contacts, financial info, health/fitness (movement figures stay on the device, and
workouts are only written to Health Connect on the same phone; see decision 7).

### Decisions

1. **YouTube embedded player: declare it (decided 2026-12-27).** YouTube's player sets cookies and logs what is
   watched, and Play counts data sent by web content the app embeds. The API search sends only an app-chosen
   phrase, the API key and the IP address, so it adds no data type of its own.
2. **Speech recognition: declare it (decided 2026-12-27).** On Android 13+ the app reads the microphone itself
   and streams it to the phone's recogniser (`MicStream` in `VoiceScoreListener.android.kt`). Nothing is stored,
   and with an on-device recogniser nothing leaves the phone, but without one the phone's speech service may
   process the audio on its servers. If the app ever becomes on-device only, this can be removed.
3. **Android Auto Backup.** It goes to the user's Google account, end-to-end encrypted, and the developer
   can't access it. Play's Data safety FAQ excludes data that isn't accessible to the developer.
   *Recommendation: don't declare it, and keep the backup section of the privacy policy.* Check the
   current wording of the Help Center article "Provide information for Google Play's Data safety
   section" before submitting.
4. **Text-to-speech engine.** Mostly app-defined text, but voice scoring's spoken confirmations include the
   player names the user typed. The app hands the text to the engine the user chose for their phone and
   doesn't send it anywhere itself. *Recommendation: don't declare it, and keep the privacy policy's
   explanation.* To remove the question entirely, the spoken text could say "Player 1" instead of names.
5. **Google's code scanner: declare it (from Google's page, 2026-12-30).** Added with drill sharing. Google's
   [ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) (last updated 2026-07-15) says the
   library collects, for diagnostics and usage analytics: device information, package name and app version, a device
   identifier and per-installation identifiers, performance metrics, API configuration, input and output sizes,
   feature version, event types and error codes. It is a "thin" feature (it runs in Play services), which is why the
   device identifier applies. Data is encrypted in transit and Google doesn't pass it to third parties. The extra
   auto-zoom data doesn't apply, because the app doesn't turn auto-zoom on.
   - Declared as **Diagnostics** and **Device or other IDs**. **App interactions** also gets the Analytics purpose, as a cautious
     reading: the event types include each detection (a scan).
   - Not marked optional: the page doesn't say collection waits for a scan, and `MlKitInitProvider` runs when the app starts.
   - The camera picture and the code's contents aren't on Google's list, and we never receive any of it.
   - Removing the scanner (`play-services-code-scanner`) would remove all of this; pasting codes and showing QR codes don't need it.
6. **YouTube's cookies after a reset.** "Reset all app data" doesn't clear cookies saved by YouTube's player
   (the policy says so, and points to Clear storage). *Recommendation: fine as is; clearing them in the reset
   too would be a small code change if you'd like the simpler answer.*

7. **Health Connect: not declared as collected (proposed 2026-12-27).** The app writes workouts to
   Health Connect on the phone, only after the user turns it on, and never sends them off the device itself or
   reads anything back. Play counts data as collected when it leaves the device. *Recommendation: don't declare
   "Fitness info" here, but do complete the separate Health apps declaration (required).* Check the form's
   current wording before submitting.
8. **Share cards.** The user starts the share and picks the app, which Play exempts from "shared".
   *Recommendation: don't declare it.*

### Security practices / badges

- **Independent security review:** No.
- **Committed to follow the Play Families Policy:** not applicable (target audience 13+; see the release
  checklist).
