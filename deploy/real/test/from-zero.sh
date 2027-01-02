#!/usr/bin/env bash
# T424: the guide docs/REAL-SERVER.md followed word for word on an EMPTY server, with invented data.
# The « servers » are containers with systemd and nothing else, as the provider gives them. The second building is rest-server, append-only.
# Install, enter, save, update from the version before, cut it in the middle (build, copy, start, power), go back, lose the server, restore.
# By GitHub (.github/workflows/real-server.yml), or by hand with Docker and the whole history: sudo deploy/real/test/from-zero.sh      about 20 minutes
# FROM and TO: two commits. By default the version before `main`, and this one.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../../.." && pwd); HERE=$ROOT/deploy/real/test
TO=$(git -C "$ROOT" rev-parse "${TO:-HEAD}"); FROM=$(git -C "$ROOT" rev-parse "${FROM:-origin/main^1}")
T=$(mktemp -d /tmp/hydra-zero.XXXXXX); N=hydra-zero; URL=https://hydra.internal
step() { printf '\n== %s\n' "$*"; }
fail() { printf 'FAILED: %s\n' "$*" >&2; exit 1; }
on() { docker exec -i "$SERVER" "$@"; }
end() {
  local s=$? c
  if [ "$s" != 0 ] && [ -n "${SERVER:-}" ]; then on bash -c 'docker ps -a; docker logs --tail 60 hydra-api-1; docker logs --tail 20 hydra-web-1; tail -40 /tmp/update.log; journalctl -u docker -n 20 --no-pager' 2>&1 | tail -200 || true; fi
  for c in a b building visitor; do docker rm -fv "$N-$c" > /dev/null 2>&1 || true; done
  docker network rm "$N" > /dev/null 2>&1 || true
  case $T in /tmp/hydra-zero.*) rm -rf "${T:?}" ;; esac
  exit "$s"
}
trap end EXIT

line() { grep -F "$1" "$ROOT/docs/REAL-SERVER.md" | grep -oE 'apt install [^`]+' | head -1; }  # the words of the guide, not a copy of them
server() {  # a|b: an empty Ubuntu with systemd
  SERVER=$N-$1
  docker run -d --name "$SERVER" --privileged --cgroupns=private --hostname "hydra-$1" --network "$N" --network-alias hydra.internal \
    --tmpfs /run --tmpfs /run/lock -v /var/lib/docker -v /var/lib/containerd -v /srv -v "$T/origin.git:/repository:ro" "$N-empty" /sbin/init > /dev/null
  for _ in $(seq 1 30); do if on systemctl is-system-running 2> /dev/null | grep -qE 'running|degraded'; then break; fi; sleep 1; done
  echo "    §3.1 $(line 'Ubuntu 24.04:')"
  on bash -c "export DEBIAN_FRONTEND=noninteractive; apt-get update -q && $(line 'Ubuntu 24.04:' | sed 's/apt install/apt-get install -y -q/')" > "$T/apt" 2>&1 || { tail -20 "$T/apt"; fail "the packages of the guide"; }
  on git config --global --add safe.directory /repository
  on git clone -q /repository /opt/hydra
  on bash -c "/opt/hydra/deploy/real/hydra setup"
}
fill() { on sed -i "s#^$1=.*#$1=$2#" /etc/hydra/hydra.env; }
value() { on sed -n "s/^$1=//p" /etc/hydra/hydra.env; }
trust() {  # only here: a real address has a certificate that everybody knows
  for _ in $(seq 1 60); do if on test -s /srv/hydra/caddy/caddy/pki/authorities/local/root.crt; then break; fi; sleep 1; done
  on cat /srv/hydra/caddy/caddy/pki/authorities/local/root.crt > "$T/memory/root.crt"
  on bash -c 'cp /srv/hydra/caddy/caddy/pki/authorities/local/root.crt /usr/local/share/ca-certificates/hydra-test.crt && update-ca-certificates > /dev/null 2>&1'
}
person() {
  docker exec -e HYDRA_URL="$URL" -e WHO=gerant@essai.test -e FIRST="$FIRST" -e OWN="$OWN" -e MEMORY=/memory -e SSL_CERT_FILE=/memory/root.crt "$N-visitor" python3 /test/visitor.py "$1"
}
answers() { for _ in $(seq 1 90); do if on curl -fsS -m 5 -o /dev/null "$URL/health" 2> /dev/null; then return 0; fi; sleep 2; done; fail "HYDRA does not answer"; }
now() { on hydra status | awk '/^Version:/ {print $2}'; }
short() { git -C "$ROOT" rev-parse --short=12 "$1"; }
cut() {  # <words of the journal, or the image that must run> <seconds more>: starts the update and kills it there
  on bash -c 'rm -f /tmp/update.log; setsid bash -c "echo \$\$ > /tmp/update.pid; exec hydra update '"$TO"'" > /tmp/update.log 2>&1 < /dev/null &'
  local seen="grep -q '$1' /tmp/update.log"
  case "$1" in hydra-api:*) seen="docker ps --format '{{.Image}}' | grep -qx '$1'" ;; esac   # the building names the image too: only a running one counts
  for _ in $(seq 1 900); do if on bash -c "$seen"; then break; fi; sleep 0.3; done
  sleep "$2"
  # shellcheck disable=SC2016
  on bash -c 'kill -9 -- -$(cat /tmp/update.pid)' || fail "the update was already finished: $(on tail -3 /tmp/update.log)"
  on tail -2 /tmp/update.log | sed 's/^/    | /'
}

