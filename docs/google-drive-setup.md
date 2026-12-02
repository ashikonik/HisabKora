# HisabKora — Step-by-Step Google Drive Backup Setup Guide (`appDataFolder`)

HisabKora backs up your encrypted financial ledger the same way WhatsApp backs up chats to Google Drive:
- Backups are AES-256-GCM encrypted on your phone **before** upload.
- Snapshots are stored inside your Google Drive's private **`appDataFolder`** (`drive.appdata` scope), so they stay hidden from regular Drive folders and only HisabKora can read or restore them.
- HisabKora communicates directly with Google Drive REST API v3 over HTTPS using OAuth 2.0 + PKCE—no proprietary Google Drive SDK is required.

Even without completing this guide, **local encrypted backup/restore** (`.hkbak` files on your phone) and **self-hosted Docker sync** work 100% offline. Follow the steps below only when you want live **Google Drive** cloud backup/restore on your phone.

---

## Step 1: Check Your Signing SHA-1 Fingerprint

Google OAuth 2.0 validates every Android app request against its **Application ID (package name)** and **certificate SHA-1 fingerprint**.

Your local release keystore was generated at `android/keystore/hisabkora-release.jks` (gitignored). To check its SHA-1 anytime:

```bash
# Replace <STORE_PASSWORD> with the value of hisabkora.storePassword in android/local.properties
keytool -list -v \
  -keystore android/keystore/hisabkora-release.jks \
  -alias hisabkora \
  -storepass "<STORE_PASSWORD>" | grep -E "SHA1|SHA256"
```

Current generated local release fingerprint:
- **Release SHA-1:** `6A:34:42:69:0B:5B:54:C0:B2:18:BE:E4:B3:97:D2:59:94:0C:B1:30`

If you also test Drive sign-in with **debug builds**, get your debug SHA-1:

```bash
keytool -list -v \
  -keystore ~/.android/debug.keystore \
  -alias androiddebugkey \
  -storepass android \
  -keypass android | grep SHA1
```

*(Note: If Android Studio / Gradle generated the debug keystore under `.tooling/android-home/debug.keystore`, point `-keystore` there instead.)*

---

## Step 2: Create a Google Cloud Project

1. Open [Google Cloud Console](https://console.cloud.google.com/) and sign in with your Google account.
2. Click the **Project Selector** dropdown at the top-left and choose **New Project**.
3. Name it `HisabKora Backup` and click **Create**.
4. Make sure the newly created `HisabKora Backup` project is selected in the top bar.

---

## Step 3: Enable the Google Drive API

1. In the left navigation menu, go to **APIs & Services → Library**.
2. Search for **`Google Drive API`**.
3. Click **Google Drive API**, then click **Enable**.

---

## Step 4: Configure the OAuth Consent Screen

1. Go to **APIs & Services → OAuth consent screen** (or **Google Auth Platform → Branding / Audience**).
2. Choose **External** as the User Type (unless you have a Google Workspace org), then click **Create**.
3. Fill in the required fields:
   - **App name:** `HisabKora`
   - **User support email:** your email address
   - **Developer contact email:** your email address
4. Click **Save and Continue**.
5. On the **Scopes** step, click **Add or Remove Scopes**, filter for `drive.appdata`, and select:
   - `https://www.googleapis.com/auth/drive.appdata` (*See, create, and delete its own configuration data in your Google Drive*)
   - *(Optional)* `openid` and `email` (to display which Google account is connected in HisabKora)
6. Click **Update → Save and Continue**.
7. On the **Test Users** step (required while the app is in `Testing` status):
   - Click **+ Add Users** and enter the exact Gmail address(es) on your Pixel 7 Pro that will test backup/restore.
8. Click **Save and Continue**.

---

## Step 5: Create OAuth 2.0 Client ID(s) for HisabKora

Because HisabKora uses OAuth 2.0 + PKCE directly from the app without embedding a client secret:

1. Go to **APIs & Services → Credentials** (or **Google Auth Platform → Clients**).
2. Click **+ Create Credentials → OAuth client ID**.
3. Choose **Application type: Android**.
4. Enter:
   - **Name:** `HisabKora Sideload Release` (or create one per variant you run)
   - **Package name:** match the exact `applicationId` of the APK you install:
     - `com.hisabkora.app` (Standard Release)
     - `com.hisabkora.app.sideload` (Sideload Release)
     - `com.hisabkora.app.debug` (Standard Debug)
     - `com.hisabkora.app.sideload.debug` (Sideload Debug)
   - **SHA-1 certificate fingerprint:** paste your Release SHA-1 (or Debug SHA-1 for debug APKs).
5. **Important — Enable Custom URI Scheme Redirects:**
   Under **Advanced settings** on the Android OAuth client (required for OAuth 2.0 PKCE browser redirects like `com.hisabkora.app:/oauth2redirect`), check **Enable custom URI scheme** if shown, **OR** if Google Cloud Console restricts PKCE browser redirects on Android clients, create an **iOS/Desktop/Android** client per Google's Native App PKCE documentation and verify the redirect URI scheme matches `android/app/build.gradle.kts` (`hisabkora.oauthRedirectScheme`).
6. Copy the generated **Client ID** (looks like `1234567890-abcdefg.apps.googleusercontent.com`).

---

## Step 6: Configure HisabKora & Rebuild

1. Open gitignored `android/local.properties` and paste your Client ID:

```properties
hisabkora.googleDriveClientId=1234567890-abcdefg.apps.googleusercontent.com
```

2. Build and install the APK onto your Pixel 7 Pro over ADB:

```bash
cd android
./gradlew :app:assembleSideloadRelease
adb install -r app/build/outputs/apk/sideload/release/app-sideload-release.apk
```

*(For debug builds, use `:app:assembleSideloadDebug` and ensure your debug SHA-1 + `.debug` package name are registered in Step 5.)*

---

## Step 7: Verify WhatsApp-Style Encrypted Backup on Your Phone

1. Open **HisabKora → Account & Backup → Encrypted Google Drive Backup**.
2. Tap **Connect Google Drive** and sign in with a Test User Gmail from Step 4.
3. Set an **Encryption Passphrase** (just like WhatsApp's end-to-end encrypted backup—never lose this passphrase, as Drive cannot decrypt your backup without it) and choose frequency (**Daily**, **Weekly**, or **Manual**).
4. Tap **Back Up Now** and confirm the status updates with timestamp, snapshot size, and `Encrypted on device`.
5. To verify restore: clear app data or install on a test profile, open **Account & Backup → Restore from Google Drive**, sign in, enter your encryption passphrase, and confirm your transactions and merchant rules reappear cleanly.
