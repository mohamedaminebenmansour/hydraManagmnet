# The screens and the front door (HTTPS) of the REAL environment. Build context: root of the repository.
FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json frontend/.npmrc ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

FROM caddy:2-alpine
COPY deploy/real/web/Caddyfile /etc/caddy/Caddyfile
COPY --from=build /app/dist/hydra-web/browser /srv
