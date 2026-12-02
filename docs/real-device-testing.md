# Real-Device Testing Guide (USB ADB / Pixel 7 Pro)

Use this checklist to install and test the unified HisabKora app (receipt scanning + SMS loading + sync + Drive backup) on a physical Android phone connected over USB without any external servers.

## 1. Enable USB Debugging & Authorize Host

1. On the phone, open **Settings -> About phone** and tap **Build number** 7 times.
2. Open **Settings -> System -> Developer options** and turn on **USB debugging**.
3. Connect the phone via USB (set USB mode to **File transfer** or keep it awake) and tap **Allow USB debugging** (check *Always allow from this computer*) when the RSA prompt appears.
4. Confirm authorization from the repo root:

```sh
./.tooling/android-sdk/platform-tools/adb devices -l
```

If it shows `unauthorized`, restart ADB using your host key directory:

```sh
./.tooling/android-sdk/platform-tools/adb kill-server
./.tooling/android-sdk/platform-tools/adb start-server
./.tooling/android-sdk/platform-tools/adb devices -l
```

## 2. Start Local Stack & Reverse Backend Port

```sh
docker compose -f infra/docker-compose.yml up -d
curl http://127.0.0.1:3000/api/v1/health

./.tooling/android-sdk/platform-tools/adb reverse tcp:3000 tcp:3000
```

Because `android/local.properties` sets `hisabkora.apiBaseUrl=http://127.0.0.1:3000/`, the phone talks directly to your laptop's local Fastify + Postgres stack over USB.

## 3. Install the Unified App

```sh
./.tooling/android-sdk/platform-tools/adb install -r \
  android/app/build/outputs/apk/debug/app-debug.apk
```

Launch from host:

```sh
./.tooling/android-sdk/platform-tools/adb shell am start -W \
  -n com.hisabkora.app.debug/com.hisabkora.app.presentation.MainActivity
```

If switching from the older split dual-flavor build (`v1.0-dual-flavor`), uninstall `com.hisabkora.app.sideload.debug` so only one **HisabKora** launcher icon remains.

## 4. Verify On-Device Scenarios

1. **Offline Ledger & Wallets:** Add cash/bKash/bank entries -> verify `Home` & `Accounts` balances remain intact offline.
2. **Receipt OCR + Duplicate Merge:** Tap Camera FAB -> take photo or choose Gallery image -> verify parsed amount/merchant/date -> save & verify thumbnail in details, or merge with matching SMS entry.
3. **SMS Auto-Capture & Inbox Loading:** Open **Review** tab -> tap **Scan SMS inbox** (grant `READ_SMS` & `RECEIVE_SMS`), verify automatic parsing for `bKash`, `Nagad`, `Rocket`, `Upay`, BD banks/cards, utilities, `TxnID` deduplication, and inline categorisation.
4. **Analytics & Export:** Open **Analytics** tab -> check donut & daily bars -> **Export PDF** and **Export Excel** -> confirm valid files open cleanly.
5. **Sync, Offline Recovery & Web CRUD:** Tap top-right **Sign in** -> Register -> save your shown `HKRC-...` recovery code -> open `http://127.0.0.1:8080` in laptop browser -> edit/create a transaction on Web -> tap Sync chip on phone to see two-way delta sync. Test **Reset password** using `HKRC-...`.
6. **WhatsApp-Style Encrypted Backup:** Open **Account -> Encrypted Backup & Drive** -> set a passphrase -> test **Export .hkbak** & **Restore .hkbak** offline, and **Connect Google Drive** once your Client ID is set in `android/local.properties` (see [docs/google-drive-setup.md](google-drive-setup.md)).
