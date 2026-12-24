#!/usr/bin/env bash
# side: framework
# Tests of the gates' shared job runner tools/gate-lib.sh (impl-speed GS1)
# with fake lanes (sleep, echo, exit codes): result order, timings, failure
# report, --fail-fast, GATE_JOBS, a crashed lane, TERM/INT stopping every
# lane's processes, the parallel stages (gl_first, gl_after, a red prepare
# stage, the counts lock of the full gate), the gate lock, the parley check point report; and the
# skip rule (GS2): records written by green suites (also in a red run), the
# SKIP line, and the skip matrix: in a workspace of ten tiny git repos the
# real gates' "full --plan" must name exactly the suites that depend on the
# one changed repo (plan table 3); --strict and --no-skip run all; and the
# proof tool gate-compare.py (GS7) on made-up old/new console outputs; and
# tools/app-jar.sh (BF1a): a changed installed framework jar deletes the old
# app jar before package and changes the build key. The full
# gate is taken from ../photracs (PHOTRACS_GATE=<file> for another). No
# real suite runs; about 30 s.
#
#   tools/test-gate-lib.sh        exit 0 = all green, 1 = a test failed
set -uo pipefail
HERE="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
LIB="$HERE/gate-lib.sh"
T="$(mktemp -d "${TMPDIR:-/tmp}/test-gate-lib.XXXXXX")"
trap 'rm -rf "$T"' EXIT
FAILS=0; N=0
check() {  # name condition…
  local name="$1"; shift; N=$((N + 1))
  if "$@"; then echo "ok    $name"; else echo "FAIL  $name"; FAILS=$((FAILS + 1)); fi
}
contains() { grep -qF -- "$2" "$1"; }
lacks() { ! grep -qF -- "$2" "$1"; }

# A fake gate: sources the lib, runs the lanes named in $LANES ("name:kind"),
# prints the summary like the gates do. Kinds: pass, skip, fail, slowN (sleep
# N/10 s then PASS), crash (kill itself), hang (a child sleeping 30 s),
# stubborn (ignores TERM).
cat > "$T/fake-gate.sh" <<EOF
#!/usr/bin/env bash
set -uo pipefail
. "$LIB"
gl_lock "\$FAKE_LOCK" "fake gate \$\$"
gl_init "\$FAKE_RUN"
gl_parley_start fake
lane() {
  case "\$1" in
    pass) echo "log line of \$2" >> "\$FAKE_RUN/\$2.log"; ok "\$2 works" ;;
    skip) note "\$2 skipped" ;;
    fail) for i in \$(seq 1 20); do echo "\$2 log \$i"; done >> "\$FAKE_RUN/\$2.log"; bad "\$2 broke" ;;
    slow*) sleep "0.\${1#slow}"; ok "\$2 slow" ;;
    crash) kill -9 \$BASHPID ;;
    hang) echo started > "\$FAKE_RUN/\$2.started"; sleep 30.4242 ; ok "\$2 never" ;;
    stubborn) trap '' TERM; echo started > "\$FAKE_RUN/\$2.started"; sleep 30.4343 ; ok "\$2 never" ;;
    none) sleep 0.1 ;;
  esac
}
# FAKE_PREP: lanes of a serial prepare stage first; a FAIL there stops the rest
if [ -n "\${FAKE_PREP:-}" ]; then
  par="\$GL_PARALLEL"; GL_PARALLEL=0
  for spec in \$FAKE_PREP; do job "\${spec%%:*}" "\$FAKE_RUN/\${spec%%:*}.log" lane "\${spec#*:}" "\${spec%%:*}"; done
  wait_jobs
  if gl_failed; then GL_STOP=1; GL_STOP_WHY="the prepare stage is red"; fi
  GL_PARALLEL="\$par"
