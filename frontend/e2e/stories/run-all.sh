#!/bin/bash
# T423: plays every story on HYDRA started as on a real server (stack.sh: the limited database user). One line for each story: green, red or « not played » with the reason.
#   run-all.sh [lane…]      lanes: one two money simple voice clock alone (all when none is said; « alone » measures time: last)      OUT (/tmp/hydra-stories): a folder and a journal for each story
# HYDRA_V0: the folder of the phone app, with `flutter` in the PATH (stories 22 and 197). The clock needs the package faketime. SHOTS=no by default.
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd); ALL=${OUT:-/tmp/hydra-stories}; export SHOTS=${SHOTS:-no}; mkdir -p "$ALL"; cd "$HERE/../.."
say() { printf '%-28s %s\n' "$1" "$2" | tee -a "$ALL/result.txt"; }
play() {  # name [variables…]: a story played in several parts (ONLY=, WHO=) has a folder for each part
  local s=$1 from=$SECONDS code v d; shift; d=$s; for v in "$@"; do case $v in ONLY=*|WHO=*) d=$s-${v#*=}; d=${d//,/_};; esac; done; mkdir -p "$ALL/$d"
  env "$@" OUT="$ALL/$d" timeout ${LIMIT:-1500} node "$HERE/${FILE:-$s}.mjs" > "$ALL/$d/journal.txt" 2>&1; code=$?
  local faults; faults=$(grep -cE '^(FAULT|FAUTE)\b' "$ALL/$d/journal.txt")
  if [ $code = 0 ] && [ "$faults" = 0 ]; then say "$d" "green  $((SECONDS - from)) s, $(grep -cE '^OK\b' "$ALL/$d/journal.txt") lines"; else say "$d" "RED    code $code, $faults fault(s), $((SECONDS - from)) s"; fi
}
up() { "$HERE/stack.sh" start "$1" > "$ALL/stack-$1.txt" 2>&1 || { say "stack $1" "RED does not start"; return 1; }; eval "$("$HERE/stack.sh" env "$1")"; }
one()   { ( up 1 && for s in 21-voice-day 27-wrong-person 30-contract-facts 31-material-clock 367-the-chain 371-site-mode 376-reports 378-trench 379-check-a-stretch 381-his-account 384-he-proposes 385-three-warnings 39-margin-per-price 398-rock 401-price-of-the-rock 402-what-the-rock-took 408-phone-state; do play $s; done; "$HERE/stack.sh" stop 1 ) }
once()  { printf 'Essai-%s' "$(openssl rand -hex 8)"; }      # a new one for each run, never written anywhere
two()   { ( up 2 && for s in 410-ended-paper 411-only-what-we-use 413-final-cost 41-given-against-laid 42-what-is-missing 179-contract-models 191-remind 28-trial-kit 28-role-sheets 340-every-form 201-leave-and-support; do play $s; done; "$HERE/stack.sh" stop 2 )
          ( DEMO=$(once); export DEMO TEST=1; up 2 && for _ in $(seq 60); do grep -q 'company of the test\|test company' "${WORK:-/tmp/hydra-stack}/2/server.log" && break; sleep 1; done; play 418-three-people STORY_PASSWORD="$DEMO"; "$HERE/stack.sh" stop 2 ) }
money() { ( up 4 && for s in 426-the-visit 427-the-evidence 428-three-bons 430-one-pipe; do play $s; done; for o in 1,2,3,4,5,6,7,12 8,9,10,11 13,14,15,16,17,18,19,20,21,22,23,24; do play 429-twenty-four ONLY=$o; done; play 447-the-supplier; play 448-the-client; play 449-thirty-problems; play 450-same-everywhere; "$HERE/stack.sh" stop 4 ) }
simple() { ( up 5 && for s in 436-stretches-together 439-press-twice 439-break-the-money 437-ten-tasks 454-the-first-day 455-the-old-lists 456-two-companies 459-found-late; do play $s; done; for w in gerant finance conducteur; do play 438-small-large-keyboard WHO=$w; done; "$HERE/stack.sh" stop 5 ) }
voice() { ( export PUSH=1; up 3 && { play 23-told-at-once; play 24-fast-listener; play 22-say-offline; if [ -n "$HYDRA_V0" ]; then play 197-voice-first; else say 197-voice-first "not played: HYDRA_V0 is not said"; fi; }; "$HERE/stack.sh" stop 3 )
          ( export LASTS=false; up 3 && play 25-private-sounds; "$HERE/stack.sh" stop 3 ) }
clock() { ls /usr/lib/*/faketime/libfaketimeMT.so.1 > /dev/null 2>&1 || [ -n "$CLOCK_LIB" ] || { say "199, 409" "not played: no faketime"; return; }
          for s in 199-invented-month 409-the-month 439-new-year 446-the-cash-box; do ( [ $s = 439-new-year ] && export DAY0=2026-12-31; OWNER_PASSWORD=$(once); export OWNER_PASSWORD OWNER_EMAIL=gerant@essai.test; if "$HERE/clock.sh" start > "$ALL/clock.txt" 2>&1; then play $s HYDRA_URL=http://localhost:3006 PGHOST=127.0.0.1 PGUSER=postgres PGPASSWORD=hydra PGPORT=5544 PGDATABASE=hydra_month; else say "$s" "RED    the server with the moved clock does not start"; fi; "$HERE/clock.sh" stop ); done; }
alone() { ( up 1 && { play 26-fast; play 439-large-company; }; "$HERE/stack.sh" stop 1 ) }
say "416, upgrade" "not played here: they need the database of an older version, docs/core/UPDATE-PROOF.md"
[ $# = 0 ] && set -- one two money simple voice clock alone
for lane in "$@"; do if [ "$lane" = alone ]; then wait; alone; else $lane & fi; done; wait
! grep -q RED "$ALL/result.txt"
