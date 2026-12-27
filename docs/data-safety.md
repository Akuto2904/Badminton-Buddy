# Play Console: Data safety draft

Proposed answers for Play Console › App content › **Data safety**, based on the code on the
`no-accounts` branch (app ID `app.badmintonbuddy.android`, version 1.0.0). Items marked **⚠ Decide**
need your call. Re-check this whenever a permission, SDK or network call is added.

## 1. Permissions

Declared in `androidApp/src/main/AndroidManifest.xml`:

| Permission | Used for | Runtime prompt? |
|---|---|---|
| `INTERNET` | YouTube Data API search; YouTube embedded player (WebView) | No |
| `ACCESS_NETWORK_STATE` | "You're offline" notice (`NetworkStatus.android.kt`) | No |
| `POST_NOTIFICATIONS` | Daily practice reminder; running-drill notification | Yes (Android 13+) |
| `RECEIVE_BOOT_COMPLETED` | Re-schedule the daily reminder after a reboot (`ReminderBootReceiver`) | No |
| `FOREGROUND_SERVICE` | `DrillService`: keep a drill running with the screen off (pocket mode) | No |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Foreground service type for `DrillService` (it plays the spoken calls) | No |
| `WAKE_LOCK` | Keep drill timers firing with the screen off (released on pause and at the end) | No |
| `RECORD_AUDIO` | Voice scoring only, when the user switches it on | Yes |

Added by libraries in the **merged** manifest (all already declared above, or internal):

