#!/usr/bin/env bash
# T441 (docs/PC.md): makes the zip for the PC of the owner. Needs Docker, zip, the server and the pages already built:
#   (cd backend && ./mvnw -q -DskipTests package); (cd frontend && npm ci && npm run build); deploy/pc/build.sh [folder]        default: /tmp/hydra-pc
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd); OUT=${1:-/tmp/hydra-pc}; PC=$ROOT/deploy/pc
V=$(git -C "$ROOT" rev-parse --short=12 HEAD); W=$(mktemp -d); trap 'rm -rf "${W:?}"' EXIT
mkdir -p "$W/api" "$W/web/pages" "$W/db" "$OUT/HYDRA/files"
cp "$(find "$ROOT/backend/target" -maxdepth 1 -name 'hydra-*.jar' ! -name '*plain*' | head -1)" "$W/api/hydra.jar"
cp -r "$ROOT/frontend/dist/hydra-web/browser/." "$W/web/pages/"; cp "$ROOT/deploy/real/web/Caddyfile" "$W/web/"
cp "$ROOT/deploy/real/db/10-app-role.sh" "$W/db/"
for i in api web db; do docker build -q --platform linux/amd64 -t "hydra-pc-$i:$V" -f "$PC/images/$i.Dockerfile" "$W/$i" > /dev/null; done
docker save "hydra-pc-db:$V" "hydra-pc-api:$V" "hydra-pc-web:$V" | gzip -6 > "$OUT/HYDRA/files/images.tar.gz"
cp "$PC"/files/* "$OUT/HYDRA/files/"; echo "$V" > "$OUT/HYDRA/files/VERSION"
for f in DEMARRER.bat ARRETER.bat NOUVEL-ESSAI.bat READ-ME.txt; do sed 's/\r$//; s/$/\r/' "$PC/$f" > "$OUT/HYDRA/$f"; done   # Windows ends of line, from any computer
(cd "$OUT" && rm -f "hydra-pc-$V.zip" && zip -q -0 -r "hydra-pc-$V.zip" HYDRA)
ls -lh "$OUT/hydra-pc-$V.zip"
