# HisabKora (হিসাবকরা)

> "Keep the accounts / do the accounting."

An Android app + web dashboard that auto-tracks income and expenses from financial SMS
(bKash, Nagad, Rocket, Upay, banks, telco, utilities), receipt OCR, budgeting, reporting,
and shared expense groups.

Originally specified and prototyped as **"Taka Track"** for East West University CSE495;
renamed to **HisabKora** for the open-source / production build. The original `.docx`
specs are kept under `docs/` for historical reference.

## Status

End-to-end MVP build, delivered as thin vertical slices. See `docs/PLAN.md` for the
full plan and `android/README.md` for module detail.

| Slice | Scope | State |
|-------|-------|-------|
| 1 | Manual entry → Room → dashboard | code complete, not yet compiled |
| 2 | Receipt OCR (CameraX + ML Kit) | not started |
| 3 | Backend + sync (offline-first) | not started |
| 4 | SMS auto-capture (sideload-only) | not started |
| 5 | Web dashboard | not started |
| 6 | Free-tier deploy | not started |

**Slice 1 is unverified by Gradle** — the Android SDK isn't installed on the build
host yet. To build and test:

```sh
bash scripts/install-android-toolchain.sh
source ~/.config/hisabkora-android-env.sh
cd android && gradle wrapper --gradle-version 8.7
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

## Project layout

```
HisabKora/
├── docs/           original .docx specs + this plan
├── android/        Kotlin · Compose · Hilt · Room · ML Kit · CameraX · WorkManager
├── backend/        Node.js · TypeScript · Fastify · Drizzle · Postgres
├── web/            React · Vite · TanStack Query · Recharts · Tailwind
├── infra/          docker-compose.yml, render.yaml, vercel.json
├── .agents/        harvested ECC agents + skills (local tooling)
└── .claude/        settings
```

## Critical constraint — SMS auto-capture

Google Play restricts `READ_SMS` and `RECEIVE_SMS` to apps whose core purpose is SMS
handling. HisabKora's core purpose is personal-finance tracking, so:

- **SMS auto-capture ships as a sideload-only build variant**, distributed via
  GitHub Releases.
- **The Play Store build relies on receipt OCR + manual entry only** — the app is
  fully functional without SMS permissions.

See `docs/PLAN.md` §"Critical Constraint" for the full rationale.

## Local quick start

```sh
# Spin up postgres + api + web
docker compose -f infra/docker-compose.yml up

# Build the Android app (debug)
cd android && ./gradlew assembleDebug
# Emulator reaches the host API at http://10.0.2.2:3000
```

## Deployment

Free-tier cloud: **Render** (API) · **Vercel** (web) · **Neon** (Postgres) ·
**GitHub Releases** (APK). Documented in `docs/deploy.md` (Slice 6).

## License

TBD.
