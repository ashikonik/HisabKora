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

Current generated keystore fingerprints:
- **Release SHA-1 (`com.hisabkora.app`):** `6A:34:42:69:0B:5B:54:C0:B2:18:BE:E4:B3:97:D2:59:94:0C:B1:30`
- **Debug SHA-1 (`com.hisabkora.app.debug`):** `8E:8A:10:AB:A3:10:F7:30:9A:DC:9E:23:CA:BF:62:20:8B:64:5C:36`

If you test Drive sign-in with another debug keystore, check its SHA-1 via:

```bash
keytool -list -v \
  -keystore ~/.android/debug.keystore \
  -alias androiddebugkey \
  -storepass android \
  -keypass android | grep SHA1
```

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
   - **Name:** `HisabKora Android` (create one per build type you test)
   - **Package name:** match the exact `applicationId` of the APK you install:
     - `com.hisabkora.app` (Release APK with Release SHA-1 above)
     - `com.hisabkora.app.debug` (Debug APK with Debug SHA-1 above)
   - **SHA-1 certificate fingerprint:** paste the matching Release or Debug SHA-1 from Step 1.
5. **Important — Enable Custom URI Scheme Redirects:**
   Under **Advanced settings** on the Android OAuth client (required for OAuth 2.0 PKCE browser redirects like `com.hisabkora.app:/oauth2redirect` or `com.hisabkora.app.debug:/oauth2redirect`), check **Enable custom URI scheme** if shown.
6. Copy the generated **Client ID** (looks like `1234567890-abcdefg.apps.googleusercontent.com`).

---

## Step 6: Configure HisabKora (In-App or Build-Time)

You can configure the Client ID **directly on your phone** without rebuilding:

1. Open **Account & Sync → Encrypted backup** in the HisabKora app.
2. Paste your `...apps.googleusercontent.com` Client ID into **Google Drive OAuth Client ID** and tap **Save Client ID**.
3. Tap **Connect Google Drive** to complete Google sign-in.

*(Optional build-time baking:)* Paste the ID into gitignored `android/local.properties` and rebuild:

```properties
hisabkora.googleDriveClientId=1234567890-abcdefg.apps.googleusercontent.com
```

```bash
cd android
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

*(For debug builds, use `:app:assembleDebug` and ensure your debug SHA-1 + `com.hisabkora.app.debug` package name are registered in Step 5.)*

---

## Step 7: Verify WhatsApp-Style Encrypted Backup on Your Phone

1. Open **HisabKora → Account & Backup → Encrypted Google Drive Backup**.
2. Tap **Connect Google Drive** and sign in with a Test User Gmail from Step 4.
3. Set an **Encryption Passphrase** (just like WhatsApp's end-to-end encrypted backup—never lose this passphrase, as Drive cannot decrypt your backup without it) and choose frequency (**Daily**, **Weekly**, or **Manual**).
4. Tap **Back Up Now** and confirm the status updates with timestamp, snapshot size, and `Encrypted on device`.
5. To verify restore: clear app data or install on a test profile, open **Account & Backup → Restore from Google Drive**, sign in, enter your encryption passphrase, and confirm your transactions and merchant rules reappear cleanly.

---

## Future Development Notes

### Current Capabilities Already Shipped
- **Zero-Config Google Drive via System File Picker (Works Today):** Without creating any Google Cloud project, users can tap **Export `.hkbak`** or **Restore `.hkbak`** in **Encrypted backup**, open the **☰** drawer in Android's system file picker, and choose **Drive** directly to save or restore encrypted snapshots manually.
- **In-App + Build-Time Client ID Support:** The full `appDataFolder` REST v3 client (`DriveAppDataClient`), WorkManager periodic scheduler (`BackupWorker`), AES-256-GCM codec (`BackupArchiveCodec`), singleton PKCE lifecycle store (`OAuthPendingCodeStore`), and custom scheme redirect (`${applicationId}:/oauth2redirect`) are already implemented. Both in-app (`BackupScreen`) and build-time (`android/local.properties` `hisabkora.googleDriveClientId`) Client ID entry work out of the box once an OAuth Client ID is supplied.

### Quick Copy-Paste Summary When Setting Up Later
- **Google Cloud API:** Enable **Google Drive API**
- **OAuth Scope:** `https://www.googleapis.com/auth/drive.appdata`
- **Consent Mode:** `External`, add tester Gmail address(es) under **Test users** while in Testing status
- **Debug Android Client (`app-debug.apk`):**
  - Package: `com.hisabkora.app.debug`
  - SHA-1: `8E:8A:10:AB:A3:10:F7:30:9A:DC:9E:23:CA:BF:62:20:8B:64:5C:36`
  - Redirect URI: `com.hisabkora.app.debug:/oauth2redirect` (enable custom URI scheme)
- **Release Android Client (`app-release.apk`):**
  - Package: `com.hisabkora.app`
  - SHA-1: `6A:34:42:69:0B:5B:54:C0:B2:18:BE:E4:B3:97:D2:59:94:0C:B1:30`
  - Redirect URI: `com.hisabkora.app:/oauth2redirect` (enable custom URI scheme)

### Planned Enhancement: WhatsApp-Style Native Account Picker Sheet
Currently `GoogleDriveOAuthHelper` launches the browser OAuth PKCE flow to avoid proprietary Google Play Services SDK dependencies (`libs.versions.toml`). To replace Chrome redirects with an in-app **"Choose a Google account"** bottom sheet matching WhatsApp's native UX:
1. Still register the Android OAuth Client ID (package + SHA-1) and `drive.appdata` scope in Google Cloud Console (Google requires Cloud registration for all native account pickers as well).
2. Bake the final Client ID into `android/local.properties` (`hisabkora.googleDriveClientId`) so end users never see a Client ID input.
3. Optionally integrate `com.google.android.gms:play-services-auth` (`Identity.getAuthorizationClient(context)`) requesting `Scope("https://www.googleapis.com/auth/drive.appdata")`, feeding the returned access/refresh credential directly into `DriveAppDataClient` and `BackupPreferences`.