step "The place: a repository whose main is this version, an empty server, a second building, a person"
git clone -q --bare "$ROOT" "$T/origin.git"; git -C "$T/origin.git" update-ref refs/heads/main "$TO"; git -C "$T/origin.git" symbolic-ref HEAD refs/heads/main
git -C "$T/origin.git" cat-file -e "$FROM" || fail "the version before is not in this history"
docker build -q -t "$N-empty" - > /dev/null <<'D'
FROM ubuntu:24.04
RUN apt-get update -q && apt-get install -y -q systemd systemd-sysv ca-certificates > /dev/null && rm -f /usr/sbin/policy-rc.d
STOPSIGNAL SIGRTMIN+3
D
docker network create "$N" > /dev/null
SPACE=$(openssl rand -hex 12); OWN="Essai-$(openssl rand -hex 10)"; mkdir "$T/memory"
docker run -d --name "$N-building" --network "$N" --network-alias second-building -e OPTIONS="--append-only --private-repos" restic/rest-server > /dev/null
for try in 1 2 3 4 5 6; do docker exec "$N-building" create_user hydra "$SPACE" > "$T/space" 2>&1 && break; [ "$try" = 6 ] && { cat "$T/space"; fail "the second building gives no account"; }; sleep 2; done
docker restart "$N-building" > /dev/null # it reads its users at the start
docker run -d --name "$N-visitor" --network "$N" --network-alias alert -v "$T/memory:/memory" -v "$HERE:/test:ro" python:3-alpine python3 -m http.server 80 > /dev/null
echo "    Debian 13: $(line 'Debian 13:')"
docker run --rm debian:13 bash -c "apt-get update -q > /dev/null && $(line 'Debian 13:' | sed 's/apt install/apt-get install -y -q --simulate/') > /dev/null" || fail "the packages of the guide, Debian 13"

step "§3, 1 to 6: install"
server a
fill HYDRA_URL "$URL"; fill OWNER_EMAIL gerant@essai.test; fill RESTIC_REPOSITORY "rest:http://hydra:$SPACE@second-building:8000/hydra/"; fill HYDRA_HEARTBEAT_URL http://alert/
fill HYDRA_API_MEMORY 2g
FIRST=$(value OWNER_PASSWORD); PAPER=$(value RESTIC_PASSWORD); SECRET=$(value HYDRA_SECRET_KEY); PLACE=$(value RESTIC_REPOSITORY)
[ "$(on stat -c %a /etc/hydra/hydra.env)" = 600 ] || fail "everybody reads the passwords"
on hydra setup
[ "$(on systemctl list-timers --no-legend 'hydra-*' | wc -l)" = 3 ] || fail "three timers"

step "§3, 7 and 8: the version before, $(short "$FROM"); sign in, change the password, work"
on hydra update "$FROM" > "$T/first.log" 2>&1 || { tail -60 "$T/first.log"; fail "first install"; }
trust; answers
person enter

step "§3, 9: save, prove, alert, by the services that the clock starts"
for s in backup proof watch; do on systemctl start "hydra-$s.service" || { on journalctl -u "hydra-$s" -n 40 --no-pager; fail "hydra $s"; }; on journalctl -u "hydra-$s" -n 1 --no-pager -o cat; done
on hydra status

step "The update is cut while it is built: the version before goes on"
cut "Prepare version" 20; answers; person look
[ "$(now)" = "$(short "$FROM")" ] || fail "version $(now)"

step "Cut during the copy to the second building: the next copy works"
cut "2/3 encrypted" 0.2; answers; person look
on hydra backup | tail -1

step "Cut while the new version starts: HYDRA comes alone, the copy carries the right version"
cut "hydra-api:$(short "$TO")" 3; answers; person look
[ "$(now)" = "$(short "$TO")" ] || fail "the database was changed by $(short "$TO"), the server says $(now)"

step "The power goes during an update: the server starts again by itself"
cut "Prepare version" 1 || true
docker kill "$SERVER" > /dev/null; docker start "$SERVER" > /dev/null
answers; person look

step "The same update again, to its end"
on hydra update "$TO" > "$T/second.log" 2>&1 || { tail -60 "$T/second.log"; fail "update"; }
tail -2 "$T/second.log"; person look
on hydra watch

step "§7, first line: back to the version before, then forward"
on hydra update "$FROM" > "$T/back.log" 2>&1 || { tail -60 "$T/back.log"; fail "back to the version before"; }
answers; person look
on hydra update "$TO" > "$T/forward.log" 2>&1 || { tail -60 "$T/forward.log"; fail "forward again"; }
answers; person look
on hydra backup | tail -1
LAST=$(on bash -c 'set -a; . /etc/hydra/hydra.env; restic snapshots --latest 1' | grep -oE 'version-[0-9a-f]+' | tail -1)
[ "$LAST" = "version-$(short "$TO")" ] || fail "the backup says $LAST"

step "§7, second line: the server is lost, a new one"
docker rm -fv "$N-a" > /dev/null
server b
fill HYDRA_URL "$URL"; fill OWNER_EMAIL gerant@essai.test; fill HYDRA_HEARTBEAT_URL http://alert/; fill HYDRA_API_MEMORY 2g
fill RESTIC_REPOSITORY "$PLACE"; fill RESTIC_PASSWORD "$PAPER"; fill HYDRA_SECRET_KEY "$SECRET"
on hydra setup
on git -C /opt/hydra checkout -q "${LAST#version-}"
on hydra restore > "$T/restore.log" 2>&1 || { tail -60 "$T/restore.log"; fail "restore"; }
tail -3 "$T/restore.log"
trust; answers; person look
on hydra backup | tail -1; on hydra watch; on hydra status

printf '\nALL PROVED: installed, updated, cut four times, gone back, lost, given back\n'
