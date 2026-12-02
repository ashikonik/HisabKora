# HisabKora — Android module

Single unified offline-first Android app (**Room -> Compose -> Hilt**) combining manual ledger entry, CameraX/ML Kit receipt scanning, Bangladeshi financial SMS auto-capture & inbox loading, Compose analytics + PDF/XLSX export, backend delta sync, and WhatsApp-style encrypted Google Drive backup.

## Package Structure

- `domain/` — pure Kotlin models, BD category resolver, analytics aggregator, pure PDF/XLSX generators, encrypted archive codec (`AES-256-GCM`), SMS filter & parsers (`bKash`, `Nagad`, `Rocket`, `Upay`, BD banks, utilities/telcos).
- `data/` — Room v4 database (`transactions`, `sync_state`, `merchant_category_rules`, `pending_sms_reviews`), Retrofit API client, WorkManager workers (`SyncWorker`, `BackupWorker`), Drive `appDataFolder` REST client (`DriveAppDataClient`).
- `sms/` — `DeviceSmsModule` (`SmsCaptureCapability`) + `SmsBroadcastReceiver` for live SMS and 30-day inbox scanning.
- `presentation/` — Compose screens (`Dashboard`, `Accounts`, `Analytics`, `NeedsReview`, `Entry`, `TransactionDetail`, `OcrScan`, `OcrReview`, `Auth`, `Backup`, `CategoryRules`).

## Build & Run

```sh
./gradlew :app:testDebugUnitTest --offline --no-daemon --max-workers=1
./gradlew :app:assembleDebug --offline --no-daemon --max-workers=1
./gradlew :app:assembleRelease --offline --no-daemon --max-workers=1
```

(The legacy dual-flavor split `standard` vs `sideload` is preserved untouched in git tag `v1.0-dual-flavor`.)
