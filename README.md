# SplitMate 2.0

An offline-first Android app for splitting monthly expenses between roommates,
with an optional **shared Google Drive database**, **roles** (Admin / Editor / User)
and an **audit log**.

## What it does

- Everyone logs expenses as **Joint** (split equally between all roommates) or
  **Personal** (tracked, never split).
- The ledger shows each person's balance and exactly **who owes whom**, using the
  fewest possible transfers. All math is in integer cents, so books always sum to zero.
- **Mark as paid** registers a real-life payment. When everyone is even, an
  Admin/Editor closes the cycle and a fresh count starts; old cycles go to History.
- **Shared database**: the Admin creates a `splitmate-shared.json` file on their
  Google Drive from Settings. Roommates sign in with their own Google account and
  join by pasting the File ID. Every device syncs against that file — P1, P2 and
  P3 can all add expenses and, after sync, everyone (including the Admin) sees
  the union of all expenses, who spent what, and who owes whom.
- **Sync is merge-based, not overwrite-based**: records are unioned by ID and
  deletions use tombstones, so simultaneous edits from several phones don't lose data.
  The app also works fully offline; sync happens on launch and via "Sync now".

## Roles

| | User | Editor | Admin |
|---|---|---|---|
| Add expenses, see balances, mark paid | ✔ | ✔ | ✔ |
| Delete own expenses | ✔ | ✔ | ✔ |
| Delete anyone's expenses, manage roommates, close cycles | | ✔ | ✔ |
| Change Google Drive file/link | | | ✔ |
| Assign roles (make someone Editor, etc.) | | | ✔ |
| View the activity log (who did what, when) | | | ✔ |

Every action (add/delete expense, payments, cycle close, role changes) is written
to the audit log inside the shared file, so the Admin can see what Editors and
Users have been doing. Whoever creates the shared file becomes Admin; the last
Admin can never be demoted or removed.

**Honest note on security:** roles are enforced by the app. Anyone the Drive file
is shared with could technically edit the JSON outside the app. That's the right
trust level for roommates, but it's not cryptographic access control.

## One-time Google Cloud setup (required for Drive sync)

Google requires this for any app that uses Sign-In + Drive. Takes ~10 minutes, free:

1. Go to https://console.cloud.google.com → create a project (e.g. "SplitMate").
2. **APIs & Services → Library** → enable **Google Drive API**.
3. **APIs & Services → OAuth consent screen** → External → fill the app name and
   your email → under **Test users**, add the Google emails of ALL roommates
   (in testing mode only test users can sign in — perfect for a private app).
4. **APIs & Services → Credentials → Create credentials → OAuth client ID →
   Android**. Package name: `com.splitmate.app`. SHA-1: run
   `./gradlew signingReport` in the project (or Android Studio → Gradle panel →
   app → Tasks → android → signingReport) and copy the debug SHA-1.
5. Done — no key file goes into the app; Google matches the package + SHA-1.

If sign-in fails with code 10, the package name or SHA-1 doesn't match. If a
roommate can't sign in, they're probably missing from Test users.

## Everyday flow

1. Admin: Settings → Sign in with Google → **Create shared file (become Admin)**.
2. Admin: open Google Drive, find `splitmate-shared.json`, **share it** with each
   roommate's Google account; also add their emails under Members & roles in the app.
3. Roommates: install the app, Settings → Sign in → paste the File ID → **Join existing**.
4. Everyone adds expenses normally. Sync runs on app launch, or tap **Sync now**.

## Building it

1. Install [Android Studio](https://developer.android.com/studio) (Koala or newer).
2. **File → Open** → select this `SplitMate` folder, let Gradle sync.
3. Run ▶ on a device/emulator with Google Play services.
4. Shareable APK: **Build → Build APK(s)** → `app/build/outputs/apk/debug/app-debug.apk`.

> The Gradle wrapper JAR isn't included; Android Studio handles this automatically.

- Min Android 8.0 (API 26), Kotlin 2.0, Jetpack Compose (Material 3)
- Local mode (no sign-in) still works 100% offline with full access

## Project layout

```
app/src/main/java/com/splitmate/app/
├── MainActivity.kt            # Tabs, FAB, sync-on-launch
├── model/Models.kt            # Data classes, Ledger math, merge logic
├── data/Repository.kt         # State, roles, audit log, JSON persistence
├── drive/DriveSync.kt         # Google Sign-In + Drive v3 (create/download/upload/sync)
└── ui/
    ├── Components.kt
    ├── theme/Theme.kt
    └── screens/               # Home, AddExpense, People, History, Settings
```