fi
for spec in \$LANES; do job "\${spec%%:*}" "\$FAKE_RUN/\${spec%%:*}.log" lane "\${spec#*:}" "\${spec%%:*}"; done
[ -n "\${FAKE_FIRST:-}" ] && gl_first \$FAKE_FIRST
for a in \${FAKE_AFTER:-}; do gl_after "\${a%%:*}" \${a#*:}; done
wait_jobs
echo "== results"; gl_results
gl_timings
if gl_failed; then gl_fail_report; echo RED; exit 1; fi
echo GREEN
EOF
chmod +x "$T/fake-gate.sh"
export FAKE_LOCK="$T/gate.lock"
fake() {  # run-folder env… -- runs the fake gate, output in $T/<run>.out
  local run="$1"; shift
  env FAKE_RUN="$T/$run" "$@" "$T/fake-gate.sh" > "$T/$run.out" 2>&1
  echo $? > "$T/$run.rc"
}
rc() { cat "$T/$1.rc"; }
order() {  # run -> result lines' lane names in order
  sed -n '/^== results/,/^timings/p' "$T/$1.out" | grep -E '^(PASS|FAIL|SKIP)  ' | awk '{print $2}' | tr '\n' ' '
}

# 1. serial: canonical order, states, timings, failure report
fake serial LANES="a:pass b:skip c:fail d:pass"
check "serial: exit 1 on a FAIL" [ "$(rc serial)" = 1 ]
check "serial: result order = start order" [ "$(order serial)" = "a b c d " ]
check "serial: timings.tsv has 4 lanes" [ "$(tail -n +2 "$T/serial/timings.tsv" | wc -l)" = 4 ]
check "serial: progress marks" contains "$T/serial.out" "done  c  FAIL"
check "serial: timing table" contains "$T/serial.out" "wall time"
check "serial: fail report names the log" contains "$T/serial.out" "--- c failed: last 15 lines of $T/serial/c.log"
check "serial: fail report = last 15 lines" bash -c "grep -c '^    c log' '$T/serial.out' | grep -qx 15 && grep -q '    c log 20' '$T/serial.out' && ! grep -q '    c log 5\$' '$T/serial.out'"
check "serial: lane output printed once" [ "$(grep -c '^PASS  a works' "$T/serial.out")" = 2 ]   # live + summary
fake green LANES="a:pass b:skip"
check "green: exit 0" [ "$(rc green)" = 0 ]

# 2. parallel: canonical order although b ends first; GATE_JOBS=1 serialises
fake par LANES="a:slow8 b:slow1 c:slow4" GL_PARALLEL=1
check "parallel: b ends first" bash -c "grep -n 'done  ' '$T/par.out' | head -1 | grep -q 'done  b'"
check "parallel: summary in start order" [ "$(order par)" = "a b c " ]
wall="$(awk '/wall time/ { print $3 }' "$T/par.out")"
check "parallel: wall time < sum (${wall}s)" [ "${wall:-9}" -le 1 ]
fake jobs1 LANES="a:slow5 b:slow5 c:slow5" GL_PARALLEL=1 GATE_JOBS=1
check "GATE_JOBS=1: one after another" bash -c "s=\$(awk -F'\t' 'NR>1{print \$2, \$3}' '$T/jobs1/timings.tsv' | sort -n | awk 'NR>1 && \$1 < pe {bad=1} {pe=\$2} END{print bad+0}'); [ \$s = 0 ]"
fake serial2 LANES="a:slow3 b:slow1" GL_PARALLEL=1 GL_SERIAL=1
check "--serial: start order = end order" bash -c "grep 'done  ' '$T/serial2.out' | awk '{print \$3}' | tr '\n' ' ' | grep -qx 'a b '"

# 2b. parallel stages (GS5/GS6): start order, dependencies, a red prepare stage
starts() { awk -F'\t' 'NR>1 {print $2, $1}' "$T/$1/timings.tsv" | sort -n | awk '{print $2}' | tr '\n' ' '; }
fake first LANES="a:slow2 b:slow2 c:slow2" GL_PARALLEL=1 GATE_JOBS=1 FAKE_FIRST="c b"
check "gl_first: c, b start first" [ "$(starts first)" = "c b a " ]
check "gl_first: summary keeps the queue order" [ "$(order first)" = "a b c " ]
fake after LANES="a:slow5 b:slow1 c:slow1" GL_PARALLEL=1 FAKE_AFTER="b:a"
check "gl_after: b starts when a has ended" bash -c "awk -F'\t' '\$1==\"a\"{ae=\$3} \$1==\"b\"{bs=\$2} END{exit !(bs >= ae)}' '$T/after/timings.tsv'"
check "gl_after: c does not wait" bash -c "awk -F'\t' '\$1==\"a\"{ae=\$3} \$1==\"c\"{cs=\$2} END{exit !(cs < ae)}' '$T/after/timings.tsv'"
fake afterfail LANES="a:fail b:pass" GL_PARALLEL=1 FAKE_AFTER="b:a"
check "gl_after: a failed dep still lets b run" contains "$T/afterfail.out" "PASS  b works"
fake nodep LANES="a:pass" GL_PARALLEL=1 FAKE_AFTER="a:nolane"
check "gl_after: a dep that is not a lane (fast: no ui) does not wait" [ "$(rc nodep)" = 0 ]
check "full gate: framework-gate runs after ui (G6 = A)" grep -q '^gl_after framework-gate ui' "${PHOTRACS_GATE:-$HERE/../../photracs/tools/gate.sh}"
fake cycle LANES="a:pass b:pass" GL_PARALLEL=1 FAKE_AFTER="a:b b:a"
check "gl_after: a cycle does not hang" [ "$(rc cycle)" = 0 ]
fake prepok FAKE_PREP="p:pass q:none" LANES="a:slow1 b:slow1" GL_PARALLEL=1
check "prepare: green, the run stage runs" [ "$(order prepok)" = "p a b " ]
check "prepare: a lane without result lines is DONE" contains "$T/prepok.out" "done  q  DONE"
check "prepare: run lanes start after it" bash -c "awk -F'\t' '\$1==\"q\"{qe=\$3} \$1==\"a\"{as=\$2} END{exit !(as >= qe)}' '$T/prepok/timings.tsv'"
check "timings: start column" grep -qE '^  a +[0-9.]+  PASS  start +\+[0-9]+ ' "$T/prepok.out"
fake prepred FAKE_PREP="p:fail" LANES="a:pass b:pass" GL_PARALLEL=1
check "prepare: red stops the run stage" contains "$T/prepred.out" "not run (the prepare stage is red): a b"
check "prepare: ... exit 1" [ "$(rc prepred)" = 1 ]
fake serial3 LANES="a:slow1 b:slow1 c:slow1" GL_PARALLEL=1 GL_SERIAL=1 FAKE_FIRST="c" FAKE_AFTER="a:c"
check "--serial: queue order, gl_first ignored" [ "$(starts serial3)" = "a b c " ]

# 2c. the full gate's counts file under a lock (lanes write it in parallel)
sed -n '/^count_set() {/,/^}/p' "${PHOTRACS_GATE:-$HERE/../../photracs/tools/gate.sh}" > "$T/count_set.sh"
(
  COUNTS="$T/gate.counts"; . "$T/count_set.sh"
  for i in $(seq 1 24); do count_set "suite$i" "$i" 0 0 & done; wait
)
check "counts: 24 parallel writers, 24 lines" [ "$(wc -l < "$T/gate.counts")" = 24 ]
check "counts: count_set takes a lock" grep -q flock "$T/count_set.sh"

# 3. crashed lane, --fail-fast
fake crash LANES="a:crash b:pass"
check "crash: FAIL line with rc" contains "$T/crash.out" "FAIL  a: the lane ended with rc 137"
check "crash: the gate goes on" contains "$T/crash.out" "PASS  b works"
fake ff LANES="a:pass b:fail c:pass d:pass" GL_FAIL_FAST=1
check "--fail-fast: c, d not run" contains "$T/ff.out" "not run (--fail-fast): c d"
check "--fail-fast: no PASS of c" lacks "$T/ff.out" "c works"
check "--fail-fast: exit 1" [ "$(rc ff)" = 1 ]

# 4. TERM and INT stop every lane's processes
gone() { ! pgrep -f "sleep $1" > /dev/null; }
for sig in TERM INT; do
  (
    set -m   # so the fake gate does not start with INT ignored
    FAKE_RUN="$T/sig$sig" LANES="a:pass h:hang" GL_PORTS="" "$T/fake-gate.sh" > "$T/sig$sig.out" 2>&1 &
    pid=$!
    for i in $(seq 1 50); do [ -f "$T/sig$sig/h.started" ] && break; sleep 0.1; done
    t0=$SECONDS; kill -"$sig" $pid; wait $pid; echo $? > "$T/sig$sig.rc"; echo $((SECONDS - t0)) > "$T/sig$sig.t"
  )
  check "$sig: gate exits 130" [ "$(rc sig$sig)" = 130 ]
  check "$sig: within 3 s" [ "$(cat "$T/sig$sig.t")" -le 3 ]
  check "$sig: the lane's sleep is gone" gone 30.4242
done
(
  set -m
  FAKE_RUN="$T/stub" LANES="s:stubborn" "$T/fake-gate.sh" > "$T/stub.out" 2>&1 &
  pid=$!
  for i in $(seq 1 50); do [ -f "$T/stub/s.started" ] && break; sleep 0.1; done
  kill -TERM $pid; wait $pid; echo $? > "$T/stub.rc"
)
check "stubborn lane: KILL after 10 s" contains "$T/stub.out" "still runs after 10 s: KILL"
check "stubborn lane: its sleep is gone" gone 30.4343

# 5. the gate lock
FAKE_RUN="$T/holder" LANES="h:hang" "$T/fake-gate.sh" > "$T/holder.out" 2>&1 &
hp=$!
for i in $(seq 1 50); do [ -f "$T/holder/h.started" ] && break; sleep 0.1; done
fake second LANES="a:pass"
check "lock: a second gate refuses with exit 2" [ "$(rc second)" = 2 ]
check "lock: it names the holder" contains "$T/second.out" "pid $hp since"
check "lock: the second gate ran nothing" lacks "$T/second.out" "a works"
fake nested LANES="a:pass" GATE_LOCK_OWNER=$hp
check "lock: a gate started by the holder passes" [ "$(rc nested)" = 0 ]
fake stale LANES="a:pass" GATE_LOCK_OWNER=999999
check "lock: a wrong owner still refuses" [ "$(rc stale)" = 2 ]
kill -TERM $hp; wait $hp 2>/dev/null
fake after LANES="a:pass"
check "lock: free again after the holder ended" [ "$(rc after)" = 0 ]

# 6. the check point report to parley (PARLEY_CHECKPOINT, a fake parley.sh)
mkdir -p "$T/parley"
printf '#!/usr/bin/env bash\necho "$*" >> "%s/parley/calls"\n' "$T" > "$T/parley/parley.sh"; chmod +x "$T/parley/parley.sh"
fake pnone LANES="a:pass"
check "parley: no variable, no call" [ ! -f "$T/parley/calls" ]
fake pgreen LANES="a:pass b:skip" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: start reported" grep -qx 'gate-report CPX start fake' "$T/parley/calls"
check "parley: end with exit 0 and summary" grep -qx 'gate-report CPX end 0 fake: GREEN, 1 lane(s) green, 1 skipped, 0 failed' "$T/parley/calls"
: > "$T/parley/calls"
fake pred LANES="a:fail" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: a red gate reports exit 1" grep -q '^gate-report CPX end 1 fake: RED' "$T/parley/calls"
check "parley: the result is unchanged" [ "$(rc pred)" = 1 ]
: > "$T/parley/calls"
fake pinner LANES="a:pass" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX GATE_PARLEY_OUTER=1
check "parley: an inner gate reports nothing" [ ! -s "$T/parley/calls" ]
printf '#!/usr/bin/env bash\nexit 7\n' > "$T/parley/parley.sh"
fake pbroken LANES="a:pass" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: a failing parley.sh changes nothing" [ "$(rc pbroken)" = 0 ]

# 7. the skip rule: a workspace of ten tiny git repos and the real gates
W="$T/ws"; mkdir -p "$W/cyrodracs_db" "$T/flutter/bin"
printf '#!/bin/sh\nexit 0\n' > "$T/flutter/bin/flutter"; chmod +x "$T/flutter/bin/flutter"
REPOS10="cyrodracs cyrodracs_frontend cyrodracs_docs cyrodracs_demo cyrodracs_demo_frontend cyrodracs_demo_docs photracs photracs_frontend photracs_tests_ui photracs_docs"
for r in $REPOS10; do
  mkdir -p "$W/$r"
  ( cd "$W/$r" && git init -q && printf '.cache/\n.mvn/\n' > .gitignore && echo "$r" > README \
    && git add . && git -c user.name=t -c user.email=t@t commit -q -m init )
done
mkdir -p "$W/cyrodracs/tools" "$W/photracs/tools"
cp "$HERE/gate-lib.sh" "$HERE/gate.sh" "$W/cyrodracs/tools/"
PGATE="${PHOTRACS_GATE:-$HERE/../../photracs/tools/gate.sh}"   # the full gate (photracs repo)
cp "$PGATE" "$W/photracs/tools/gate.sh"
export FLUTTER="$T/flutter/bin/flutter"
FW_SUITES="framework flutter demo demo-release demo-ui"
P_SUITES="backend webapp release importer ui"
records() {  # mode [suite…]: write green records of every (or the given) suite
  local mode="$1"; shift
  ( . "$LIB"; gl_keys_snapshot "$W" "$FLUTTER"
    for s in ${*:-$FW_SUITES $P_SUITES}; do
      case " $FW_SUITES " in *" $s "*) f="$W/cyrodracs/.cache/gate.suites" ;; *) f="$W/photracs/.cache/gate.suites" ;; esac
      mkdir -p "$(dirname "$f")"; gl_record_put "$f" "$s" "$mode" 5 0 1 test
    done )
}
plan() {  # args… -> the suites planned RUN, sorted, one line
  CYRODRACS_WORKSPACE="$W" "$W/photracs/tools/gate.sh" "$@" --plan > "$T/plan.out" 2>&1
  grep -oE 'PLAN  RUN   [a-z-]+' "$T/plan.out" | awk '{print $3}' | sort | tr '\n' ' ' | sed 's/ $//'
}
srt() { tr ' ' '\n' <<< "$*" | grep . | sort | tr '\n' ' ' | sed 's/ $//'; }
check "plan: no records -> all run" [ "$(plan full)" = "$(srt $FW_SUITES $P_SUITES)" ]
records full
check "plan: all records -> nothing runs" [ -z "$(plan full)" ]
check "plan: SKIP line names the own repo first" grep -qE 'PLAN  SKIP  ui +unchanged since [0-9a-f]{7}\+? \(photracs_tests_ui; cyrodracs [0-9a-f]{7}\+?, .*green [0-9]{2}\.[0-9]{2}\. [0-9:]{5}, 5/0/1\)' "$T/plan.out"
declare -A WANT=(
  [cyrodracs]="framework demo demo-release demo-ui backend release ui"
  [cyrodracs_frontend]="flutter demo demo-release demo-ui backend webapp release ui"
  [cyrodracs_docs]="framework"
  [cyrodracs_demo]="demo demo-release demo-ui"
  [cyrodracs_demo_frontend]="demo demo-release demo-ui"
  [cyrodracs_demo_docs]=""
  [photracs]="backend release importer ui"
  [photracs_frontend]="backend webapp release ui"
  [photracs_tests_ui]="backend release ui"
  [photracs_docs]=""
)
for r in $REPOS10; do
  echo change > "$W/$r/changed.txt"
  got="$(plan full)"
  check "matrix: $r changed -> ${WANT[$r]:-nothing}" [ "$got" = "$(srt ${WANT[$r]})" ]
  [ "$got" = "$(srt ${WANT[$r]})" ] || echo "      got: $got"
  check "matrix: $r named as changed" bash -c "[ -z '${WANT[$r]}' ] || grep -q 'changed: .*$r' '$T/plan.out'"
  rm "$W/$r/changed.txt"
