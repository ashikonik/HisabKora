# Deploying HisabKora to free-tier cloud

The MVP runs entirely offline on Android. The backend is **optional sync** and the
web dashboard is **optional remote viewing**. Below are the deploy scripts for each
slice's free-tier targets.

## Targets

| Service | Provider | Why |
|---------|----------|-----|
| API (Node) | Render (free web service) | Free HTTPS, env-var config, sleeps on idle |
| Database | Neon (free Postgres) | Free 0.5 GiB Postgres, branching, connection pooler |
| Web | Vercel (free hobby tier) | Pre-built static site, CDN, env vars |
| APK | GitHub Releases | Sideload-only builds never go to Play Store |

## Render — API

`render.yaml` at the repo root (mirrored at `infra/render.yaml` for Render Blueprint auto-detection) reads:

```yaml
services:
  - type: web
    name: hisabkora-api
    runtime: docker
    dockerfilePath: ./backend/Dockerfile
    dockerContext: ./backend
    plan: free
    region: virginia
    healthCheckPath: /api/v1/health
    envVars:
      - key: NODE_ENV
        value: production
      - key: HOST
        value: 0.0.0.0
      - key: PORT
        value: "3000"
      - key: LOG_LEVEL
        value: info
      - key: DATABASE_URL
        sync: false        # set in the dashboard; contains a password
      - key: JWT_SECRET
        generateValue: true
      - key: CORS_ORIGINS
        value: http://localhost:5173
```

The `DATABASE_URL` secrets come from Neon. Render's free web service sleeps after 15
minutes of idle — the Android app must treat cold starts as a transient failure and
retry the next time the user opens sync.

## Neon — Postgres

1. Create a project in the free tier (AWS us-east-1 keeps latency low from Render).
2. Copy the pooled connection string (the `-pooler` one) — Render ↔ Neon traverses
   the public internet, so the pooler is fine here.
3. Add `?sslmode=require` to the URL when pasting into Render's env config.

Once provisioned, run the migration once:

```sh
DATABASE_URL='postgres://...?...sslmode=require' \
node backend/dist/db/migrate.js
```

After that the API container runs the migration on every start (idempotent raw DDL).

## Vercel — Web

The web app is a static Vite SPA. [web/vercel.json](../web/vercel.json) provides SPA fallback rewrites (`/(.*) -> /index.html`) matching [web/nginx.conf](../web/nginx.conf).

In Vercel project settings:
- **Root Directory:** `web`
- **Framework Preset:** `Vite`
- **Build Command:** `npm run build`
- **Output Directory:** `dist`
- **Environment Variable:** `VITE_API_URL=https://hisabkora-api.onrender.com`

Or deploy directly from the CLI:

```sh
cd web
echo "VITE_API_URL=https://hisabkora-api.onrender.com" > .env.production
vercel --prod
```

Make sure `CORS_ORIGINS` on the backend (`render.yaml` / Render env) includes your deployed `https://<your-app>.vercel.app` origin.

## GitHub Releases — APK

HisabKora builds as a single unified APK supporting both on-device receipt OCR and runtime-gated Bangladeshi SMS capture (earlier dual-flavor history is preserved at tag `v1.0-dual-flavor`):

```sh
cd android
./gradlew :app:assembleDebug      # → app-debug.apk
./gradlew :app:assembleRelease    # → app-release.apk (signed via android/local.properties)
```

Create a release asset via `gh release create v0.1.0 ./app/build/outputs/apk/release/app-release.apk` (or attach `app-debug.apk` for testing).

## First-run smoke test (cloud)

```sh
curl https://hisabkora-api.onrender.com/api/v1/health
# → {"status":"ok","time":"..."}

xdg-open https://hisabkora.vercel.app
# Register an account, add an income on the connected Android device,
# enable sync, watch the row land in the web dashboard.
```

## Rollback

- Render keeps the previous deploy reachable at `*.onrender.com/<sha>` — point DNS
  back if a release is bad.
- Neon branches let you branch-and-restore the DB in seconds; the schema is
  idempotent, so re-running `db/migrate.js` after a restore is safe.
- Vercel keeps every deploy; promote a previous one via the dashboard.

## What this doc deliberately does not cover

- Custom domains, CI, or release signing via Play App Signing — all of which are
  out of scope for the MVP.
- Push notifications — covered in Slice 2 if needed; right now the dashboard
  refreshes on demand.