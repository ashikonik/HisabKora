# syntax=docker/dockerfile:1.7

# --- build stage ------------------------------------------------------------
FROM node:20-alpine AS build
WORKDIR /app

COPY package.json package-lock.json* ./
RUN npm ci --no-audit --no-fund

COPY tsconfig.json vite.config.ts index.html ./
COPY postcss.config.js tailwind.config.js ./
COPY src ./src

# The API base URL is baked in at build time (Vite inlines
# `import.meta.env.VITE_API_URL` into the bundle). In the compose stack the
# browser reaches the API on the host's published port, so this stays
# configurable at build time rather than runtime.
ARG VITE_API_URL=http://localhost:3000
ENV VITE_API_URL=$VITE_API_URL

RUN npm run build

# --- runtime stage ----------------------------------------------------------
FROM nginx:1.27-alpine AS runtime

RUN apk add --no-cache curl

COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

EXPOSE 80

HEALTHCHECK --interval=10s --timeout=3s --retries=5 \
  CMD curl -fsS http://127.0.0.1/ > /dev/null || exit 1

CMD ["nginx", "-g", "daemon off;"]