done
check "plan: --strict runs all" [ "$(plan full --strict)" = "$(srt $FW_SUITES $P_SUITES)" ]
check "plan: --no-skip runs all" [ "$(plan full --no-skip)" = "$(srt $FW_SUITES $P_SUITES)" ]
check "plan: a full record counts for fast" [ -z "$(plan fast)" ]
check "plan: fast lists the UI suites as full only" bash -c "grep -q 'PLAN  -     ui  *full only' '$T/plan.out' && grep -q 'PLAN  -     demo-ui  *full only' '$T/plan.out'"
records fast importer flutter
check "plan: a fast record does not count for full" [ "$(plan full)" = "flutter importer" ]
check "plan: ... and says so" grep -q 'importer *unchanged, but the last green run was fast' "$T/plan.out"
check "plan: a fast record counts for fast" [ -z "$(plan fast)" ]
records full
git -C "$W/cyrodracs_frontend" tag v9.9.9
check "plan: a new framework tag -> webapp and both release checks" [ "$(plan full)" = "demo-release release webapp" ]
git -C "$W/cyrodracs_frontend" tag -d v9.9.9 > /dev/null
mkdir -p "$W/photracs/.mvn"; echo "-Dcyrodracs.groupId=sciens" > "$W/photracs/.mvn/maven.config"
records full
echo "-Dcyrodracs.groupId=other" > "$W/photracs/.mvn/maven.config"
check "plan: a changed private switch -> backend, release, ui" [ "$(plan full)" = "backend release ui" ]
records full
check "plan: GATE_SKIP_MAX_AGE=0 runs all" [ "$(GATE_SKIP_MAX_AGE=0 plan full)" = "$(srt $FW_SUITES $P_SUITES)" ]
check "plan: no age limit by default" [ -z "$(plan full)" ]
CYRODRACS_WORKSPACE="$W" "$W/cyrodracs/tools/gate.sh" full --stage bogus > "$T/stage.out" 2>&1
check "--stage: a wrong stage is refused (exit 2)" [ $? = 2 ]
check "--stage: prepare and run are planned like the whole gate" bash -c "CYRODRACS_WORKSPACE='$W' '$W/cyrodracs/tools/gate.sh' full --stage run --plan | grep -q 'PLAN  SKIP  demo-ui'"

