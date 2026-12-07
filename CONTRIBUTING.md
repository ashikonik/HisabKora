# Contributing to HisabKora

Thank you for helping improve HisabKora! This project is licensed under the [MIT License](LICENSE).

## Prerequisites

- **Node.js 20+** (Backend & Web)
- **PostgreSQL 16+** or **Docker** (Backend integration tests)
- **JDK 17** and Android SDK (Android app)

## Running Checks Before Opening a PR

### Backend
```sh
npm --prefix backend run typecheck
npm --prefix backend run lint
node scripts/test-backend.mjs
npm --prefix backend run build
```

### Web
```sh
npm --prefix web run typecheck
npm --prefix web run test
npm --prefix web run build
```

### Android
```sh
cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Coding Guidelines

- Preserve offline-first guarantees on Android (Room remains the primary source of truth).
- Store all money values in integer **minor units (paisa)** — never represent money with binary floats on storage or API boundaries.
- Add or update regression tests for any bug fix or calculative change.
- Never commit `.env`, `.jks` keystores, `local.properties`, or OAuth client secrets.
