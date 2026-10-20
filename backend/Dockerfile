# syntax=docker/dockerfile:1.7

# --- build stage ------------------------------------------------------------
FROM node:20-alpine AS build
WORKDIR /app

# Install in two steps so the dependency layer caches well.
COPY package.json package-lock.json* ./
RUN npm install --no-audit --no-fund

COPY tsconfig.json ./
COPY src ./src

RUN npm run build

# Slim prod-only install.
RUN npm prune --omit=dev --ignore-scripts

# --- runtime stage ----------------------------------------------------------
FROM node:20-alpine AS runtime
WORKDIR /app

# Drop privileges.
RUN addgroup -S app && adduser -S -G app app

COPY --from=build /app/node_modules ./node_modules
COPY --from=build /app/dist ./dist
COPY --from=build /app/package.json ./

# Postgres client binaries are needed to run the migration at startup.
USER app

ENV NODE_ENV=production \
    PORT=3000 \
    HOST=0.0.0.0

EXPOSE 3000

# Entrypoint: migrate then boot. Idempotent migrations keep container
# restarts safe. Both scripts are the compiled output of `tsc` (tsconfig
# sets rootDir: "src", so the emitted tree is flat: dist/db/migrate.js,
# dist/index.js). No tsx needed at runtime.
CMD ["sh", "-c", "node --enable-source-maps dist/db/migrate.js && node --enable-source-maps dist/index.js"]