# 8. records from lanes: green suites are written even in a red run (G2)
{
  echo '#!/usr/bin/env bash'
  echo 'set -uo pipefail'
  echo ". '$LIB'"
  echo "gl_keys_snapshot '$W' '$FLUTTER'"
  echo 'gl_init "$FAKE_RUN"'
  echo 'lane_ok()  { f=0; s=0; p=7; gl_counts importer 7 0 0; ok "importer tests: 7 passed"; }   # globals like the real steps'
  echo 'lane_bad() { bad "flutter tests: broke"; }'
  echo "gl_suite '$T/rec' importer fast 'importer tests' importer - lane_ok"
  echo "gl_suite '$T/rec' flutter fast 'flutter tests' flutter - lane_bad"
  echo 'wait_jobs'
  echo 'gl_results'
} > "$T/suite-gate.sh"
chmod +x "$T/suite-gate.sh"
FAKE_RUN="$T/sg1" "$T/suite-gate.sh" > "$T/sg1.out" 2>&1
check "records: the green suite is written in a red run" grep -qE '^importer [0-9a-f]{16} fast photracs=[0-9a-f]{7}\+? photracs=[0-9a-f]{16} 7 0 0 ' "$T/rec"
check "records: the red suite is not" bash -c "! grep -q '^flutter ' '$T/rec'"
FAKE_RUN="$T/sg2" "$T/suite-gate.sh" > "$T/sg2.out" 2>&1
check "records: second run skips the green suite" grep -qE '^SKIP  importer tests: skipped: unchanged since [0-9a-f]{7}\+? \(photracs; green .*, 7/0/0\)' "$T/sg2.out"
check "records: and runs the red one again" grep -q '^FAIL  flutter tests: broke' "$T/sg2.out"

