# Intent

Start each morning with intent: a fixed alarm, a short routine of your own, then
pomodoros on one thing, with a plain log of what happened. No streaks. An Android app (the Play
package stays `com.rudnam.morning`) and a web app at https://intent.rudnam.com
for pomodoros at the laptop, kept in step when you sign in with Google. The
phone works without signing in.

- **Alarm:** a time for each weekday (or off). No snooze. It rings as an alarm
  (through silent mode and Do Not Disturb), rising from quiet over 30 seconds, and
  opens over the lock screen as a ten-second sunrise: stars fade as the sky warms
  through the blue hour and the sun comes up. "Skip the next alarm" skips one day
  and turns itself back off.
  The sound is the phone's own alarm sound or one of Intent's three (Marimba,
  Bell, Pulse; `sounds/make.py`), chosen with a few seconds' preview.
  Signed in, it can also be set in the web app (Alarm) or by Claude; the phone
  takes the change in on its next sync (at once while open, otherwise within
  about an hour, `sync/SyncWorker.kt`) and the web says until it has.
- **Routine:** a short checklist of your own (Stretch, Shower…), set up in
  Settings (tap to rename, drag to reorder). Today shows it under Focus; a tick
  fills the circle, draws the mark and strikes the name through, and once all is
  ticked the card folds to Routine · Done (tap to open it again). It never takes
  the orange. Two home-screen widgets (`widget/Widgets.kt`, plain RemoteViews):
  the whole list (4×3), whose rows are checkboxes so the launcher plays the tick
  the moment one is touched, and the next item only (4×1), whose tick pops in
  before the next item rolls up. Both fold to Done, fading across. Names there are
  struck through at once (widgets can't animate text). They redraw on any change
  and at 04:00.
- **Focus:** 25/5 pomodoros that repeat until Stop (held, so a stray tap can't end
  one). The label chip opens a sheet to pick what you're working on (recent
  labels a tap away) and the length. A running pomodoro opens full screen. One
  dry marimba note marks each start and a lower one each end, with a buzz and a
  lock-screen notice (`sounds/make.py` makes both; the channels "Pomodoro
  starts" and "Pomodoro ends" set their volume). On Android 16 the countdown is
  a Live Update: a chip in the status bar.
- **Log:** one row per morning, newest first, with an adaptive timeline of its
  pomodoros. A day with nothing shows a dash. Tap a row to fix its routine ticks
  or delete pomodoros (a timer left running, say); the web's Log deletes them too.
- **Updates:** when Play has a newer version, a card under the morning offers it
  (Update opens Play's own update screen; Later waits for the next version). It
  stays away during a pomodoro, which an update would end. `update/Updates.kt`.

Days run from 04:00 to 04:00, so a pomodoro at 00:30 belongs to the day before.
The phone keeps everything in one DataStore file, which Android's Auto Backup
copies to your Google account (the sign-in token is left out). The design and
its reasons are in the spec: https://claude.ai/artifact/TvDMpFUrV5uryg44qwNa5W

## Web app and sync

The server (`cmd/server`, `internal/`) is Go with SQLite (`/data/app.db` on the
`data` volume, copied hourly to `/data/backup/app.db`; in production Litestream
on the host also streams it to S3). Releases before it kept `intent.db` in the
`intent_data` volume, which the app copies across on its first start; the React app (`web/`) is built into
the binary. `/` is the landing page and `/app/` the app: Today (the label, the
length, Start, the routine, this morning and this week), a bare full-screen timer while a
pomodoro runs (the tab title counts down; Space pauses), the Log and the Alarm
(the week's times, skipping the next one and the sound, as on the phone).

- **Sign-in:** Google. The web gets a cookie; the phone opens the browser and
  comes back through `com.rudnam.morning://auth` with a one-time code it trades
  (with its PKCE secret) for a token. `ALLOWED_EMAILS` limits who may sign in.
- **Sync:** each device sends a morning when it changes (`PUT
  /api/mornings/{day}`) and asks for what changed since its last revision (`GET
  /api/sync?after=N`). The server merges: pomodoros are a union by start time
  (less those deleted, whose start times it keeps so no device brings them back),
  routine ticks go item by item to the newest change (each tick carries its
  time). The label, lengths and routine items (`PUT /api/settings`; a client
  that sends no routine keeps the stored one), the alarm (`PUT /api/alarm`) and
  the running pomodoro (`PUT /api/focus`) go to the newest write. The phone rings
  the alarm; when it takes in one set elsewhere it says so (`POST
  /api/alarm/received`), which the web shows. A pomodoro running on one device
  shows on the other, which can't stop it; Claude can stop either (each session
  carries the start of its `run`, and the server refuses more from a stopped one).
- **MCP:** `https://intent.rudnam.com/mcp` (Streamable HTTP, OAuth with dynamic
  client registration), for Claude: `get_today`, `get_history` (with the routine
  items missed most), `stop_pomodoro`, `delete_pomodoros`, `set_focus_label`, `set_routine_done`, `get_alarm`,
  `set_alarm`, `skip_next_alarm` and `set_alarm_sound`.

```sh
cd web && npm ci && npm test && npm run build && cd ..
go test ./...
cp .env.example .env && docker compose up -d --build   # http://localhost:8080
```

`DEV_SIGNIN_EMAIL` turns on `POST /api/auth/dev` (localhost only) to sign in
without Google. For the web app's dev server, `go run ./cmd/server` and `npm run
dev` in `web/` (it proxies the API to :8080).

**Production** runs on the rudnam-infra instance as the app `intent`: every push
to main that passes CI builds the image, pushes it to ECR and deploys it
(`.github/workflows/ci.yml`, `deploy/aws.yml`), once the repo variables
`AWS_DEPLOY_ROLE_ARN` and `DEPLOY_BUCKET` are set. Its settings are the SSM
parameter `/rudnam/intent/env`: `DOMAIN=intent.rudnam.com`, `GOOGLE_CLIENT_ID`,
`GOOGLE_CLIENT_SECRET` and `ALLOWED_EMAILS`.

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
  service account needs release rights on the app in the Play Console's
  Users and permissions. Until those are set, CI makes the GitHub release and
  warns that the .aab needs uploading by hand.
- **What's new** in each release is the first line of each commit that changed
  the app since the last one (`release/release-notes.sh`).
