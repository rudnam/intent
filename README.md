# Morning

An Android app for one purposeful hour each morning. A fixed alarm, a walk, then
pomodoros on one thing, with a plain log of what happened. No account, no server,
no streaks.

- **Alarm:** a time for each weekday (or off). No snooze. It rings as an alarm
  (through silent mode and Do Not Disturb), rising from quiet over 30 seconds, and
  opens over the lock screen as a ten-second sunrise: stars fade as the sky warms
  through the blue hour and the sun comes up. "Skip the next alarm" skips one day
  and turns itself back off.
- **Walk:** Start and Done stamp the times; Skip today for rain. While it lasts, a
  notification counts up, with Done on it (a Live Update on Android 16).
- **Focus:** 25/5 pomodoros (lengths in Settings) that repeat until Stop, with a
  chime at the end of each focus and break. One pomodoro is the floor. They're
  labelled with what you're working on, e.g. "Full Stack Open". On Android 16 the
  countdown is a Live Update: a chip in the status bar, as Maps shows a route.
- **Log:** one row per morning, newest first. A day with nothing shows a dash.
  Tap a row to fix its walk.
- **Updates:** when Play has a newer version, a card under the morning offers it
  (Update opens Play's own update screen; Later waits for the next version). It
  stays away during a pomodoro, which an update would end. `update/Updates.kt`.

Days run from 04:00 to 04:00, so a pomodoro at 00:30 belongs to the day before.
Everything is kept on the phone in one DataStore file, which Android's Auto Backup
copies to your Google account. The design and its reasons are in the spec:
https://claude.ai/artifact/TvDMpFUrV5uryg44qwNa5W

## Building

JDK 21 and the Android SDK (`local.properties` gives `sdk.dir`).

```sh
./gradlew assembleDebug                 # app/build/outputs/apk/debug
./gradlew testDebugUnitTest             # scheduling, the 04:00 day, the log rows
./gradlew recordRoborazziDebug          # every screen as a PNG in app/build/outputs/roborazzi
```

The code: `model/` (days, the alarm schedule, log rows: plain Kotlin, unit
tested), `data/Store.kt` (DataStore), `alarm/` (`setAlarmClock`, the ringing
service, rescheduling after a restart or a clock change), `focus/` (the pomodoro
timer, a foreground service) and `ui/` (Compose).

## Releases

Every push to main that passes CI and changes the app makes a release
(`.github/workflows/release.yml`). The build gets versionCode n+1 after the last
`android-n` GitHub release and is signed with the upload key. The .apk and .aab
are kept as the GitHub release, and the .aab is sent to the Play Console's
internal testing track, where the app offers it a few minutes later.

- **Upload key:** `~/.config/morning/morning.jks` with its passwords in
  `passwords.env` beside it, linked into the git-ignored `keystore/`. CI has it as
  the `android-release` environment's secrets `ANDROID_KEYSTORE_BASE64`,
  `ANDROID_KEYSTORE_PASSWORD` and `ANDROID_KEY_PASSWORD`, usable only from main.
  Its certificate's SHA-256 is `UPLOAD_CERT_SHA256` in release.yml. Google Play
  App Signing holds the app signing key, so a lost upload key can be reset in
  the Play Console.
- **Play upload:** no key is stored. `release/play-upload.sh` trades GitHub's OIDC
  token for Google credentials (workload identity federation) as the
  play-publisher service account. The environment's variables
  `GCP_WORKLOAD_IDENTITY_PROVIDER` (the `rudnam-morning` provider of the `github`
  pool, which only lets in this repo's `android-release` jobs on main) and
  `PLAY_SERVICE_ACCOUNT` say which; the
  service account needs release rights on Morning in the Play Console's
  Users and permissions. Until those are set, CI makes the GitHub release and
  warns that the .aab needs uploading by hand.
- **What's new** in each release is the first line of each commit that changed
  the app since the last one (`release/release-notes.sh`).