# 9. tools/gate-compare.py (GS7): an old (serial, one UI run) and a new
# (parallel, sharded) console output; the new lines are accepted, times,
# hashes and paths masked; a count, a check or a test name that differs is
# found; the failure-path lines of a red run are read
CMP="$HERE/gate-compare.py"
mkdir -p "$T/cmp/old/reports/ui" "$T/cmp/new/reports/ui" "$T/cmp/bad/reports/ui"
cat > "$T/cmp/old/console.log" <<'EOF'
gate full (strict)  workspace /w  logs /w/photracs/.cache/gate/2026-12-24T01-00-00
PASS  port 8090: free
PASS  backend tests: 227 passed, 0 failed, 0 skipped

gate full summary  (2026-12-24 01:30)
  cyrodracs            b870ec6
  cyrodracs_docs       c8d7ff3 +changes
  PASS  port 8090: free
  PASS  framework gate: framework tests: 98 passed, 0 failed, 0 skipped
  PASS  framework gate: demo backend release build: cyrodracs_demo 4cbcb7a builds offline
  PASS  backend tests: 227 passed, 0 failed, 0 skipped (as at start)
  SKIP  backend: photracs not pushed (no origin/main); framework tag on GitHub not checked
  PASS  ui tests: 174 passed, 0 failed, 0 skipped
  PASS  UI backend.log: Database migrations: up to date (68 scripts)
