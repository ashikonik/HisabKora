# HisabKora local infra

Docker Compose stack for local development: postgres + backend API + nginx-served web
dashboard.

```sh
# From the repo root:
docker compose -f infra/docker-compose.yml up -d --build

# Or from this directory:
cd infra && docker compose up -d --build
```

## What it brings up

| Service   | Host port | What |
|-----------|-----------|------|
| `postgres`| **55432** | Postgres 16, user `hisabkora`, db `hisabkora` |
| `api`     | **3000**  | HisabKora backend (Fastify + Drizzle) |
| `web`     | **8080**  | nginx serving the built Vite SPA |

Default host ports are off-default (`55432` / `8080`) so the stack co-exists with
other dev databases/APIs on a workstation that already uses 5432. Override with
`HOST_PG_PORT=5432` or `HOST_WEB_PORT=80` when you want standard ports.

The `api` container runs the migration automatically before booting the server, so
a fresh `up --build` works against a clean volume.

## Health

```sh
curl http://127.0.0.1:3000/api/v1/health         # → {"status":"ok","time":"..."}
curl http://127.0.0.1:8080/                      # → SPA shell HTML
docker compose -f infra/docker-compose.yml ps    # all containers (healthy)
```

## Configuration

Default `.env` values are baked into `docker-compose.yml`. Override at runtime with
environment variables:

```sh
HISABKORA_JWT_SECRET=$(openssl rand -hex 32) \
HISABKORA_CORS_ORIGINS=http://localhost:5173 \
HISABKORA_API_URL=http://localhost:3000 \
docker compose -f infra/docker-compose.yml up
```

`HISABKORA_API_URL` is baked into the web bundle at build time, so changing it
requires a rebuild of the `web` service.

## Resetting the database

```sh
docker compose -f infra/docker-compose.yml down -v
```

That removes the named volume `pgdata` along with the containers.

## Android ↔ backend networking

When the API runs in Docker, the Android emulator reaches it at `http://10.0.2.2:3000`
(the emulator's "host loopback"). A physical device on the same Wi-Fi can use the
host's LAN IP. The release build can target a deployed instance by overriding the
API base URL in the Gradle config (Slice 3+ — sync isn't reachable on a fresh install
today).

## Deploy beyond localhost

- `/render.yaml` (mirrored at `infra/render.yaml`) is the Render Blueprint for the API (free tier).
- `docs/deploy.md` walks through Neon + Vercel + Render end-to-end.