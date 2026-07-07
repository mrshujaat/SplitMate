# SplitMate

A roommate expense-splitting app for Android. One person (the **Admin**) hosts a shared
database file on their Google Drive; everyone else connects to it with a File ID. All
expenses, loans, disputes and payments sync automatically between phones.

- **Package name:** `com.splitmate.app`
- **Database file on Drive:** `splitmate-shared.json` (never delete or recreate it — it IS your data)
- **Media folder on Drive:** `SplitMate Media` (payment proofs & receipt photos)

---

## 1. Google Drive API setup (one time, Admin only)

The app talks to Google Drive through the official Drive API. You need a free Google
Cloud project with the API enabled and an Android OAuth client.

### 1.1 Create / open the project
Go to the Google Cloud Console: **https://console.cloud.google.com**
Create a project (any name, e.g. `SplitMate`) or open your existing one.

### 1.2 Enable the Google Drive API
Direct link: **https://console.cloud.google.com/apis/library/drive.googleapis.com**
Select your project → click **Enable**.

### 1.3 Configure the consent screen (Google Auth Platform)
Link: **https://console.cloud.google.com/auth/branding**

1. **Branding:** app name `SplitMate`, your email as support/contact. Save.
2. **Audience:** keep the app in **Testing** mode.
3. Still under Audience → **Test users** → **Add users** → add the **Google email of
   every roommate who will use the app, including your own**. Anyone not listed here
   will get *sign-in failed* in the app.

### 1.4 Create the Android OAuth client
Link: **https://console.cloud.google.com/apis/credentials**

1. **Create credentials → OAuth client ID → Android**
2. Name: `SplitMate Android`
3. Package name: `com.splitmate.app`
4. SHA-1: on the PC that builds the app, run
   ```
   keytool -list -v -keystore "%USERPROFILE%\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
   ```
   Copy the **SHA1** line into the form. Create.

> Every phone must install the APK built on **this** PC (same debug keystore = same
> SHA-1). If someone builds their own APK on another PC, sign-in fails with code 10/12501.

### 1.5 Build and install
```
.\gradlew clean assembleDebug
```
APK: `app\build\outputs\apk\debug\app-debug.apk` → install on **all** phones.

---

## 2. Creating the shared database (Admin)

1. Open SplitMate → **Settings** → **Sign in with Google** (Admin's account).
2. **Create new shared file (become Admin)** — this puts `splitmate-shared.json` on
   your Drive and shows a **File ID**.
3. Send that File ID to your roommates (WhatsApp, etc.).
4. Add each roommate on the **People** tab (**Add Member**, 1 email = 1 person).

---

## 3. Sharing tutorial — THE step people miss

Adding a member **inside the app does NOT give them access to the Drive file.**
Google Drive permissions are separate, and the Admin must grant them by hand.
If you skip this, members get **404 / "Could not open file"** when connecting.

### 3.1 Share the database file
1. Open **https://drive.google.com** signed in as the **Admin**.
2. Find **`splitmate-shared.json`** (it's in *My Drive*).
3. Right-click → **Share**.
4. Enter each roommate's Google email (the exact email you added in the app).
5. Set the role to **Editor** — *Viewer is not enough; the app must write to the file.*
6. Untick "Notify people" if you like → **Share / Send**.

### 3.2 Share the media folder (if you use proofs & receipt photos)
1. In the app: **Settings → Shared media folder → Create media folder** (Admin, once).
2. Back in **drive.google.com**, find the folder **`SplitMate Media`**.
3. Right-click → **Share** → same roommate emails → role **Editor** → Share.

Files uploaded into the folder inherit its sharing, so everyone can view every
proof and receipt automatically.

### 3.3 Members connect
On each roommate's phone: **Settings → Sign in with Google** (their own account) →
paste the **File ID** → **Connect to existing file**. They're auto-added to People
(pending the Admin's rename/approval) and auto-sync takes over from there.

---

## 4. Quick troubleshooting

| Symptom | Cause → fix |
|---|---|
| Sign-in failed (code 10 / 12501) | SHA-1 or package mismatch → recheck step 1.4; make sure this APK was built on the Admin's PC |
| Sign-in failed, account blocked | Email not in **Test users** → add it in step 1.3 |
| "Could not open file" / 404 when connecting | Drive file not shared with that member → do step 3.1, role **Editor** |
| Proof/receipt upload fails for a member | Media folder not shared → do step 3.2 |
| Changes not appearing on other phones | Check **Settings → Shared database** status line ("Synced at …" / error reason); app must be open (foreground) to pull |
| Push notifications / realtime chat missing | Optional Firebase setup — see `FIREBASE-SETUP.md` |

---

## 5. Rules of thumb

- **Never recreate** `splitmate-shared.json` — connect to the existing File ID, even after reinstalling.
- New roommate = three actions: add in app (People) **+** share the file (3.1) **+** share the media folder (3.2).
- Loan repayments are recorded on the **Loans** tab, not as normal payments.
- The Admin's CSV export (Settings) opens directly in Excel.s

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
