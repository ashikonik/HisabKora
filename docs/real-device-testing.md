# Real-Device Testing Guide (USB ADB / Pixel 7 Pro)

Use this checklist to install and test HisabKora on a physical Android phone connected over USB without any external servers.

## 1. Enable USB Debugging & Authorize Host

1. On the phone, open **Settings -> About phone** and tap **Build number** 7 times.
2. Open **Settings -> System -> Developer options** and turn on **USB debugging**.
3. Connect the phone via USB (set USB mode to **File transfer** or keep it awake) and tap **Allow USB debugging** (check *Always allow from this computer*) when the RSA prompt appears.
4. Confirm authorization from the repo root:

```sh
ANDROID_USER_HOME="$PWD/.tooling/android-home" HOME="$PWD/.tooling/android-home" \
  ./.tooling/android-sdk/platform-tools/adb devices -l
```

If it shows `unauthorized`, replug the cable or run:

```sh
ANDROID_USER_HOME="$PWD/.tooling/android-home" HOME="$PWD/.tooling/android-home" \
  ./.tooling/android-sdk/platform-tools/adb reconnect
```

## 2. Start Local Stack & Reverse Backend Port

```sh
docker compose -f infra/docker-compose.yml up -d --build
curl http://127.0.0.1:3000/api/v1/health

ANDROID_USER_HOME="$PWD/.tooling/android-home" HOME="$PWD/.tooling/android-home" \
  ./.tooling/android-sdk/platform-tools/adb reverse tcp:3000 tcp:3000
```

Because `android/local.properties` sets `hisabkora.apiBaseUrl=http://127.0.0.1:3000/`, the phone talks directly to your laptop's local Fastify + Postgres stack over USB.

## 3. Install Standard vs Sideload Builds

- **Play-safe `standard` flavor** (zero SMS permissions):

```sh
./.tooling/android-sdk/platform-tools/adb install -r \
  android/app/build/outputs/apk/standard/debug/app-standard-debug.apk
```

- **SMS-enabled `sideload` flavor** (`com.hisabkora.app.sideload`):

```sh
./.tooling/android-sdk/platform-tools/adb install -r \
  android/app/build/outputs/apk/sideload/debug/app-sideload-debug.apk
```

Both flavors can live side-by-side on the same device.

## 4. Verify On-Device Scenarios

1. **Offline Ledger & Wallets:** Add cash/bKash/bank entries -> verify `Home` & `Accounts` balances (`Ctrl+R` or reopen works offline).
2. **Receipt OCR + Duplicate Merge:** Tap Camera FAB -> take photo or choose Gallery image -> verify parsed amount/merchant/date -> save & verify thumbnail in details, or merge with matching SMS entry.
3. **Sideload SMS Auto-Capture & Needs Review:** Open **Review** tab -> tap **Scan SMS inbox** (grant `READ_SMS`), or send a simulated SMS via ADB/emulator (`bKash`, `Nagad`, `CityBank`), verify transaction auto-categorisation & `TxnID` deduplication.
4. **Analytics & Export:** Open **Analytics** tab -> check donut & daily bars -> **Export PDF** and **Export Excel** -> confirm valid files open cleanly in viewer/Sheets.
5. **Sync, Offline Recovery & Web CRUD:** Tap top-right **Sign in** -> Register -> save your shown `HKRC-...` recovery code -> open `http://127.0.0.1:8080` in laptop browser -> edit/create a transaction on Web -> tap Sync chip on phone to see two-way delta sync. Test **Reset password** using `HKRC-...`.
6. **WhatsApp-Style Encrypted Backup:** Open **Account -> Encrypted Backup & Drive** -> set a passphrase -> test **Export .hkbak** & **Restore .hkbak** offline, and **Connect Google Drive** once your Client ID is set in `android/local.properties` (see [docs/google-drive-setup.md](google-drive-setup.md)).
