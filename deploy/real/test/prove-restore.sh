#!/usr/bin/env bash
# The proof of T54, with invented data and the real command: install, use, save, lose the server, give everything back.
# Needs Docker, restic and python3. Everything lives in a temporary folder; ports 18080 and 18099 of this machine.
# Run by GitHub (.github/workflows/real-server.yml), or by hand: sudo deploy/real/test/prove-restore.sh
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
HYDRA=$HERE/../hydra
T=$(mktemp -d /tmp/hydra-prove.XXXXXX)
export HYDRA_ENV_FILE=$T/a.env RESTIC_CACHE_DIR=$T/cache
HYDRA_DEMO_PASSWORD=Demo-$(openssl rand -hex 12)
export HYDRA_URL=http://localhost:18080 HYDRA_DEMO_PASSWORD
WITH_DEMO=$HERE/../compose.yml:$HERE/compose.demo.yml${HYDRA_TEST_COMPOSE:+:$HYDRA_TEST_COMPOSE}
AS_REAL=$HERE/../compose.yml${HYDRA_TEST_COMPOSE:+:$HYDRA_TEST_COMPOSE}
export COMPOSE_FILE=$WITH_DEMO

step() { printf '\n== %s\n' "$*"; }
fail() { printf 'FAILED: %s\n' "$*" >&2; exit 1; }
refused() { if "$@" > "$T/out" 2>&1; then cat "$T/out"; fail "should have been refused: $*"; fi; grep STOP "$T/out"; }
settings() { # <name of the server>
  cat > "$T/$1.env" <<ENV
HYDRA_PROJECT=hydra-test-$1
HYDRA_DATA=$T/$1
HYDRA_URL=$HYDRA_URL
HYDRA_SITE_ADDRESS=:80
HYDRA_HTTP_BIND=127.0.0.1:18080
HYDRA_HTTPS_BIND=127.0.0.1:0
HYDRA_DISK_MAX=101
HYDRA_API_MEMORY=2g
RESTIC_REPOSITORY=$T/second-building
RESTIC_PASSWORD=$(cat "$T/paper")
HYDRA_HEARTBEAT_URL=http://127.0.0.1:18099/hydra
HYDRA_DB_OWNER_PASSWORD=$(openssl rand -hex 24)
HYDRA_DB_APP_PASSWORD=$(openssl rand -hex 24)
HYDRA_SECRET_KEY=$(openssl rand -hex 24)
OWNER_EMAIL=owner@test.local
OWNER_PASSWORD=$(openssl rand -hex 24)
ENV
}
# shellcheck disable=SC1090
compose() { (set -a; . "$HYDRA_ENV_FILE"; set +a; HYDRA_VERSION="test" docker compose -p "$HYDRA_PROJECT" "$@"); }
end() {
  local s=$? server
  kill "${ALERT:-}" 2> /dev/null || true
  for server in a b; do
    HYDRA_ENV_FILE=$T/$server.env compose down --volumes > /dev/null 2>&1 || true
    HYDRA_ENV_FILE=$T/$server.env compose -p "hydra-test-$server-proof" down --volumes > /dev/null 2>&1 || true
  done
  case $T in /tmp/hydra-prove.*) rm -rf "${T:?}" ;; esac
  exit "$s"
}
trap end EXIT

openssl rand -hex 24 > "$T/paper"
settings a
settings b
python3 - "$T/alerts" <<'PY' &
import http.server, sys
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0)).decode()
        open(sys.argv[1], "a").write(f"{self.path} {body}\n"); self.send_response(200); self.end_headers()
    do_POST = do_GET
    def log_message(self, *a): pass
http.server.HTTPServer(("127.0.0.1", 18099), H).serve_forever()
PY
ALERT=$!
RESTIC_REPOSITORY=$T/second-building RESTIC_PASSWORD=$(cat "$T/paper") restic init > /dev/null

step "Server A: install, with the invented company"
"$HYDRA" _install test
for _ in $(seq 1 60); do if compose logs api 2> /dev/null | grep -q "demo pack complete"; then break; fi; sleep 1; done
compose logs api | grep "demo pack complete" > /dev/null || { compose logs --tail 60 api; fail "no invented company"; }