| Permission | Source |
|---|---|
| `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` | WorkManager (daily auto-backup snapshot job) |
| `app.badmintonbuddy.android.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX Core: a signature-level permission internal to the app |

**Verified on 2026-12-27:** the R8 release build was installed on an Android 17 (API 37) emulator, and
`adb shell dumpsys package app.badmintonbuddy.android` listed exactly the permissions above and nothing else
(no `AD_ID`). After changing a dependency, check again that way or with:

```
%ANDROID_HOME%\cmdline-tools\latest\bin\apkanalyzer.bat manifest permissions "androidApp\build\outputs\apk\release\Badminton Buddy-release.apk"
```

or in Android Studio: open `AndroidManifest.xml` › **Merged Manifest** tab (release variant). Anything not
in the tables above needs an entry here.

Not used: camera permission (recording goes through the system camera app via `CaptureVideo` and a
`FileProvider`), storage/media permissions (Android photo picker and the Storage Access Framework), location,
contacts, activity recognition, Health Connect, advertising ID.

## 2. Network calls and SDKs

| What | Where in code | What leaves the device | Recipient |
|---|---|---|---|
| YouTube Data API v3 `search` (Ktor, HTTPS) | `YouTubeApiClient.kt` | A fixed search phrase built from the technique category (never user-typed), the app's API key, IP address, user agent | Google |
| YouTube embedded player (`youtube.com/embed`, WebView with JavaScript, DOM storage and third-party cookies enabled) | `YouTubePlayer.android.kt` | Whatever YouTube's player collects: IP, device/browser info, video viewed, cookies, playback interactions | Google (YouTube) |
| "Watch on YouTube" link | `YouTubePlayer.android.kt` | Opens the YouTube app/browser: from then on, that app's own policy | Google |
| Speech recognition (`SpeechRecognizer`) | `VoiceScoreListener.android.kt` | Microphone audio, while voice scoring is on. On Android 13+ continuous listening, the app itself reads the microphone (`AudioRecord`) and streams it, in memory only, to the recogniser; otherwise the recogniser reads the mic. On-device recogniser when available (Android 12+); otherwise the system recogniser with `EXTRA_PREFER_OFFLINE` (a hint, not a guarantee), which **may** send audio to the recogniser's provider | The phone's speech service (usually Google) |
| Text-to-speech | `TextToSpeechSpeaker.android.kt`, `DrillSounds.android.kt` | Drill calls and rules/guide text; with voice scoring's spoken confirmations on, also the score and the **player names the user typed** (`spokenScore` in `VoiceScoring.kt`) | The phone's TTS engine (may use an online voice, depending on the phone's settings) |
| Android Auto Backup | `backup_rules.xml`, `data_extraction_rules.xml` | Snapshot of history and settings (incl. player name) to the user's Google account, end-to-end encrypted on Android 9+ | User's Google account (not the developer) |
| User-initiated export (`.bbbackup`, CSV) | `BackupSection.android.kt` | Only to a location the user picks via the system file picker | User's choice |

Bundled SDKs with no network or data collection of their own: Compose, AndroidX (Activity, Core,
Fragment, Lifecycle, WorkManager, Navigation Event), kotlinx (coroutines, serialization), SQLDelight,
Multiplatform Settings, cryptography-kotlin. **No analytics, crash reporting, ads or Firebase SDKs.**

## 3. Proposed answers

### Data collection and security

| Question | Proposed answer | Reasoning |
|---|---|---|
| Does your app collect or share any of the required user data types? | **⚠ Decide: "No" (recommended), or "Yes" for the YouTube player** | See the decision below. Everything the app itself stores stays on the device, and Play doesn't count on-device-only processing as collection. |
| Is all of the user data collected by your app encrypted in transit? | Yes (if you answer "Yes" above) | The YouTube API and player use HTTPS only. |
| Do you provide a way for users to request that their data is deleted? | Yes: in-app **Reset all app data**; uninstalling removes everything | Even when answering "No collection", you can mention it in the policy. |

### Data types (only if you end up answering "Yes")

If you decide the YouTube embedded player must be declared, the closest Play categories are:

| Data type | Collected / shared | Purpose | Optional? | Ephemeral? |
|---|---|---|---|---|
| App activity › App interactions (videos watched) | Shared with Google (YouTube) | App functionality | Optional: only when the user opens a technique video | No (YouTube's choice) |
| Device or other IDs (cookies) | Shared with Google (YouTube) | App functionality | Optional | No |

If you follow decision 2, also declare:

| Data type | Collected / shared | Purpose | Optional? | Ephemeral? |
|---|---|---|---|---|
| Audio › Voice or sound recordings | Collected | App functionality | Optional: only when the user turns on voice scoring | Yes by the app (memory only, never stored) |

Don't declare: name (but see decision 4), photos/videos (form videos never leave
the device), health/fitness (movement figures stay on the device), location, contacts, financial info.

### ⚠ Decisions for you

1. **YouTube embedded player.** Play's rule is that data sent off the device *by your app, including via
   SDKs or web content it embeds*, counts as collection. The API search carries no user data (an
   app-chosen phrase and IP address; Play's guidance treats IP addresses as needing disclosure only when
   they are collected as personal data). The embedded player is different: YouTube sets cookies and logs
   what is watched. Options:
   - **Declare it** (table above). This is the most defensible and is common for apps that embed YouTube.
   - **Don't declare it**, on the basis that the user is interacting with YouTube's own service under
     Google's privacy policy. This is lower friction but more exposed if a reviewer disagrees.
   - **Reduce it:** switch the embed to `youtube-nocookie.com` and stop enabling third-party cookies.
     That doesn't remove all collection, so I'd still declare it. Test playback first if you choose this.

   *My recommendation: declare "App interactions" and "Device or other IDs" as shared with Google for app
   functionality, optional.*
2. **Speech recognition.** The app *does* handle audio: on Android 13+ it reads the microphone itself and
   streams it to the phone's recogniser (`MicStream` in `VoiceScoreListener.android.kt`). It never stores it,
   and with an on-device recogniser nothing leaves the phone. Without one, the audio goes to the phone's
   speech service, which may process it on its servers. Play says audio processed only on the device needn't
   be disclosed, but this fallback means you can't promise that for every phone. Options:
   - **Declare it** (table above): *Audio › Voice or sound recordings*, collected, ephemeral, optional, app
     functionality. *My recommendation: it matches what the code can do on every phone.*
   - **Make it on-device only:** remove the fallback to the standard recogniser. Then audio never leaves the
     phone and needn't be declared, but voice scoring stops working on phones without on-device recognition
     (all phones below Android 12, and some newer ones).
   - **Don't declare it**, arguing the phone's own speech service does the sending. This is the riskiest
     option, because the app hands that service the audio.
3. **Android Auto Backup.** It goes to the user's Google account, end-to-end encrypted, and the developer
   can't access it. Play's Data safety FAQ excludes data that isn't accessible to the developer.
   *Recommendation: don't declare it, and keep the backup section of the privacy policy.* Check the
   current wording of the Help Center article "Provide information for Google Play's Data safety
   section" before submitting.
4. **Text-to-speech engine.** Mostly app-defined text, but voice scoring's spoken confirmations include the
   player names the user typed. The app hands the text to the engine the user chose for their phone and
   doesn't send it anywhere itself. *Recommendation: don't declare it, and keep the privacy policy's
   explanation.* To remove the question entirely, the spoken text could say "Player 1" instead of names.
5. **YouTube's cookies after a reset.** "Reset all app data" doesn't clear cookies saved by YouTube's player
   (the policy says so, and points to Clear storage). *Recommendation: fine as is; clearing them in the reset
   too would be a small code change if you'd like the simpler answer.*

### Security practices / badges

- **Independent security review:** No.
- **Committed to follow the Play Families Policy:** not applicable (target audience 13+; see the release
  checklist).
