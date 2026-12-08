# HisabKora (হিসাবকরা)

[![MIT License](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

> "Keep the accounts / do the accounting."

A personal-finance tracker that works **offline by default** on Android and optionally
syncs to a self-hosted Postgres/Fastify backend and React web dashboard.

Originally specified as **"Taka Track"** for East West University CSE495; renamed to
**HisabKora** for the open-source / production build. Original archived specs live in
[`docs/archive/`](docs/archive/) for reference.

## Implemented Epics (WBS 1.0–6.0)

| Epic | Features Implemented |
|------|----------------------|
| **1.0 SMS Capture** | Unified Android app includes OTP/personal/promo filter, BD MFS (`bKash`, `Nagad`, `Rocket`, `Upay`), Bank/Card, and Utility/Telco parsers, `TxnID` + content-fingerprint deduplication, 30-day historical SMS inbox loading, and `Needs Review` queue for unparsed SMS (`v1.0-dual-flavor` tag preserves the earlier Play/sideload split) |
| **2.0 Receipt OCR** | CameraX capture + Gallery Photo Picker, bundled on-device ML Kit OCR (amount, merchant, date, confidence badges), saved receipt attachment preview, and automatic SMS + Receipt duplicate merge |
| **3.0 Core Ledger & Wallets** | Room v4 offline ledger, full CRUD, SMS-anchored multi-wallet balances (`bKash`, `Nagad`, `Rocket`, `Upay`, `Bank Card`, `Pocket Cash`) net of fees synced between Android & Web, search, category/account filters |
| **4.0 Categorisation** | Automatic Bangladeshi merchant inference + user-learned `merchant_category_rules` synced across Android, Backend, and Web |
| **5.0 Analytics & Export** | Monthly income/expense/net analytics, Compose Canvas donut & daily bar charts on Android, Recharts on Web, and zero-dependency multi-page PDF 1.4 + OpenXML `.xlsx` export/share |
| **6.0 Sync, Recovery & Drive Backup** | Offline one-time recovery codes (`HKRC-...`) + password reset & change without external email/OTP SaaS, server-watermarked composite-cursor sync, Web full CRUD dashboard (Vercel-ready), and WhatsApp-style AES-256-GCM + PBKDF2 encrypted Google Drive (`appDataFolder`) + local `.hkbak` backup/restore |

Future scope (deferred): Budgeting alerts and Shared Expense Groups.

## Repository Structure

```
HisabKora/
├── .github/        CI workflow (backend, web, android) & PR/issue templates
├── android/        Kotlin · Compose · Hilt · Room (Camera OCR + SMS Capture unified app)
├── backend/        Node.js · TypeScript · Fastify · Drizzle · Postgres
├── web/            React · Vite · TanStack Query · Recharts · Tailwind · Vercel config
├── infra/          docker-compose.yml (postgres + api + web), render.yaml & .env.example
├── docs/           Active setup/deploy guides + docs/archive/ legacy specs
├── scripts/        Toolchain setup + test-backend.mjs helper
├── CONTRIBUTING.md Contributor workflow & pre-PR checklist
├── render.yaml     Render Blueprint for API deployment (mirrors infra/render.yaml)
└── LICENSE         MIT License
```

## Offline-first & Privacy Contract

- **Room is the source of truth on Android.** Signing in to backend sync is optional.
- **Zero external cloud SaaS dependencies:** self-hosted Postgres/API/Web via Docker Compose, zero email/OTP SaaS (offline `HKRC-...` recovery codes), zero external PDF/Excel/Drive SDK bloat.
- **Single full-featured build:** `HisabKora` bundles both on-device receipt scanning (`CAMERA`) and runtime-gated BD SMS capture & 30-day inbox import (`READ_SMS`/`RECEIVE_SMS`). The previous two-flavor split (`standard` vs `sideload`) remains preserved as git tag `v1.0-dual-flavor`.
- **Google Drive backups are end-to-end encrypted on device** (PBKDF2WithHmacSHA256 + AES-256-GCM) inside the hidden `appDataFolder`, matching WhatsApp backup isolation. See [docs/google-drive-setup.md](docs/google-drive-setup.md).

## Local Quick Start

### 1. Environment & Docker Stack (`postgres` + `api` + `web`)

Copy `infra/.env.example` to `infra/.env` (or generate random credentials with `openssl rand -hex 24`) and start all services:

```sh
docker compose -f infra/docker-compose.yml up -d --build
curl http://127.0.0.1:3000/api/v1/health
xdg-open http://127.0.0.1:8080
```

### 2. Tests & Checks (Backend + Web)

```sh
npm --prefix backend run typecheck && npm --prefix backend run lint && npm --prefix backend run build
node scripts/test-backend.mjs
npm --prefix web run typecheck && npm --prefix web run test && npm --prefix web run build
```

### 3. Android Unified App & Signed Release APK

```sh
cd android
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1
./gradlew :app:assembleDebug --no-daemon --max-workers=1
./gradlew :app:assembleRelease --no-daemon --max-workers=1
```

Signed release builds read keystore settings from gitignored `android/local.properties` (`hisabkora.storeFile`, `hisabkora.storePassword`, `hisabkora.keyAlias`, `hisabkora.keyPassword`, `hisabkora.googleDriveClientId`).

For real-device testing (`adb reverse tcp:3000 tcp:3000`), see [docs/real-device-testing.md](docs/real-device-testing.md). For cloud deployment (Render + Neon + Vercel), see [docs/deploy.md](docs/deploy.md).

## License

Licensed under the [MIT License](LICENSE).
