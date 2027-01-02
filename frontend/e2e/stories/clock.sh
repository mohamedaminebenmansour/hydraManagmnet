#!/bin/bash
# T199: a private PostgreSQL and a HYDRA server whose clock the story moves, day by day. Linux, with the package `faketime` and PostgreSQL 16. Invented data only.
#   clock.sh start            a new empty database and a server, on DAY0 at 07:00 (Tunis)
#   clock.sh set 2026-11-05 10:30
#   clock.sh stop
# BACKEND_PORT (8086), FRONT_PORT (3006), PGPORT (5544), PGDATABASE (hydra_month), WORK (/tmp/hydra-clock), OWNER_EMAIL, OWNER_PASSWORD, NAMES (controle-noms.json), CLOCK_LIB (another library that reads FAKETIME_TIMESTAMP_FILE, where the package is not installed).
set -e
WORK=${WORK:-/tmp/hydra-clock}; BP=${BACKEND_PORT:-8086}; FP=${FRONT_PORT:-3006}; PP=${PGPORT:-5544}; DB=${PGDATABASE:-hydra_month}
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd); RC=$WORK/faketimerc; PG=$(ls -d /usr/lib/postgresql/*/bin | tail -1); PGD=$WORK/pg
FAKE="env LD_PRELOAD=${CLOCK_LIB:-$(ls /usr/lib/*/faketime/libfaketimeMT.so.1 2>/dev/null | head -1)} FAKETIME_TIMESTAMP_FILE=$RC FAKETIME_NO_CACHE=1 FAKETIME_DONT_FAKE_MONOTONIC=1"
AS=""; [ "$(id -u)" = 0 ] && AS="setpriv --reuid=postgres --regid=postgres --clear-groups"
export PGHOST=127.0.0.1 PGUSER=postgres PGPASSWORD=hydra PGPORT=$PP
move() { local d=$(( $(TZ=Africa/Tunis date -d "$1 $2" +%s) - $(date +%s) )); [ $d -ge 0 ] && d=+$d; echo "${d}s" > "$RC"; }
stop() { for f in server front; do [ -f $WORK/$f.pid ] && { kill "$(cat $WORK/$f.pid)" 2>/dev/null || true; }; rm -f $WORK/$f.pid; done; sleep 1; [ -d $PGD ] && $AS $PG/pg_ctl -D $PGD stop -m fast >/dev/null 2>&1 || true; }
case $1 in
  set) move "$2" "$3" ;;                                          # the servers read the file each time they ask the hour
  stop) stop ;;
  start)
    mkdir -p $WORK; chmod 755 $WORK; stop; move "${DAY0:-2026-11-01}" 07:00
    if [ ! -d $PGD ]; then
      mkdir -p $PGD; [ -n "$AS" ] && chown postgres $PGD; echo hydra > $WORK/first; chmod 644 $WORK/first
      $AS $PG/initdb -D $PGD -U postgres --pwfile=$WORK/first -A scram-sha-256 -E UTF8 --locale=C.UTF-8 >/dev/null
      printf "port=%s\nfsync=off\nunix_socket_directories=''\nlisten_addresses='127.0.0.1'\n" $PP | $AS tee -a $PGD/postgresql.conf >/dev/null
    fi
    $AS $FAKE $PG/pg_ctl -D $PGD -l $PGD/log -w start >/dev/null
    psql -d postgres -qc "drop database if exists $DB with (force)" -c "create database $DB" 2>/dev/null; psql -d $DB -qc 'create extension if not exists pgcrypto'
    # T423: as on a real server, the application is not the owner of the tables
    APP=$(openssl rand -hex 16); psql -d postgres -qc "create role hydra_app" 2>/dev/null || true; psql -d postgres -qc "alter role hydra_app login password '$APP' nosuperuser nobypassrls nocreatedb nocreaterole noinherit"
    rm -rf $WORK/files; cp "$(ls $ROOT/backend/target/hydra-*.jar | grep -v plain | head -1)" $WORK/hydra.jar
    export DB_URL=jdbc:postgresql://127.0.0.1:$PP/$DB DB_USER=hydra_app DB_PASSWORD=$APP FLYWAY_USER=postgres FLYWAY_PASSWORD=hydra HYDRA_COOKIE_SECURE=false HYDRA_ALLOWED_ORIGINS=http://localhost:$FP HYDRA_STORAGE_ROOT=$WORK/files HYDRA_STORAGE_PERSISTENT=true \
      PORT=$BP SERVER_PORT=$BP OWNER_EMAIL=${OWNER_EMAIL:-gerant@essai.test} OWNER_PASSWORD=${OWNER_PASSWORD:?the password of the first person, invented} HYDRA_CONTROLE_NAMES_FILE=${NAMES:-$HERE/month/noms.json}
    nohup $FAKE java -jar $WORK/hydra.jar > $WORK/server.log 2>&1 < /dev/null & echo $! > $WORK/server.pid
    for _ in $(seq 1 400); do grep -qE 'Started .* in|FAILED TO START|run failed' $WORK/server.log && break; sleep 1; done
    grep -q 'Started .* in' $WORK/server.log || { tail -30 $WORK/server.log; exit 1; }
    cd $ROOT/frontend; PORT=$FP BACKEND_ORIGIN=http://127.0.0.1:$BP nohup node serve-dist.mjs > $WORK/front.log 2>&1 < /dev/null & echo $! > $WORK/front.pid
    sleep 1; echo "HYDRA lives on $(psql -d $DB -Atc 'select now()')" ;;
  *) echo "clock.sh start | set <day> <hour> | stop"; exit 2 ;;
esac
