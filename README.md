# HisabKora (হিসাবকরা)

> "Keep the accounts / do the accounting."

A personal-finance tracker that works **offline by default** on Android and optionally
syncs to a small self-hosted backend. Receipts get OCR'd on-device; income and expenses
are stored as signed minor units (paisa) so `SUM(amount_minor)` is the balance.

Originally specified as **"Taka Track"** for East West University CSE495; renamed to
**HisabKora** for the open-source / production build. The original `.docx` specs are
kept under `docs/` for historical reference.

## Status

Thin-vertical-slice MVP, delivered and verified end-to-end locally.

| Slice | Scope | State |
|-------|-------|-------|
| 1 | Manual entry → Room → dashboard | **verified, 19/19 tests, 17 MB APK** |
| 2 | Receipt OCR (CameraX + ML Kit, bundled model) | not started |
| 3 | Backend + sync (offline-first, optional) | **verified, 17/17 tests, Docker live** |
| 4 | SMS auto-capture (sideload-only) | not started |
| 5 | Web dashboard | **verified, built + Docker-served** |
| 6 | Free-tier deploy (Render + Vercel + Neon) | docs only, scripts ready |

## Project layout

```
HisabKora/
├── docs/           original .docx specs + PLAN.md + deploy.md
├── android/        Kotlin · Compose · Hilt · Room (offline-first source of truth)
├── backend/        Node.js · TypeScript · Fastify · Drizzle · Postgres
├── web/            React · Vite · TanStack Query · Recharts · Tailwind
├── infra/          docker-compose.yml (postgres + api + web)
├── scripts/        install-android-toolchain.sh
└── .agents/        harvested ECC agents + skills (local tooling)
```

## Offline-first contract

This is a hard requirement, not an aspiration.

- The Android app **never requires an API to function**. Room is the source of truth
  on the device; the backend exists only to mirror rows when sync is explicitly
  enabled by the user.
- The Android `AndroidManifest.xml` ships with **zero permissions**. Permissions
  arrive slice-by-slice (`CAMERA` for OCR, `READ_SMS`/`RECEIVE_SMS` only on the
  sideload-only build variant for auto-capture).
- Even if a sync ever happens, the server cannot mint rows the device didn't see:
  primary keys are client-generated UUIDs, so an offline-created transaction keeps
  its identity when it finally syncs.

## Critical constraint — SMS auto-capture

Google Play restricts `READ_SMS` and `RECEIVE_SMS` to apps whose core purpose is SMS
handling. HisabKora's core purpose is personal-finance tracking, so:

- **SMS auto-capture ships as a sideload-only build variant**, distributed via
  GitHub Releases.
- **The Play Store build relies on receipt OCR + manual entry only** — the app is
  fully functional without SMS permissions.

See `docs/PLAN.md` § "Critical Constraint" for the full rationale.

## Local quick start

### Backend (postgres + api + web)

```sh
cd infra
docker compose up -d --build    # postgres :55432, api :3000, web :8080
curl http://127.0.0.1:3000/api/v1/health   # → {"status":"ok",...}
xdg-open http://127.0.0.1:8080             # the dashboard
```

Override the host DB / web ports via `HOST_PG_PORT=5432` and `HOST_WEB_PORT=80` if
your dev box has nothing else on those ports.

### Android (after `bash scripts/install-android-toolchain.sh`)

```sh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
# APK lands at app/build/outputs/apk/debug/app-debug.apk
```

Install + launch on a connected device or running emulator:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.hisabkora.app.debug/com.hisabkora.app.MainActivity
```

The debug build's package is `com.hisabkora.app.debug` (the `applicationIdSuffix`
below is `.debug`). Once sync ships, the emulator reaches the host backend at
`http://10.0.2.2:3000`; a real device on the same Wi-Fi can be pointed at the host's
LAN IP via a debug-only override.

### Run the backend in dev mode (no Docker)

```sh
cd backend
npm install
DATABASE_URL=postgres://hisabkora:hisabkora@127.0.0.1:55432/hisabkora \
JWT_SECRET=local-dev-secret-must-be-16-chars-or-more \
npm run dev   # tsx watch, log-level info, pino-pretty in non-prod
```

## Verification snapshot (most recent local re-run)

| What | Command | Result |
|------|---------|--------|
| Android build + tests | `cd android && ./gradlew :app:clean :app:assembleDebug :app:testDebugUnitTest` | BUILD SUCCESSFUL, 19 tests / 0 failures, 17 MB APK |
| Backend typecheck | `cd backend && npm run typecheck` | exit 0 |
| Backend lint | `cd backend && npm run lint` | exit 0 (max-warnings=0) |
| Backend build | `cd backend && npm run build` | exit 0 |
| Backend unit + integration tests | `cd backend && npm test` | 17/17 passing (postgres-backed) |
| Docker stack | `cd infra && docker compose up -d --build` | 3/3 containers healthy, `/api/v1/health` → 200 |
| API smoke (register + login) | curl POST `/api/v1/auth/{register,login}` | 201 + 200 with JWT |
| Web build | `cd web && npm run build` | exit 0, code-split into 47 kB app + 373 kB recharts chunk |
| Web unit tests | `cd web && npm test` | 4/4 passing |
| End-to-end (emulator or real device) | `adb install` + `adb shell am start ...` | **unverified locally** (no device or AVD connected on this host) |

### Cloud-only checks (Render / Vercel / Neon)

Not exercised locally. Cloud deploys will follow the steps in `docs/deploy.md` once a
real account is in play.

## License

TBD.
