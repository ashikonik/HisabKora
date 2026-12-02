# HisabKora (হিসাবকরা)

> "Keep the accounts / do the accounting."

A personal-finance tracker that works **offline by default** on Android and optionally
syncs to a self-hosted Postgres/Fastify backend and React web dashboard.

Originally specified as **"Taka Track"** for East West University CSE495; renamed to
**HisabKora** for the open-source / production build. Original specs live in `docs/latest/`
for reference.

## Implemented Epics (WBS 1.0–6.0)

| Epic | Features Implemented |
|------|----------------------|
| **1.0 SMS Capture** | Dual-flavor builds: `standard` (Play-safe, zero SMS permissions) vs `sideload` (`READ_SMS` + `RECEIVE_SMS`), OTP/personal/promo filter, BD MFS (`bKash`, `Nagad`, `Rocket`, `Upay`), Bank/Card, and Utility/Telco parsers, `TxnID` deduplication, historical inbox import, and `Needs Review` queue for unparsed SMS |
| **2.0 Receipt OCR** | CameraX capture + Gallery Photo Picker, bundled on-device ML Kit OCR (amount, merchant, date, confidence badges), saved receipt attachment preview, and automatic SMS + Receipt duplicate merge |
| **3.0 Core Ledger & Wallets** | Room v4 offline ledger (`sums amount_minor` signed paisa), full CRUD (create/edit/delete), multi-wallet balances (`Cash`, `bKash`, `Nagad`, `Rocket`, `Upay`, `Bank Card`), search, category/account filters |
| **4.0 Categorisation** | Automatic Bangladeshi merchant inference + user-learned `merchant_category_rules` synced across Android, Backend, and Web |
| **5.0 Analytics & Export** | Monthly income/expense/net analytics, Compose Canvas donut & daily bar charts on Android, Recharts on Web, and zero-dependency multi-page PDF 1.4 + OpenXML `.xlsx` export/share |
| **6.0 Sync, Recovery & Drive Backup** | Offline one-time recovery codes (`HKRC-...`) + password reset & change without external email/OTP SaaS, composite-cursor sync, Web full CRUD dashboard, and WhatsApp-style AES-256-GCM + PBKDF2 encrypted Google Drive (`appDataFolder`) + local `.hkbak` backup/restore |

Future scope (deferred): Budgeting alerts and Shared Expense Groups.

## Project layout

```
HisabKora/
├── docs/           specs, PLAN.md, google-drive-setup.md, real-device-testing.md, deploy.md
├── android/        Kotlin · Compose · Hilt · Room (standard & sideload flavors)
├── backend/        Node.js · TypeScript · Fastify · Drizzle · Postgres
├── web/            React · Vite · TanStack Query · Recharts · Tailwind
├── infra/          docker-compose.yml (postgres + api + web) + .env.example
└── scripts/        toolchain setup + test-backend.mjs helper
```

## Offline-first & Privacy Contract

- **Room is the source of truth on Android.** Signing in to backend sync is optional.
- **Zero external cloud SaaS dependencies:** self-hosted Postgres/API/Web via Docker Compose, zero email/OTP SaaS (offline `HKRC-...` recovery codes), zero external PDF/Excel/Drive SDK bloat.
- **Play-safe separation:** `./gradlew :app:assembleStandardDebug` (and `StandardRelease`) declares **zero** SMS permissions; `./gradlew :app:assembleSideloadDebug` (and `SideloadRelease`) adds `READ_SMS`/`RECEIVE_SMS` (`com.hisabkora.app.sideload`).
- **Google Drive backups are end-to-end encrypted on device** (PBKDF2WithHmacSHA256 + AES-256-GCM) inside the hidden `appDataFolder`, matching WhatsApp backup isolation. See [docs/google-drive-setup.md](docs/google-drive-setup.md).

## Local Quick Start

### 1. Environment & Docker Stack (`postgres` + `api` + `web`)

Copy `infra/.env.example` to `infra/.env` (or generate random credentials with `openssl rand -hex 24`) and start all services:

```sh
docker compose -f infra/docker-compose.yml up -d --build
curl http://127.0.0.1:3000/api/v1/health
xdg-open http://127.0.0.1:8080
```

### 2. Tests (Backend + Web)

```sh
npm --prefix backend run typecheck && npm --prefix backend run lint
node scripts/test-backend.mjs
npm --prefix web run typecheck && npm --prefix web run test && npm --prefix web run build
```

### 3. Android Flavors & Release APKs

```sh
cd android
./gradlew :app:testStandardDebugUnitTest :app:testSideloadDebugUnitTest --offline --no-daemon --max-workers=1
./gradlew :app:assembleStandardDebug :app:assembleSideloadDebug --offline --no-daemon --max-workers=1
./gradlew :app:assembleStandardRelease :app:assembleSideloadRelease --offline --no-daemon --max-workers=1
```

Signed release builds read keystore settings from gitignored `android/local.properties` (`hisabkora.storeFile`, `hisabkora.storePassword`, `hisabkora.keyAlias`, `hisabkora.keyPassword`, `hisabkora.googleDriveClientId`).

For real-device Pixel / ADB installation (`adb reverse tcp:3000 tcp:3000`), see [docs/real-device-testing.md](docs/real-device-testing.md).
