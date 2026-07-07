# Firebase setup (enables Chats + Push notifications)

The app works fully WITHOUT this — chats/push just stay off until you do it.
Takes ~15 minutes, one time, by the Admin only.

## 1. Create the Firebase project
1. Go to https://console.firebase.google.com → "Add project".
2. IMPORTANT: instead of a new name, pick your EXISTING Google Cloud project
   (the one with your SplitMate OAuth client) from the dropdown. This keeps
   everything in one project.
3. Disable Google Analytics (not needed) → Create.

## 2. Register the Android app
1. In the Firebase console → Project overview → Android icon.
2. Package name: `com.splitmate.app`. Register app.
3. You can SKIP downloading google-services.json (we configure manually).

## 3. Get the 4 config values
Project settings (gear icon) → General → your Android app:
- **Project ID** (e.g. `splitmate-4a1b2`)
- **App ID** (e.g. `1:839305300263:android:ab12cd34ef56`)
- **API key** (Web API Key on the same page, `AIzaSy…`)
- **Sender ID** = Project number (Cloud Messaging tab or General page)

Paste all four into
`app/src/main/java/com/splitmate/app/firebase/FirebaseConfig.kt`,
replacing the PASTE_ placeholders. Rebuild and reinstall on ALL phones.

## 4. Enable Anonymous sign-in
Firebase console → Build → Authentication → Get started →
Sign-in method → Anonymous → Enable.

## 5. Create the Firestore database
Build → Firestore Database → Create database → Production mode →
pick a region near you (e.g. europe-west) → Enable.
Then open the "Rules" tab and paste the contents of
`firebase-functions/firestore.rules` → Publish.

## 6. Deploy the push function (needs the Blaze plan)
Push notifications need one tiny Cloud Function. Cloud Functions require the
Blaze (pay-as-you-go) plan — you must add a card, but the free allowance
(2M invocations/month) means a roommate group costs ~$0.

On your PC:
```
npm install -g firebase-tools
firebase login
cd firebase-functions
firebase init functions   # choose "Use an existing project", pick yours,
                          # JavaScript, don't overwrite index.js/package.json
firebase deploy --only functions
```

## 7. Done — how to verify
- Chats tab now shows "New chat" instead of setup instructions.
- Add an expense on phone A → phone B gets a notification within seconds.
- If chat works but no pushes arrive: check step 6 deployed without errors,
  and that phones granted the notification permission (Android 13+ asks once).

## Costs, honestly
Firestore free tier: 50K reads + 20K writes per DAY — a roommate group uses
a tiny fraction. Functions free allowance covers it entirely. Expected bill: $0.