gate full: GREEN
EOF
cat > "$T/cmp/new/console.log" <<'EOF'
gate full (strict)  workspace /w  logs /w/photracs/.cache/gate/2026-12-24T02-00-00
[02:00:01] start framework-prepare
PASS  framework gate: framework tests: 98 passed, 0 failed, 0 skipped

gate full summary  (2026-12-24 02:16)
  cyrodracs            1234abc
  cyrodracs_docs       c8d7ff3 +changes
  PASS  port 8090: free
  PASS  framework gate: framework tests: 98 passed, 0 failed, 0 skipped
  PASS  framework gate: demo backend release build: cyrodracs_demo 9f9f9f9 builds offline
  PASS  backend tests: 227 passed, 0 failed, 0 skipped
  SKIP  backend: photracs not pushed (no origin/main); framework tag on GitHub not checked
  PASS  UI shards: 2 shards at the same time (s1 125/0/0 in 719 s, s2 49/0/0 in 726 s), each of the 32 test classes ran in one shard
  PASS  ui tests: 174 passed, 0 failed, 0 skipped
  PASS  UI backend.log: Database migrations: up to date (68 scripts) (2 shards)
timings (seconds; start = seconds after the gate's start; /w/photracs/.cache/gate/x/timings.tsv):
  framework-prepare         12.0  PASS  start    +0  framework-gate-prepare.log
  photracs-install           2.0  DONE  start   +12  photracs-install.log
  ui-build                   4.3  DONE  start   +14  ui-build.log
  ui                       737.0  PASS  start   +18  ui-tests.log
  wall time                  977
framework gate lanes (/w/cyrodracs/.cache/gate/x-run/timings.tsv):
  fw:demo-ui                220.9  PASS  start  +755
gate full: GREEN
EOF
ui_report() {  # file class case… (a case "name:skip" is skipped, "name:fail" failed)
  local f="$1" cl="$2" c; shift 2
  { echo "<testsuite name=\"$cl\" tests=\"$#\">"
    for c in "$@"; do
      case "$c" in
        *:skip) echo "<testcase classname=\"$cl\" name=\"${c%:skip}\"><skipped/></testcase>" ;;
        *:fail) echo "<testcase classname=\"$cl\" name=\"${c%:fail}\"><failure/></testcase>" ;;
        *) echo "<testcase classname=\"$cl\" name=\"$c\"/>" ;;
      esac
    done
    echo "</testsuite>"; } > "$f"
}
ui_report "$T/cmp/old/reports/ui/TEST-a.ATest.xml" a.ATest one two
ui_report "$T/cmp/old/reports/ui/TEST-a.BTest.xml" a.BTest three four:skip
ui_report "$T/cmp/new/reports/ui/TEST-a.ATest.xml" a.ATest two one   # shard 1
ui_report "$T/cmp/new/reports/ui/TEST-a.BTest.xml" a.BTest three four:skip   # shard 2
"$CMP" "$T/cmp/old" "$T/cmp/new" > "$T/cmp1.out" 2>&1
check "compare: old serial and new sharded run are the same (exit 0)" [ $? = 0 ]
check "compare: says SAME with the test cases" contains "$T/cmp1.out" "gate-compare: SAME (verdict GREEN, 7 checks, 3 suites with counts, test cases compared)"
check "compare: the UI shards line is listed, not compared" contains "$T/cmp1.out" "shard line (new, not compared): PASS  UI shards: 2 shards"
check "compare: the DONE build lanes of the timing table are read" contains "$T/cmp1.out" "new: build lanes DONE: photracs-install ui-build"
check "compare: the UI test cases are the union of the shards" contains "$T/cmp1.out" "tests ui: the same 4 test cases with the same outcomes"
# a different count, a missing check, a test case with another outcome and one missing
sed -e 's/ui tests: 174 passed/ui tests: 173 passed/' -e '/SKIP  backend: photracs not pushed/d' "$T/cmp/new/console.log" > "$T/cmp/bad/console.log"
ui_report "$T/cmp/bad/reports/ui/TEST-a.ATest.xml" a.ATest one:fail
ui_report "$T/cmp/bad/reports/ui/TEST-a.BTest.xml" a.BTest three four:skip
"$CMP" "$T/cmp/old" "$T/cmp/bad" > "$T/cmp2.out" 2>&1
check "compare: differences give exit 1" [ $? = 1 ]
check "compare: the count of the suite ui differs" contains "$T/cmp2.out" "counts ui: old 174/0/0, new 173/0/0"
check "compare: a check only in old" contains "$T/cmp2.out" "check only in old: SKIP  backend: photracs not pushed"
check "compare: a test case only in old" contains "$T/cmp2.out" "test only in old (ui): a.ATest#two"
check "compare: a test case with another outcome" contains "$T/cmp2.out" "test outcome (ui): a.ATest#one: old pass, new failure"
# red runs: the failure-path lines of both gates
cat > "$T/cmp/red-old.log" <<'EOF'
gate full summary  (2026-12-24 01:30)
  FAIL  framework gate: cyrodracs/tools/gate.sh full failed or refused (rc 1, see framework-gate.log)
  FAIL  backend tests: 226 passed, 1 failed, 0 skipped
