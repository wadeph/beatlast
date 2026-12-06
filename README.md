# IronLog

Native Android bodybuilding tracker. Kotlin, Jetpack Compose, Room, WorkManager.

The app is offline-first: every set is written to the local database the moment you tap,
and Google Drive sync is optional and runs in the background.

---

## 1. What is in this project

```
app/src/main/java/com/ironlog/app/
├── data/
│   ├── db/            Room entities, DAOs, database
│   ├── seed/          Built-in exercise library and the editable Push/Pull/Legs examples
│   ├── WorkoutRepository.kt   Single entry point for all training data operations
│   └── BackupFile.kt  Manual backup format
├── domain/            Pure Kotlin: unit conversion, progression cue, weekly volume, history
├── sync/
│   ├── MergeEngine.kt     Three-way merge, conflict detection
│   ├── SyncCoordinator.kt One sync pass: read, merge, apply, write
│   ├── LocalSyncStore.kt  Local database <-> sync records
│   ├── DriveBackend.kt    Storage abstraction
│   ├── SimulatedDriveBackend.kt  In-memory stand-in (tests and diagnostics)
│   └── drive/GoogleDriveBackend.kt  Real Drive appDataFolder over REST v3
└── ui/                Compose screens: Train, Routines, Progress, workout, Settings
```

Three top-level destinations: **Train**, **Routines**, **Progress**. Settings is the gear icon.
When a session is running, **Resume workout** is the first and largest element on Train.

---

## 2. Build and install

Requirements: JDK 17 or newer, Android SDK with platform 36.

```bash
# point the build at your SDK
echo "sdk.dir=/path/to/Android/sdk" > local.properties

# build the debug APK
./gradlew :app:assembleDebug

# install on a connected device or running emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

In Android Studio: open the project root, let Gradle sync, then **Run > Run 'app'**.

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Tests

```bash
./gradlew :app:testDebugUnitTest        # JVM unit tests, no device needed
./gradlew :app:connectedDebugAndroidTest # needs a device or emulator
```

---

## 3. Configuring Google Drive OAuth

Sync is off by default. You can log workouts, finish them and use the whole app without ever
signing in. The steps below are only needed for sync.

### 3.1 Create the OAuth client

1. Open the [Google Cloud console](https://console.cloud.google.com/), create a project (or
   pick an existing one).
2. **APIs & Services > Library**, enable **Google Drive API**.
3. **APIs & Services > OAuth consent screen**: choose *External* (or *Internal* for a
   workspace), fill in the app name and your email, and add the scope
   `https://www.googleapis.com/auth/drive.appdata`.
   This scope grants access **only to the hidden per-app folder IronLog creates**. The app
   cannot see any of your regular Drive files.
4. **APIs & Services > Credentials > Create credentials > OAuth client ID**.
5. Application type: **Android**.
6. Package name: `com.ironlog.app`
7. Signing certificate SHA-1: the fingerprint of the certificate you sign with.

### 3.2 Getting your SHA-1

For the debug build used by `assembleDebug`:

```bash
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey \
        -storepass android -keypass android | grep SHA1
```

On Windows the keystore is at `%USERPROFILE%\.android\debug.keystore`.

On this machine the debug certificate reports:

```
SHA1: E4:99:39:87:F6:5B:F1:A9:89:F5:3F:74:1F:E8:03:BE:38:3C:02:74
```

If you sign a release build, add that certificate's SHA-1 as a **second** OAuth client (same
package name, different fingerprint). Google matches on package name **and** certificate, so a
mismatch produces an "app not authorized" error at sign-in.

### 3.3 Using sync

1. Open **Settings**, turn on **Enable sync**.
2. Tap **Connect Google account** and pick an account.
3. The first sync runs in the background. **Sync now** forces one immediately.

On a second phone: install the app, connect the same account, and the existing routines,
custom exercises and history come down. A fresh install never replaces an existing Drive
history — see below.

---

## 4. How sync works

### Records and revisions

Every synced row (exercise, routine, routine exercise, session, session exercise, set,
preferences) carries:

| field | meaning |
| --- | --- |
| `rev` | increments on every local write |
| `revId` | `"<deviceId>:<rev>"`, globally unique per write |
| `syncedRevId` | the revision this device last shared with Drive (the merge base) |
| `deleted` | tombstone, so an intentional deletion propagates |

The whole state is one JSON document in the app's Drive appDataFolder. Writes use
`If-Match` with the file's ETag, so a concurrent write from another device is rejected and
retried against the fresh version rather than silently overwriting it.

### Merge rules

For each record the merge base is `syncedRevId`:

- local unchanged, remote changed → adopt remote
- local changed, remote unchanged → publish local
- both unchanged → nothing to do
- both changed → **conflict**: local stays provisional, both versions are preserved in a
  conflict record that is itself synced

The merged document is always the union of both sides' keys, so a record that exists on only
one device is never dropped. This is what makes two workouts logged offline on two phones both
appear, exactly once.

### Fresh-install protection

If the local database holds no user data and Drive already has records, the sync pass pulls
and **skips the write entirely**. A freshly installed app cannot overwrite an existing
history. This is covered by a test.

### Conflicts

When both devices change the same record before syncing, both versions are stored and listed
under **Settings > Conflicts**, labelled *This device* and *Other device*. You choose which to
keep; the chosen version is written as a new revision descending from the highest revision
either side had, so both devices converge.

### Status

Settings shows the state (Off, Not connected, Syncing, Up to date, Changes pending, Reconnect
required, Error), the last successful sync time, and how many local changes are still waiting.

---

## 5. Units

All weights are stored in **kilograms**. Switching between kg and lb in Settings changes only
what is displayed; recorded values are never rewritten. Round-tripping 80 kg through pounds
and back returns 80 kg.

---

## 6. Manual backup

**Settings > Manual backup > Export** writes a JSON file containing the full local database.
**Import** reads such a file back. On import, a row is replaced only when the backup's
revision is at least as new as the local one, so importing an old file cannot silently roll
data back.

---

## 7. Verification status

Be aware of what was and was not exercised.

### Verified with a real Google account

**Nothing.** No Google account was used at any point. The OAuth consent flow, the
`drive.appdata` scope grant, and the live Drive REST transport in
`sync/drive/GoogleDriveBackend.kt` have **not** been run against Google. Follow section 3 to
set that up.

### Verified with simulated Drive responses

`SimulatedDriveBackend` is an in-memory stand-in that reproduces optimistic concurrency
(rejects a write with a stale expected version) and a shared account (two handles over one
store). These checks ran against real Room databases on an Android 16 emulator:

| Check | Result |
| --- | --- |
| Offline workouts on two devices both appear, exactly once | pass |
| Fresh install pulls existing history without overwriting | pass |
| Seeded fresh install still preserves remote history | pass |
| Second device connecting the same account gets data back | pass |
| Intentional deletion preserved across devices | pass |
| Concurrent edits to the same set keep both versions | pass |
| Resolving a conflict with either version | pass |
| Pending-change count before and after sync | pass |
| Sync is idempotent | pass |
| Concurrent Drive writes retried, not clobbered | pass |

### Verified in the running app (emulator, manual UI walkthrough)

- Logged Push: bench press 80 kg × 10, 9, 8
- Left the app mid-session (force-stopped, returned to the launcher), reopened it: **Resume
  workout** was at the top, set 1 was still completed, and the rest timer showed the correct
  remaining time computed from the persisted end time
- Finished the session; it appeared under Recent workouts
- Started Push again: previous results showed `80 × 10`, `80 × 9`, `80 × 8` on rows 1, 2, 3
- Tapped a previous result to copy it into today's set
- Completed a working set: rest timer started, +30s and Skip worked, an Undo snackbar appeared
- Progress: Chest showed 3 working sets (warm-ups excluded); tapping it listed the
  contributing exercise
- Settings: switched kg → lb (80 kg displayed as 176.37 lb) and back to kg (80 kg),
  confirming recorded weights are untouched

### Automated tests

- 50 JVM unit tests: unit conversion, progression cue, weekly volume with warm-up exclusion,
  history highlighting, merge engine (directions, deletions, conflicts, pull-only guard)
- 27 instrumented tests on an Android 16 emulator: main flow, resume, rest timer, undo,
  mid-workout changes, bodyweight, unit switching, backup round trip, two-device sync

---

## 8. Design decisions worth knowing

- **Mid-workout changes stay in the session.** Adding or removing an exercise during a
  workout does not touch the routine. On finish, if the structure changed, you are asked
  whether to update the routine.
- **Rest timer uses a persisted wall-clock end time.** Locking the phone, switching apps or
  reopening the app shows the correct remaining time rather than restarting the countdown.
- **Warm-up sets never start the rest timer** and never count toward weekly volume or the
  progression cue.
- **Progression cue is opt-in per exercise and globally.** The cue is computed from the last
  finished session; applying it is always your decision, and you choose whether it applies to
  this session only or also updates the routine.
- **Bodyweight exercises** record weight 0 with a bodyweight flag, so extra load can still be
  added and the history stays consistent.
