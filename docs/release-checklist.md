# Google Play release checklist

App ID **`app.badmintonbuddy.android`** (permanent once uploaded). Follow these steps in order. Nothing
in Play Console is done yet.

## 0. Before the first upload

- [ ] **Create the upload keystore** (once; see README › Release builds), create `keystore.properties`, and
      store the `.jks` file and both passwords in a password manager.
- [ ] Check `PRIVACY_POLICY_URL` opens the published page (contact email is set), in
      `shared/src/commonMain/kotlin/com/example/badmintonbuddy/AboutScreen.kt`.
- [ ] Publish `docs/privacy-policy.html` at that address. `docs/privacy-policy.md` is the text; after changing it run
      `python3 docs/build-privacy-page.py` and publish the page again.
- [x] Data safety decisions: declare voice audio and the YouTube player (2026-12-27).
- [ ] Make sure the build has a real `YOUTUBE_API_KEY` (in `~/.gradle/gradle.properties`, never committed),
      and in Google Cloud Console restrict the key to the **YouTube Data API v3**. An Android-app
      restriction (package + SHA-1) won't work, because the app doesn't send those headers; use an API
      restriction and quotas instead.
- [ ] Bump `versionCode` for every upload (any track); set `versionName`.
- [ ] `.\gradlew.bat :shared:testAndroidHostTest :androidApp:bundleRelease`, then run the **release build
      device check** in `TESTING_AND_DEMO.md` on a real phone.
- [ ] Keep `androidApp/build/outputs/mapping/release/mapping.txt` for each version (Play usually takes it
      from the bundle automatically; otherwise upload it under App bundle explorer › Downloads), so crash
      stack traces are readable.

## 1. Create the app in Play Console

- [ ] Personal developer account: verify identity, and verify the contact email and phone number.
- [ ] Create app: name, default language, **App** (not game), **Free**, accept the declarations.
- [ ] **Play App Signing**: accept it (Google holds the app signing key; you sign uploads with the upload
      key).

## 2. App content (Policy › App content)

- [ ] **Privacy policy:** the published URL.
- [ ] **Ads:** "No, my app does not contain ads" (you add none). YouTube's embedded player can show YouTube's
      own ads, so read the question's current wording before you answer.
- [ ] **App access:** "All functionality is available without special access" (no login).
- [ ] **Content rating:** complete the IARC questionnaire. Category: *Reference, News, or Educational*
      or *Utility/Productivity/Other*. Answer No to violence, sexuality, language, controlled substances,
      gambling, user-to-user communication, sharing location and digital purchases. Note that the app
      shows **YouTube content** (answer the "unrestricted internet / web content" question honestly if
      asked). Expect *Everyone / PEGI 3*.
- [ ] **Target audience and content:** select **13–15, 16–17 and 18+ only**. Leaving out every age under 13
      keeps the app out of the **Families policy** (and its stricter rules for SDKs and YouTube embeds).
      Answer "No" to "Could your store listing unintentionally appeal to children?" unless you think it
      does.
- [ ] **Data safety:** from `docs/data-safety.md` (answer "Yes"; four data types to declare).
- [ ] **Government app:** No. **Financial features:** none. **Health:** see below. **News app:** No.
- [ ] **Foreground service permissions:** required because pocket mode runs `DrillService` as a
      **`mediaPlayback`** foreground service.
      - Declare the type: *Media playback*.
      - Describe the use: "While a footwork drill runs with the screen off, the app plays spoken corner
        calls and timing ticks. The user starts it by starting a drill, and it ends when the drill is
        paused or ended. An ongoing notification with Pause/End is shown."
      - Provide a **video link** (unlisted YouTube or Drive): start a drill, lock the screen, hear calls,
        show the notification, then press End.
      - Be ready to argue *mediaPlayback* over *specialUse* if a reviewer pushes back. The audio is the
        core of the feature.
- [ ] **Health apps declaration (required: the app writes to Health Connect).** App content › Health apps:
      - Health features: tick **Activity and fitness**.
      - Health Connect data types: **Exercise, write only** (`android.permission.health.WRITE_EXERCISE`). No
        read access.
      - Reason: "When the user turns on 'Save workouts to Health Connect', the app adds each footwork drill,
        training session or badminton match they finish as a badminton exercise session (start time, end time and a generic title),
        so it counts in their fitness history. The app doesn't read any health data."
      - The privacy policy must be live at its public URL first, and `PRIVACY_POLICY_URL` must point to it: the
        Health Connect permission screen links to it through the app. It must cover Health Connect (the draft
        does).
      - Do this before sending any build with this permission for review, including the closed test.
- [ ] **Advertising ID:** "No" (the app doesn't use it; no `AD_ID` permission in the merged manifest. Check
      with the command in `docs/data-safety.md`).

## 3. Store listing (Grow › Store presence › Main store listing)

- [ ] Name, short and full descriptions from `docs/store-listing.md`.
- [ ] App icon 512 × 512, feature graphic 1024 × 500, the phone and foldable screenshots, all in `docs/store/`.
- [ ] Category: **Sports** (or Health & Fitness). Tags: badminton, training, sports.
- [ ] Contact email (required) and website (optional; the privacy policy site works).

## 4. Closed test (required for new personal accounts)

- [ ] Testing › Closed testing › create a track (e.g. "Beta"), upload the `.aab`
      (`androidApp/build/outputs/bundle/release/Badminton Buddy-release.aab`).
- [ ] Add testers (a Google Group or an email list) and share the opt-in link.
- [ ] **At least 12 testers must be opted in for at least 14 continuous days.** The clock only runs while
      ≥ 12 are opted in at the same time, so recruit 15–20 to allow for drop-outs, and make sure they
      actually install the app.
- [ ] Push at least one update during the test (bump `versionCode`) and act on feedback. The production
      application asks what you changed.
- [ ] Keep notes: number of testers, feedback received, and the fixes you made.

## 5. Apply for production access

- [ ] Dashboard › **Apply for production** (available after the 14 days). Answer the questions about the
      closed test (how you recruited testers, engagement, feedback and changes) and readiness. A review
      usually takes about 7 days.

## 6. Production release

- [ ] Production › Create release: upload a fresh `.aab` (higher `versionCode`), with release notes.
- [ ] Countries: choose where to publish.
- [ ] Consider a **staged rollout** (e.g. 20%), and watch Android vitals (crashes/ANRs) for R8-only
      problems.
- [ ] Send for review, then publish.

## After launch

- [ ] Every update: bump `versionCode`, run the release device check, keep the mapping file, and update
      Data safety and the privacy policy if anything about data, permissions or SDKs changed.
- [ ] Target SDK: Play raises the minimum every year (currently 36 for new apps and updates; the app
      targets 37).