gate full: RED (logs: /w/photracs/.cache/gate/2026-12-24T01-00-00)
EOF
cat > "$T/cmp/red-new.log" <<'EOF'
prepare: red, the run stage does not start
stage A: red, stage B does not start

gate full summary  (2026-12-24 02:30)
  FAIL  framework gate: cyrodracs/tools/gate.sh full --stage prepare failed or refused (rc 1, see framework-gate-prepare.log)
  FAIL  backend tests: 226 passed, 1 failed, 0 skipped
timings (seconds; start = seconds after the gate's start; /w/t.tsv):
  framework-prepare         12.0  FAIL  start    +0  framework-gate-prepare.log
  ui                           -  not run
  wall time                   15
  not run (stage A is red): ui webapp
--- backend failed: last 15 lines of /w/photracs-tests.log
    [ERROR] Tests run: 227, Failures: 1
gate full: RED (logs: /w/photracs/.cache/gate/2026-12-24T02-30-00)
EOF
"$CMP" "$T/cmp/red-old.log" "$T/cmp/red-new.log" > "$T/cmp3.out" 2>&1
check "compare: two red runs with the same failures are the same (--stage, rc, log masked)" [ $? = 0 ]
check "compare: reads 'stage A: red'" contains "$T/cmp3.out" "new: stage A: red, stage B does not start"
check "compare: reads 'prepare: red'" contains "$T/cmp3.out" "new: prepare: red"
check "compare: reads 'not run (stage A is red)'" contains "$T/cmp3.out" "new: not run (stage A is red): ui webapp"
check "compare: a not-run lane of the timing table" contains "$T/cmp3.out" "new: lanes not run: ui"
"$CMP" "$T/cmp/old" "$T/cmp/red-new.log" > "$T/cmp4.out" 2>&1
check "compare: green against red is different" bash -c "[ \$? = 0 ] || true; grep -q 'verdict: old GREEN, new RED' '$T/cmp4.out'"

# 10. tools/app-jar.sh (BF1a = A): a fake app whose ./mvnw package, like
# Maven without clean, keeps an existing target jar; it puts the installed
# framework jar into BOOT-INF/lib only when it writes a new jar
AJ="$HERE/app-jar.sh"
A="$T/app"; M="$T/m2"; FJ="$M/sciens/cyrodracs/9.9.9/cyrodracs-9.9.9.jar"
mkdir -p "$A/.mvn" "$A/target" "$(dirname "$FJ")"
printf '%s\n' -Dcyrodracs.groupId=sciens -Dcyrodracs.version=9.9.9 > "$A/.mvn/maven.config"
cat > "$A/mvnw" <<EOF
#!/usr/bin/env bash
j=target/fake-0.0.1.jar
[ -f "\$j" ] && exit 0
python3 -c 'import sys, zipfile; z = zipfile.ZipFile(sys.argv[1], "w"); z.write(sys.argv[2], "BOOT-INF/lib/cyrodracs-9.9.9.jar"); z.close()' "\$j" "\${FAKE_WRONG_JAR:-$FJ}"
touch "\$j.original"
EOF
chmod +x "$A/mvnw"
echo framework-A > "$FJ"
export MAVEN_REPO="$M"
hA="$("$AJ" hash "$A")"
"$AJ" package "$A" fake > "$T/aj1.out" 2>&1
check "app-jar: first build green" [ $? = 0 ]
check "app-jar: the jar holds the installed framework jar" "$AJ" check "$A/target/fake-0.0.1.jar" "$A"
"$AJ" package "$A" fake > "$T/aj2.out" 2>&1
check "app-jar: unchanged framework jar -> the target jar is kept" lacks "$T/aj2.out" "deleted before package"
echo framework-B > "$FJ"
hB="$("$AJ" hash "$A")"
check "app-jar: a changed framework jar changes the hash (the runners' build key)" [ "$hA" != "$hB" ] && [ ${#hB} = 16 ]
check "app-jar: check sees the old jar as stale" bash -c "! '$AJ' check '$A/target/fake-0.0.1.jar' '$A'"
"$AJ" package "$A" fake > "$T/aj3.out" 2>&1
check "app-jar: changed framework jar -> rebuild green" [ $? = 0 ]
check "app-jar: ... the old target jar was deleted first" contains "$T/aj3.out" "fake-0.0.1.jar holds another framework jar than the installed one: deleted before package"
check "app-jar: ... the new jar holds the new framework jar" "$AJ" check "$A/target/fake-0.0.1.jar" "$A"
echo framework-C > "$FJ"; echo other > "$T/other.jar"; rm -f "$A/target/fake-0.0.1.jar"
FAKE_WRONG_JAR="$T/other.jar" "$AJ" package "$A" fake > "$T/aj4.out" 2>&1
check "app-jar: a build on another framework jar is red" [ $? = 1 ]
rm -f "$FJ"
"$AJ" package "$A" fake > "$T/aj5.out" 2>&1
check "app-jar: no installed framework jar -> exit 2" [ $? = 2 ]
check "app-jar: hash says none" [ "$("$AJ" hash "$A")" = none ]
unset MAVEN_REPO
# the five scripts that build an app jar use it, and their build keys hold the hash
WSR="$HERE/../.."
for s in photracs/dev-app.sh photracs_tests_ui/run.sh cyrodracs_demo/dev-app.sh cyrodracs_demo/ui-tests/run.sh; do
  [ -f "$WSR/$s" ] || continue
  check "app-jar: $s builds through app-jar.sh package" grep -q '"$APP_JAR" package ' "$WSR/$s"
  check "app-jar: $s has the framework jar hash in its backend key" grep -q '^backend_key() {.*"$APP_JAR" hash ' "$WSR/$s"
  check "app-jar: $s has no plain package build left" bash -c "! grep -q 'mvnw -q package' '$WSR/$s'"
done
[ -f "$WSR/cyrodracs_demo/db/demo-db.sh" ] \
  && check "app-jar: cyrodracs_demo/db/demo-db.sh builds through app-jar.sh package" grep -q 'tools/app-jar.sh" package ' "$WSR/cyrodracs_demo/db/demo-db.sh"

echo
if [ $FAILS = 0 ]; then echo "test-gate-lib: $N checks, all green"; exit 0; fi
echo "test-gate-lib: $FAILS of $N checks FAILED (outputs in $T, kept)"; trap - EXIT; exit 1
