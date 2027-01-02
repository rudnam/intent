# Intent

A few habits of your own and pomodoros on one thing at a time, with your
progress to look back on. No streaks. An Android app (the Play
package stays `com.rudnam.morning`) and a web app at https://intent.rudnam.com
for pomodoros at the laptop, kept in step when you sign in with Google. The
phone works without signing in.

- **Habits:** each is due every day, on set days, or a number of times a week, and is
  ticked or done by a pomodoro: one that runs its full length, labelled with the
  habit's name (`model/Habit.kt`, `habits.ts` and `sync/habit.go` work this out from
  the log, so deleting the pomodoro takes it back; a renamed habit keeps its former
  names for its older ones). Today lists them, each with its week, Su to Sa: filled
  when done, a ring when it was due, a speck when it wasn't asked for. A name opens the
  last twelve weeks; the play button starts a pomodoro on that habit. A day out can be
  skipped (tap the date on Today, or the day in Progress): nothing is due on it, it
  leaves the counts, and what was done anyway still counts. Add, change and
  reorder them in Settings (on the web, under Edit).
- **Widgets** (`widget/Widgets.kt`, plain RemoteViews): today's habits with their week
  (4×3; the names alone when made narrow), and the next one only (4×1), which counts down
  while a pomodoro runs. Rows to tick are checkboxes, so the launcher plays the tick the
  moment one is touched (Android 12 and later). They redraw on any change and at 04:00.
- **Motion:** a tick fills and draws its mark, then today's dot fills: all within 300 ms,
  springs on the phone and transitions on the web, so a second tap turns either back
  from where it is. The system's setting for less motion is respected.
- **Focus:** 25/5 pomodoros that repeat until Stop (held, so a stray tap can't end
  one). The label chip opens a sheet to pick what you're working on (recent
  labels a tap away) and the length. A running pomodoro opens full screen. One
  dry marimba note marks each start and a lower one each end, with a buzz and a
  lock-screen notice (`sounds/make.py` makes both; the channels "Pomodoro
  starts" and "Pomodoro ends" set their volume). On Android 16 the countdown is
  a Live Update: a chip in the status bar.
- **Progress:** a month of days, each a ring that fills with the share of its habits done
  (those due, or done anyway) and is filled in when all were; none on a skipped day. The
  chosen day is under it, on the phone and the web: tick its habits, skip it, or tap a
  pomodoro to delete it (a timer left running, say).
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
length, Start, the habits, today's pomodoros and this week), a bare full-screen timer while a
pomodoro runs (the tab title counts down; Space pauses) and Progress.

- **Sign-in:** Google. The web gets a cookie; the phone opens the browser and
  comes back through `com.rudnam.morning://auth` with a one-time code it trades
  (with its PKCE secret) for a token. `ALLOWED_EMAILS` limits who may sign in.
- **Sync:** each device sends a morning when it changes (`PUT
  /api/mornings/{day}`) and asks for what changed since its last revision (`GET
  /api/sync?after=N`). The server merges: pomodoros are a union by start time
  (less those deleted, whose start times it keeps so no device brings them back),
  ticks go habit by habit to the newest change (each tick carries its
  time). Journal entries from before the journal was
  removed are kept, as plain text, and merged for phones not yet updated
  (`internal/sync/journal.go`). The label, lengths and habits (`PUT /api/settings`, as
  `routine`; what a client from before habits leaves out is kept) and the running pomodoro (`PUT
  /api/focus`) go to the newest write. The server still takes in the alarm that
  phones not yet updated send (`internal/sync/alarm.go`). A pomodoro running on one device
  shows on the other, which can't stop it; Claude can stop either (each session
  carries the start of its `run`, and the server refuses more from a stopped one).
- **MCP:** `https://intent.rudnam.com/mcp` (Streamable HTTP, OAuth with dynamic
  client registration), for Claude: `get_today`, `get_history` (with the habits
  missed most, and week by week those that are a number of times a week), `stop_pomodoro`, `delete_pomodoros`, `set_focus_label`, `set_routine_done` and `set_day_skipped`.
  Journal entries are never included.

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
./gradlew testDebugUnitTest             # the 04:00 day, habits, the screens
./gradlew recordRoborazziDebug          # every screen as a PNG in app/build/outputs/roborazzi
```

The code: `model/` (days, habits: plain Kotlin, unit tested),
`data/Store.kt` (DataStore), `focus/` (the pomodoro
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