step "From here, exactly the settings of the real server"
export COMPOSE_FILE=$AS_REAL
"$HYDRA" _install test 2>&1 | grep -E "^(Version|Backup)"
MAX=$(compose exec -T api java -XX:+PrintFlagsFinal -version 2> /dev/null | awk '$2 == "MaxHeapSize" {print int($4 / 1048576)}')
if [ "$MAX" -lt 1200 ] || [ "$MAX" -gt 1400 ]; then fail "memory of Java: $MAX MB"; fi
echo "    memory of Java: $MAX MB of 2048"
ROLES=$(compose exec -T db psql -U postgres -d hydra -Atc "select distinct usename from pg_stat_activity where client_addr is not null order by 1" | xargs)
[ "$ROLES" = "hydra_app postgres" ] || fail "roles connected: $ROLES"
echo "    the application works with its own limited role"

step "One more company, by the command; the same one twice is refused"
"$HYDRA" company new "SOC-B" "Gérant B" gerant.b@test.local > "$T/opened"
grep -q "gerant.b@test.local" "$T/opened" || { cat "$T/opened"; fail "no company was opened"; }
PW=$(sed -n 's/.*Mot de passe : //p' "$T/opened")
[ -n "$PW" ] || fail "no password was shown"
if compose logs 2> /dev/null | grep -qF "$PW"; then fail "the password is in a log"; fi
if "$HYDRA" company new "SOC-C" "Gérant B" gerant.b@test.local > "$T/out" 2>&1; then fail "the same e-mail twice"; fi
grep "STOP : Cet e-mail" "$T/out"
"$HYDRA" company plan gerant.b@test.local stopped | grep "lecture seule"
"$HYDRA" company plan gerant.b@test.local active | grep "sans fin"
"$HYDRA" companies | tee "$T/out"
grep -q "SOC-B" "$T/out" || fail "the list of the companies"
if grep -q "gerant.b@test.local" "$T/out"; then fail "a person is named in the list"; fi

step "Somebody works: a photo and a voice are stored"
head -c 300000 /dev/urandom > "$T/photo.png"
{ printf OggS; head -c 199996 /dev/urandom; } > "$T/voice.ogg"
python3 "$HERE/photo.py" put "$T/photo.png" "$T/voice.ogg" "$T/address"
[ "$(find "$T/a/files" -path '*/voix/*' -type f -size 200000c | wc -l)" = 1 ] || fail "the voice is not a file"

step "The alert: a problem without a backup, well after it, a problem when HYDRA stops"
echo 0 > "$T/a/state/last-backup"
refused "$HYDRA" watch
"$HYDRA" backup
"$HYDRA" watch
compose stop api > /dev/null 2>&1
refused "$HYDRA" watch
compose start api > /dev/null 2>&1
for _ in $(seq 1 60); do if curl -fs -o /dev/null "$HYDRA_URL/health"; then break; fi; sleep 2; done
[ "$(cut -d' ' -f1 "$T/alerts" | tr '\n' ' ')" = "/hydra/fail /hydra /hydra/fail " ] || { cat "$T/alerts"; fail "wrong alerts"; }

step "The second building cannot read what it keeps"
if RESTIC_PASSWORD=wrong restic -r "$T/second-building" snapshots > /dev/null 2>&1; then fail "opened without the password"; fi
if grep -rqa "Photo inventee\|HYDRA Démo" "$T/second-building"; then fail "readable text in the backup"; fi
echo "    nothing readable without the password"

step "The proof, beside the server that works"
"$HYDRA" proof
[ ! -e "$T/a/proof" ] || fail "the proof left its copy"
"$HYDRA" status

step "A damaged photo, then a damaged voice, must be seen by the proof"
for damaged in "300000 photo.png" "200000 voice.ogg"; do
  read -r size original <<< "$damaged"
  file=$(find "$T/a/files" -type f -size "${size}c" | head -1)
  [ -n "$file" ] || fail "$original not found on the disk"
  echo damage >> "$file"
  "$HYDRA" backup > /dev/null
  refused "$HYDRA" proof
  cp "$T/$original" "$file"
done
"$HYDRA" backup | tail -1

step "Server A is lost. Server B, empty, gets everything back"
refused "$HYDRA" restore
compose down > /dev/null 2>&1
export HYDRA_ENV_FILE=$T/b.env
HYDRA_VERSION="test" "$HYDRA" restore
"$HYDRA" companies > "$T/back"
grep -q "SOC-B" "$T/back" || { cat "$T/back"; fail "the second company did not come back"; }
echo "    the two companies came back"
python3 "$HERE/photo.py" get "$T/photo.png" "$T/voice.ogg" "$T/address"
"$HYDRA" backup | tail -1

printf '\nALL PROVED\n'
