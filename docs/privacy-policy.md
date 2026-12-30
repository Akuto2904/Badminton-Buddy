# Badminton Buddy: Privacy Policy

_Last updated: 30 December 2026_

Badminton Buddy ("the app") is a badminton training app made by Dillon Blyth ("we", "us"), an independent developer. This policy
explains what the app does with your information. In short: **there is no account and we add no
advertising or analytics of our own, and your training data stays on your phone, in your own Google backup and, if you turn it on, in
Health Connect.** We don't run any
servers, and we never receive your data unless you email us.

## No accounts

You don't sign up or sign in. The name you enter during setup (optional) and your skill level are stored
only on your phone and are only used to personalise the app (for example "Welcome back, Sam" and equipment
advice for your level).

## No analytics or ads of our own

We don't use any advertising, analytics or crash-reporting services, and we don't track you or receive
usage statistics. Two parts of the app made by Google do send information to Google. (The QR scanner library sends
diagnostics and usage analytics: see "Sharing drills" below. YouTube videos play in YouTube's own player, which sets its own cookies and may show
YouTube's ads: see "YouTube videos" below.) The app doesn't access your contacts, location, photos library (except a video you pick
yourself, see below), or advertising ID.

## What is stored on your phone

Everything you create is kept in the app's private storage, which other apps can't read:

- Footwork drill history (date, duration, sets and reps, and movement figures such as average speed),
  training plans (your days, reminder time, sessions and how you said they felt), saved drill presets, drill patterns you make or import, and bookmarks.
- Matches you score: player and team names you type, scores, and head-to-head records.
- Your settings (name, skill level, theme, text size, drill call options and similar).
- Form videos you record or import (see below), stored **encrypted** with a key held in your phone's
  secure hardware (Android Keystore).
- A cache of YouTube search results (video titles, descriptions and thumbnail links), so the technique pages load
  quickly and can be listed offline. It is refreshed after 24 hours when you're online, and deleted after 30 days.
- The title and description of any video you save as a favourite, until you remove it.
- Cookies and site data saved by YouTube's player when you play a video in the app.

**Movement sensing:** during a footwork drill the app can read the phone's motion sensors (accelerometer)
to estimate how fast you move and react. The raw sensor readings are processed on the phone and thrown away; only
the summary figures (moves, average and top speed, reaction times, and fake cues) are saved with the drill.

## Android's automatic backup

If Google backup is turned on for your phone, Android's built-in Auto Backup copies a small snapshot of
the app's data to your Google account, and restores it when you install the app on a new phone or
reinstall it. This is a feature of Android and your Google account: **we can't see or access these
backups.**

- **Included:** a snapshot of your drill and match history, training plans, presets, patterns, bookmarks and settings (including
  the name you entered).
- **Excluded:** form videos (they are encrypted with a key that only exists on your current phone), the
  YouTube cache, temporary files and the app's live database files.
- On Android 9 and newer, the app only allows the cloud backup when Google can **end-to-end encrypt** it
  with your screen lock, so Google can't read the contents either; phones without a screen lock don't
  upload it. Android 7 and 8 don't support this check, so there the backup follows Android's standard
  backup encryption.
- When you set up a new phone by copying from your old one, Android can copy the same snapshot directly
  between the two phones.
- You control it in your phone's Settings › Google › Backup. Turning it off, or deleting the backup there,
  removes the copy from your Google account.

You can also, if you choose, **export** your form videos to a password-encrypted backup file, or your
history to a CSV spreadsheet file. These files are saved wherever you pick (for example your Downloads
folder or a cloud drive). The CSV file holds your drills, training plan sessions (with how you said they felt) and matches, and is not encrypted. What happens to an exported file after that is
up to you and the place you saved it.

## Health Connect

Health Connect is Android's place for health and fitness data on your phone. Saving workouts to it is **off
until you turn it on** in Settings › Health Connect, and Android asks for your permission first.

- **What is added:** each footwork drill, training plan session and match you finish, as a badminton workout with a
  start time, an end time and a general title ("Footwork drill", "Footwork session" or "Badminton match"). If you choose "Add my last 30 days", recent
  ones are added too. Player names, scores and movement figures are never included.
- **The app only writes.** It asks only for permission to write exercise and can't read any of your health data.
- **Where it goes:** straight to Health Connect on your phone, never to us. Other apps you allow in Health
  Connect can read these workouts, under their own privacy policies. We don't use this data for advertising or
  share it with anyone.
- **Removing it:** deleting a drill or match, or resetting all app data, in Badminton Buddy also deletes its workouts
  from Health Connect while the app still has permission. Turning the setting off stops new workouts; those
  already saved stay until you delete them in Health Connect. Uninstalling the app doesn't remove them.
- To know when a workout started, the app keeps the start and end times of recent drills and matches on your
  phone for about 60 days, whether or not this setting is on.

## Sharing results

"Share" on a drill or match makes a picture and a short text of the result and opens Android's share sheet.
Nothing is shared until you pick an app there; what happens next is up to that app and the people you send it
to. "Include names" is ticked for matches with names, so untick it to leave them out. Your own name is only on a
drill card if you tick "Include my name". The app deletes its temporary copy of the picture after about ten
minutes, or the next time it opens.

## YouTube videos

The app uses **YouTube API Services** to list tutorial videos in its technique topics, and YouTube's own player to
show them. By using these videos you agree to the [YouTube Terms of Service](https://www.youtube.com/t/terms). When you open a technique category while online:

1. **Search (YouTube Data API):** the app asks Google's YouTube Data API for videos matching a fixed search
   phrase for that category (for example "badminton footwork drills court movement"). The request contains that
   phrase and the app's API key. It doesn't contain your name, your training data or anything you typed.
   As with any internet request, Google receives your phone's IP address and basic technical information.
2. **Playback (YouTube embedded player):** videos play in YouTube's own embedded player inside the app.
   When a video loads, YouTube receives the information it normally gets when you watch a video on the
   web, which can include your IP address, device and browser information, what you watch, and **cookies**
   (the app allows YouTube's player to use cookies so playback works normally). The app doesn't sign you
   into YouTube.

YouTube's use of this information is covered by the
[Google Privacy Policy](https://policies.google.com/privacy). The app never asks for access to your Google or YouTube
account, so it has no access to take away. You can review what you have allowed other apps to do in your
[Google security settings](https://myaccount.google.com/connections). The written technique guides work without
an internet connection and send nothing.

## Microphone (voice scoring)

Voice scoring lets you keep score hands-free ("Point to Sam", "Undo"). It is **off until you use it** on
the Match screen, and Android asks for microphone permission the first time.

- The microphone is used **only on the Match screen**, while voice scoring is switched on or after
  you tap the mic button to say one command. It stops when you switch voice scoring off, leave the screen
  or leave the app.
- **Nothing is recorded or saved.** The audio only passes through the phone's memory on its way to your
  phone's speech recognition service, which turns it into text; the app only looks for score commands in that text and then discards
  it.
- The app asks for **on-device recognition** wherever the phone supports it (Android 12 and newer with an
  on-device recogniser), and otherwise asks the recogniser to prefer working offline. On phones without
  on-device recognition, the phone's speech service (usually provided by Google) may process the audio on
  its servers under its own privacy policy. We never receive it.

## Spoken calls and Read Aloud

Drill calls ("Front left!"), Read Aloud and spoken scores use your phone's text-to-speech engine (usually
Google's). The app gives it only the text to be spoken: drill calls, rules and guide text, and, when voice
scoring speaks the score, the score and the player names you typed. You can turn spoken scores off on the
Match screen. Whether the engine works offline depends on the engine and voice set on your phone.

## Camera and form videos

- **Recording:** "Record" opens your phone's camera app. The video it records is passed back to Badminton
  Buddy, encrypted into the app's private storage, and the temporary copy is deleted. The app itself
  doesn't use the camera directly and doesn't ask for camera permission.
- **Importing ("Upload"):** "Upload" opens Android's photo picker, where you choose one video. Only that
  video is shared with the app, which makes an encrypted copy; your original is left untouched. "Upload"
  means adding the video to the app on your phone: **it is never uploaded to the internet.**
- **Drawings and notes** you add to a form video are stored encrypted with it.
- **Sharing a still:** "Share still" makes a picture of one frame, with your drawings, and passes it to the app
  you choose. That picture is **not encrypted**, and the app you choose handles it under its own privacy
  policy. Badminton Buddy warns you first. Its own temporary copy is deleted when you next open a form video
  or share another still.
- Form videos stay on your phone unless you export them or share a still. They aren't included in Android's
  automatic backup.

## Sharing drills

You can share a drill pattern or preset as a code, through another app, by copying it, or as a QR code on your
screen. The code contains only that drill: its name, its description and its steps or settings. It doesn't contain
your name, history or anything else, and nothing is shared unless you choose to.

- **Importing:** on the Import drill screen, the app looks at your clipboard to offer a drill code you have just
  copied. It does this only on that screen, and what it reads stays on your phone.
- **Scanning a QR code:** "Scan QR code" opens a scanner that belongs to Google Play services, not to this app.
  The app never sees the camera picture, only the text in the code, and doesn't ask for camera permission. Play services
  may download the scanner the first time.
- **What Google's scanner library collects:** the library is part of the app and may send this information even if you
  don't scan a code. For diagnostics and usage analytics, Google collects device information (such as manufacturer,
  model and Android version), the app's name and version, a device identifier and an identifier for this installation, and
  technical details such as speed, settings, events and errors. Google says it encrypts this in transit and doesn't pass
  it to third parties. We don't receive it. See the [Google Privacy Policy](https://policies.google.com/privacy) and
  [Google's list](https://developers.google.com/ml-kit/android-data-disclosure).

## Notifications

- **Practice reminders (optional):** local notifications scheduled on your phone when you turn the daily
  reminder on in Settings, or choose a reminder for a training plan. No server is involved.
- **Running drill:** while a footwork drill runs with the screen off, Android shows an ongoing notification
  with Pause and End controls, so the drill can keep timing and calling. Recent
  versions of Android can also show its progress in the status bar and on the lock screen. It never leaves
  the phone.

On Android 13 and newer the app asks for permission before showing notifications; you can change this at
any time in your phone's settings.

## Permissions

| Permission | Why |
|---|---|
| Internet, network state | YouTube searches and playback; showing "You're offline" when there is no connection. |
| Microphone | Voice scoring only, when you turn it on. |
| Health Connect: write exercise | Saves finished drills and matches as workouts, only if you turn it on. |
| Notifications, live updates | Daily and training plan reminders, and the running-drill notification. |
| Run at startup | Re-schedules your reminders after the phone restarts. |
| Foreground service (media playback), keep awake | Keeps a footwork drill timing and calling while the screen is off or the phone is in your pocket. |

## Children

The app is intended for people aged 13 and over. It doesn't knowingly collect personal information from
anyone, and it has no accounts, chat or social features. Drills and results can be shared only through other apps, or by showing a drill as a QR code.

## Deleting your data

- **One drill or match:** open it in Training History or Match History and tap **Delete**.
- **Everything in the app:** Settings › App data › **Reset all app data** erases your history, matches, presets,
  patterns, bookmarks, form videos and settings from the phone. It doesn't clear cookies saved by YouTube's player; to
  remove those too, use your phone's Settings › Apps › Badminton Buddy › Storage › **Clear storage**, or
  uninstall the app.
  It also deletes the workouts the app saved to Health Connect, if the app still has permission.
- **Uninstalling** the app removes everything the app stored on the phone. Workouts already saved to Health
  Connect stay there; delete them in Health Connect.
- **Google backup:** to remove the automatic backup copy, go to your phone's Settings › Google › Backup (or
  Google Drive › Backups) and delete it, or turn off backup.
- **Exported files** (backup or CSV files you saved) aren't touched by the app; delete them where you
  saved them.

Information that YouTube, Google's scanner library or your phone's speech service received is held by them. You can
manage it in your [Google Account](https://myaccount.google.com/data-and-privacy).

Your data stays on your phone until you delete it. Because we never receive it, there's nothing for us to delete on
our side, apart from any emails you sent us (see below).

## If you email us

If you contact us, we receive your email address and whatever you write. We use it only to answer you and fix
problems, because we have a legitimate interest in supporting the app. Our mailbox is provided by Google (Gmail).
We delete these emails when they are no longer needed, at most two years after our last reply, or sooner if you ask.

## Your rights

Depending on where you live (for example in the UK or the EU), you can ask for a copy of the personal information we
hold about you, ask us to correct or delete it, or object to how we use it. In practice that is only the emails
you sent us. Email us at the address below and we'll reply within one month.

If you're unhappy with how we handle your information, please tell us: we'll confirm we received your complaint within
30 days and look into it. You can also complain to your data protection authority. In the UK that is the
[Information Commissioner's Office](https://ico.org.uk/make-a-complaint/).

## How information is protected

The app's storage is private to the app, form videos are also encrypted, and the app uses encrypted (HTTPS)
connections to Google and YouTube.

## Changes

If this policy changes, we'll update this page and the "Last updated" date, and describe significant
changes in the app's release notes.

## Contact

Badminton Buddy is made by Dillon Blyth. For questions about this policy or your information, email
[dillonrblyth29@gmail.com](mailto:dillonrblyth29@gmail.com).
