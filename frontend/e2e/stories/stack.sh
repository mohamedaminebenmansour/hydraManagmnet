#!/bin/bash
# T423: one HYDRA for the stories, as a real server runs: the application signs in to the database as `hydra_app` (not the owner of the tables), Flyway as the owner. Invented data only.
#   stack.sh start|restart|stop <number>     number 1, 2, 3…: its own database hydra_s<number>, server 808<number>, pages 300<number>; they can run side by side
#   eval "$(stack.sh env <number>)"          the variables that a story reads
# PGHOST, PGPORT, PGUSER, PGPASSWORD: a PostgreSQL 16 made for this, never a real one (« start » empties the database). LASTS=false: a storage that does not last. PUSH=1: notices go to push.mjs.
# DEMO=<password>: with the demo companies (then TEST=<round> for the company of T231, or MONEY=true). WORK (/tmp/hydra-stack). The jar and the pages are built before.
set -e
N=${2:?number}; HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd); W=${WORK:-/tmp/hydra-stack}/$N; DB=hydra_s$N; BP=$((8080 + N)); FP=$((3000 + N))
export PGHOST=${PGHOST:-127.0.0.1} PGPORT=${PGPORT:-5432} PGUSER=${PGUSER:-postgres} PGPASSWORD=${PGPASSWORD:-hydra}
# « Today » is the day in Tunisia, as on the real server (compose.yml): between 23 h and midnight UTC the two are not the same day.
export TZ=Africa/Tunis PGTZ=Africa/Tunis
halt() { [ -f "$W/$1.pid" ] && { kill "$(cat "$W/$1.pid")" 2>/dev/null || true; for _ in $(seq 1 60); do kill -0 "$(cat "$W/$1.pid")" 2>/dev/null || break; sleep .5; done; rm -f "$W/$1.pid"; } || true; }
serve() {
  [ -n "$DEMO" ] && export SPRING_PROFILES_ACTIVE=demo HYDRA_DEMO_PASSWORD=$DEMO HYDRA_DEMO_TEST=$TEST HYDRA_DEMO_MONEY=${MONEY:-false}
  [ -n "$PUSH" ] && export HYDRA_PUSH_KEY=essai HYDRA_PUSH_INSTEAD=http://127.0.0.1:9911/
  cd "$W"; : > server.log
  DB_URL=jdbc:postgresql://$PGHOST:$PGPORT/$DB DB_USER=hydra_app DB_PASSWORD=$(cat "${W%/*}/app") FLYWAY_USER=$PGUSER FLYWAY_PASSWORD=$PGPASSWORD PORT=$BP HYDRA_COOKIE_SECURE=false HYDRA_ALLOWED_ORIGINS=http://localhost:$FP \
    HYDRA_STORAGE_ROOT=$W/files HYDRA_STORAGE_PERSISTENT=${LASTS:-true} OWNER_EMAIL=gerant@essai.test OWNER_PASSWORD="Essai-$(cat "${W%/*}/app")" \
    nohup java -Xmx${HEAP:-900m} -jar "$W/hydra.jar" > "$W/server.log" 2>&1 < /dev/null & echo $! > "$W/server.pid"
  for _ in $(seq 1 120); do grep -qE 'Started .* in|FAILED TO START|run failed' "$W/server.log" && break; sleep 1; done
  grep -q 'Started .* in' "$W/server.log" || { tail -30 "$W/server.log"; exit 1; }
}
case $1 in
  env) echo "export TZ=$TZ PGTZ=$PGTZ HYDRA_URL=http://localhost:$FP PGDATABASE=$DB PGHOST=$PGHOST PGPORT=$PGPORT PGUSER=$PGUSER PGPASSWORD=$PGPASSWORD FILES=$W/files RESTART='$HERE/stack.sh restart $N' STOP='$HERE/stack.sh halt $N'" ;;
  halt) halt server ;;
  stop) halt server; halt front ;;
  restart) halt server; serve ;;
  start)
    mkdir -p "$W"; halt server; halt front; rm -rf "$W/files"
    (umask 077; [ -f "${W%/*}/app" ] || openssl rand -hex 16 > "${W%/*}/app")
    psql -d postgres -qv ON_ERROR_STOP=1 -v pw="$(cat "${W%/*}/app")" 2>/dev/null <<'SQL' || true
select pg_advisory_lock(423) \g /dev/null
select 'create role hydra_app' where not exists (select 1 from pg_roles where rolname = 'hydra_app') \gexec
alter role hydra_app login password :'pw' nosuperuser nobypassrls nocreatedb nocreaterole noinherit;
SQL
    psql -d postgres -qc "drop database if exists $DB with (force)" -c "create database $DB" 2>/dev/null; psql -d $DB -qc 'create extension if not exists pgcrypto'
    cp "$(ls "$ROOT"/backend/target/hydra-*.jar | grep -v plain | head -1)" "$W/hydra.jar"
    (serve); cd "$ROOT/frontend"; PORT=$FP BACKEND_ORIGIN=http://127.0.0.1:$BP nohup node serve-dist.mjs > "$W/front.log" 2>&1 < /dev/null & echo $! > "$W/front.pid" ;;
  *) sed -n '2,7p' "${BASH_SOURCE[0]}"; exit 2 ;;
esac
