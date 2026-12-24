#!/usr/bin/env bash
# side: framework
# The small framework gate (decision R5-Q5, repo split phase E3; guide:
# cyrodracs_docs dev/testing.md, "The gate"). It checks what the framework
# repos hold on their own. The full gate, with the application's tests,
# the databases and the UI tests, is photracs/tools/gate.sh; run that one at
# the end of a piece of work. Since playground D5 the full gate runs this
# gate first, in its own mode (fast or full; --strict only when given
# there), and takes its PASS/FAIL/SKIP lines over: everything below is no
# longer repeated there. No check may pass silently: a missing folder,
# a suite that ran nothing or a skipped test more than last time is red.
#
#   tools/gate.sh fast|full [--strict] [--no-skip] [--plan] [--serial]
#                           [--fail-fast] [--stage prepare|run]
#   fast: during the work (about 1 min); full: + the demo's browser tests,
#   docs check strict (about 4-4.5 min). A suite unchanged since its last
#   green run is skipped ("skipped: unchanged since <hash>"); --strict and
#   --no-skip never skip; --plan prints RUN/SKIP per suite and runs nothing.
#   Two stages (impl-speed GS5): prepare (serial: step 1, the demo's
#   framework install, full: the demo's UI build) and run (the other steps
#   as parallel lanes); a red build in prepare stops the gate. Alone it does
#   both; --stage runs one (the full gate photracs/tools/gate.sh runs
#   prepare in its stage A and run as one lane of its stage B). --serial:
#   lanes one after another; --fail-fast: the first FAIL stops it
#
#   1. ./mvnw verify in cyrodracs, a Maven reactor (the unit tests of every
#      module, summed over */target/surefire-reports, and the library jar;
#      the run also writes the GraphQL schema to a scratch file)
#   2. schema from step 1 equals cyrodracs_docs
#      docs/reference/_generated/schema.graphqls
#   3. flutter test in cyrodracs_frontend (skip rule: unchanged library)
#   4. the demo (cyrodracs_demo, the framework's own application; playground
#      model v5 4.6): cyrodracs_demo/tools/ensure-framework.sh (installs the
#      framework when stale; the private switch must exist afterwards, else
#      the demo would test the release), ./mvnw test in cyrodracs_demo, and
#      the demo's release check tools/app-release-check.sh (shared with
#      photracs' full gate, playground D2c: version rule on both sides, the
#      demo and its web app built offline on the released framework and
#      library without the switches, never JitPack; framework or library
#      ahead of its tag: a note, red only with an explicit --strict, not by
#      full alone; with the demo's browser tests ui-tests/ as third argument:
#      their switch, version and offline build on the released testkit).
#      its builds when their key changed (always with --strict / --no-skip)
#   4d. the demo's dump against the V scripts (model v5 5.6, DF3): the
#      ledger in cyrodracs_demo/db/demo.sql lacks a V script of the framework
#      = a re-dump is due; a note, red only with an explicit --strict
#   4u. full only: the demo's browser tests cyrodracs_demo/ui-tests/run.sh
#      (playground D9a; ports 8191/8292, a database built from the dump) and
#      the backend.log of that run ("Database migrations: up to date (")
#   5. cyrodracs_docs build.sh build and check (--strict with --strict or
#      full). The docs check reads the application repos too (photracs,
#      photracs_tests_ui, the demo repos), so they must be there. Then the
#      same for the demo's docs site cyrodracs_demo_docs (DF3).
# Test counts: FAIL 0 and PASS > 0 per suite; SKIP must not exceed the last
# green small gate (never fixed numbers).
#
# Skip rule (impl-speed GS2, tools/gate-lib.sh): the suites framework (+
# schema), flutter, demo, demo-release and demo-ui each have a key over their
# input repos and tools; a green run writes it to cyrodracs/.cache/gate.suites
# (also when another suite is red); an equal key skips the suite (a full
# record counts for fast, not the other way). The other steps always run.
# Every step runs as a lane of the shared job runner tools/gate-lib.sh
# (impl-speed GS1): its result lines go to <run>/results/, its times to
# <run>/timings.tsv (a timing table under the summary), and a failed lane's
# last 15 log lines are printed under it. Stages (GS5): prepare runs, one
# after another, framework (step 1-2), demo-install (the demo's
# tools/ensure-framework.sh, when demo or demo-ui runs; nothing else
# installs the framework afterwards) and, in full when demo-ui runs,
# demo-ui-build (ui-tests/run.sh --build-only: jar, web build, test-compile;
# it writes cyrodracs_demo/target and rewrites, then restores, the demo web
# app's lock, so nothing else may run meanwhile). A FAIL of demo-install or
# demo-ui-build stops the gate (the run stage is listed as not run). The run
# stage starts its lanes side by side, the longest first: demo-ui
# (run.sh --no-build on 8191/8292), demo, then demo-release (after demo),
# flutter, docs, demo-docs, demo-ledger; GATE_JOBS caps them (default in
# full: 2, demo-ui and one other lane; fast: no cap). The summary
# keeps the order of the steps below. One gate at a time: the gate lock
# cyrodracs/.cache/gate.lock (a second gate refuses with exit 2; the full
# gate that runs this one holds it for both).
# Exit 0 = all green, 1 = a check failed, 2 = usage / refused to run.
# Logs: cyrodracs/.cache/gate/<run>/, counts: cyrodracs/.cache/gate.counts.
# Environment: CYRODRACS_WORKSPACE, FLUTTER.
set -uo pipefail

# --- workspace (dev/howtos.md, "Find the workspace from a script or test") --
find_workspace() {
  if [ -n "${CYRODRACS_WORKSPACE:-}" ]; then
    (CDPATH= cd -- "$CYRODRACS_WORKSPACE" && pwd) && return
    echo "gate: CYRODRACS_WORKSPACE=$CYRODRACS_WORKSPACE is not a folder" >&2; return 1
  fi
  local d; d="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
  while [ "$d" != / ]; do
    [ -d "$d/cyrodracs_db" ] && { echo "$d"; return 0; }
    d="$(dirname "$d")"
  done
  echo "gate: workspace not found (no cyrodracs_db/ above this script; set CYRODRACS_WORKSPACE)" >&2; return 1
}
WS="$(find_workspace)" || exit 2
BACKEND="$WS/cyrodracs"
FRONTEND="$WS/cyrodracs_frontend"
DOCS="$WS/cyrodracs_docs"
SCHEMA_DOC="$DOCS/docs/reference/_generated/schema.graphqls"
FLUTTER="${FLUTTER:-$WS/../flutter/bin/flutter}"
[ -x "$FLUTTER" ] || FLUTTER="$(command -v flutter || true)"
CACHE="$BACKEND/.cache"
COUNTS="$CACHE/gate.counts"
DEMO="$WS/cyrodracs_demo"                  # the framework's own application (playground)
DEMOWEB="$WS/cyrodracs_demo_frontend"      # its web app
DEMODOCS="$WS/cyrodracs_demo_docs"         # its docs site
REPOS=(cyrodracs cyrodracs_frontend cyrodracs_docs cyrodracs_demo cyrodracs_demo_frontend cyrodracs_demo_docs)

usage() { sed -n '3,24p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }

MODE="${1:-}"; shift || true
STRICT=0; STRICT_GIVEN=0; NO_SKIP=0; PLAN=0; STAGE=both
case "$MODE" in
  fast|full)
    while [ $# -gt 0 ]; do
      a="$1"; shift
      case "$a" in
        --stage)
          STAGE="${1:-}"; shift || true
          case "$STAGE" in prepare|run|both) ;; *) echo "gate: --stage prepare|run|both, not '$STAGE'" >&2; exit 2 ;; esac ;;
        --strict) STRICT=1; STRICT_GIVEN=1 ;;
        --no-skip) NO_SKIP=1 ;;
        --plan) PLAN=1 ;;
        --serial) export GL_SERIAL=1 ;;
        --fail-fast) export GL_FAIL_FAST=1 ;;
        *) echo "gate: unknown option $a" >&2; usage; exit 2 ;;
      esac
    done
    [ "$MODE" = full ] && STRICT=1 ;;
  start)
    echo "gate: start records are written by the full gate: photracs/tools/gate.sh start <phase>" >&2; exit 2 ;;
  -h|--help|help) usage; exit 0 ;;
  *) usage; exit 2 ;;
esac

mkdir -p "$CACHE"
for r in "${REPOS[@]}"; do
  [ -d "$WS/$r/.git" ] || { echo "gate: repo $WS/$r not found" >&2; exit 2; }
done

# counts file: one line "<suite> <pass> <fail> <skip> <date>" per suite,
# written only by a green run (the lanes note them in <run>/pending.counts)
count_get_skip() { awk -v s="$1" '$1 == s { print $4 }' "$COUNTS" 2>/dev/null; }

# shellcheck source=gate-lib.sh
. "$BACKEND/tools/gate-lib.sh"
SUITES="$CACHE/gate.suites"   # records of the green suites (skip rule)
[ $NO_SKIP = 1 ] && GL_NO_SKIP="--no-skip"
[ $STRICT_GIVEN = 1 ] && GL_NO_SKIP="--strict"
gl_keys_snapshot "$WS" "$FLUTTER"   # stage 0: every key before any lane runs
if [ $PLAN = 1 ]; then
  echo "small framework gate $MODE --plan (runs nothing; always run: demo dump ledger, docs build and check of both sites)"
  for su in framework flutter demo demo-release; do gl_plan_line "$SUITES" $su "$MODE"; done
  if [ "$MODE" = full ]; then gl_plan_line "$SUITES" demo-ui "$MODE"
  else printf 'PLAN  %-4s  %-13s %s\n' "-" demo-ui "full only"; fi
  exit 0
fi
gl_lock "$CACHE/gate.lock" "small framework gate $MODE ($0)"
RUN="$CACHE/gate/$(date +%Y-%m-%dT%H-%M-%S)$([ $STAGE != both ] && echo "-$STAGE")"
mkdir -p "$RUN"
gl_init "$RUN"
# the UI runners' ports (the demo; photracs' shards 1-3 when the full gate
# runs this one): after Ctrl-C the runner looks for listeners left on them
GL_PORTS="8181 8183 8185 8191 8282 8283 8285 8292"
gl_parley_start "$MODE$([ $STRICT_GIVEN = 1 ] && echo ' --strict')"   # PARLEY_CHECKPOINT set: report to parley
PENDING="$RUN/pending.counts"; : > "$PENDING"

judge_counts() {  # name pass fail skip
  local name="$1" p="$2" f="$3" s="$4" last
  last="$(count_get_skip "$name")"
  if [ "$f" != 0 ]; then bad "$name tests: $p passed, $f failed, $s skipped"; return 1; fi
  if [ "$p" -le 0 ] 2>/dev/null; then bad "$name tests: none passed (ran nothing?)"; return 1; fi
  if [ -n "$last" ] && [ "$s" -gt "$last" ]; then
    bad "$name tests: $s skipped, the last green small gate had $last"; return 1
  fi
  ok "$name tests: $p passed, 0 failed, $s skipped"
  echo "$name $p $f $s" >> "$PENDING"
  gl_counts "$name" "$p" "$f" "$s"
}

STAGE_TXT="$([ $STAGE != both ] && echo " ($STAGE stage)")"
echo "small framework gate $MODE$([ $STRICT = 1 ] && echo ' (strict)')$STAGE_TXT  workspace $WS  logs $RUN"

# --- 1. framework verify (+ schema to a scratch file) -----------------------
SCHEMA_TMP="$RUN/schema.graphqls"
step_framework() {
# The repo is a Maven reactor (playground D2a): the reports of every module,
# */target/surefire-reports, are summed.
rm -rf "$BACKEND"/target/surefire-reports "$BACKEND"/*/target/surefire-reports
(cd "$BACKEND" && ./mvnw -q verify "-Dschema.snapshot=$SCHEMA_TMP") > "$RUN/framework-verify.log" 2>&1
rc=$?
read -r p f s <<< "$(python3 - "$BACKEND" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
t = f = s = 0
for x in glob.glob(os.path.join(sys.argv[1], "*", "target", "surefire-reports", "TEST-*.xml")):
    r = ET.parse(x).getroot()
    t += int(r.get("tests", 0)); s += int(r.get("skipped", 0))
    f += int(r.get("failures", 0)) + int(r.get("errors", 0))
print(t - f - s, f, s)
PY
)"
if [ $rc != 0 ] && [ "${f:-0}" = 0 ]; then
  bad "framework verify: maven failed outside the tests (rc $rc, see framework-verify.log)"
else
  judge_counts framework "${p:-0}" "${f:-0}" "${s:-0}"
fi

# --- 2. schema snapshot up to date ------------------------------------------
if [ ! -s "$SCHEMA_TMP" ]; then
  bad "schema: SchemaSnapshotTest wrote nothing (see framework-verify.log)"
elif diff -u "$SCHEMA_DOC" "$SCHEMA_TMP" > "$RUN/schema.diff"; then
  ok "schema: equals docs/reference/_generated/schema.graphqls"
else
  bad "schema: differs from the docs snapshot (run cyrodracs_docs/build.sh schema; see schema.diff)"
fi
}
# --- stage prepare (serial) ------------------------------------------------------
# the demo's framework install and UI build (GS5): nothing in the run stage
# writes cyrodracs/*/target, ~/.m2's framework, cyrodracs_demo/target or the
# demo web app's lock afterwards
step_demo_install() {
  (cd "$DEMO" && tools/ensure-framework.sh) > "$RUN/demo-install.log" 2>&1 \
    || bad "demo: tools/ensure-framework.sh failed in the prepare stage (see demo-install.log)"
}
step_demo_ui_build() {
  FLUTTER="$FLUTTER" CYRODRACS_WORKSPACE="$WS" "$DEMO/ui-tests/run.sh" --build-only > "$RUN/demo-ui-build.log" 2>&1 \
    || bad "demo UI tests: run.sh --build-only failed in the prepare stage (see demo-ui-build.log)"
}
if [ $STAGE != run ]; then
  GL_PARALLEL=0
  gl_suite "$SUITES" framework "$MODE" "framework tests and schema" framework "$RUN/framework-verify.log" step_framework
  gl_decide "$SUITES" demo "$MODE"; demo_do="$GL_DO"; demo_ui_do=SKIP
  if [ "$MODE" = full ]; then gl_decide "$SUITES" demo-ui "$MODE"; demo_ui_do="$GL_DO"; fi
  [ "$demo_do" = RUN ] || [ "$demo_ui_do" = RUN ] && job demo-install "$RUN/demo-install.log" step_demo_install
  [ "$demo_ui_do" = RUN ] && job demo-ui-build "$RUN/demo-ui-build.log" step_demo_ui_build
  wait_jobs
  if cat "$RUN/results/demo-install.txt" "$RUN/results/demo-ui-build.txt" 2>/dev/null | grep -q '^FAIL  '; then
    echo "prepare: red, the run stage does not start"
    GL_STOP=1; GL_STOP_WHY="the prepare stage is red"
  fi
fi

# --- stage run (parallel lanes) ---------------------------------------------------
if [ $STAGE != prepare ]; then
[ "${GL_SERIAL:-0}" = 1 ] || GL_PARALLEL=1
# full: demo-ui and one other lane at a time unless GATE_JOBS says otherwise
# (the others still end long before demo-ui; less load beside the full
# gate's UI shards)
[ "$MODE" = full ] && GATE_JOBS="${GATE_JOBS:-2}"

# --- 3. flutter test (library) ----------------------------------------------
# (the old key file gate.frontend.key is now the suite record of flutter)
step_flutter() {
  if [ -z "$FLUTTER" ]; then
    bad "flutter tests: flutter not found (set FLUTTER)"
  else
    (cd "$FRONTEND" && "$FLUTTER" test --reporter expanded) > "$RUN/flutter-tests.log" 2>&1
    rc=$?
    last="$(grep -oE '\+[0-9]+( ~[0-9]+)?( -[0-9]+)?: ' "$RUN/flutter-tests.log" | tail -1)"
    p="$(echo "$last" | grep -oE '\+[0-9]+' | tr -d +)"
    s="$(echo "$last" | grep -oE '~[0-9]+' | tr -d '~')"
    f="$(echo "$last" | grep -oE ' -[0-9]+' | tr -d ' -')"
    if [ $rc != 0 ] && [ -z "$f" ]; then
      bad "flutter tests: failed (rc $rc, see flutter-tests.log)"
    else
      judge_counts flutter "${p:-0}" "${f:-0}" "${s:-0}"
    fi
  fi
}
gl_suite "$SUITES" flutter "$MODE" "flutter tests" flutter "$RUN/flutter-tests.log" step_flutter

# --- 4. the demo: framework Spring tests on the framework's own app + release check --
step_demo() {
if (cd "$DEMO" && tools/ensure-framework.sh) > "$RUN/demo-ensure-framework.log" 2>&1 \
   && grep -q -- '-Dcyrodracs.groupId=sciens' "$DEMO/.mvn/maven.config" 2>/dev/null; then
  ok "demo: framework installed for the demo, private switch on ($(tr '\n' ' ' < "$DEMO/.mvn/maven.config" | sed 's/ $//'))"
  rm -rf "$DEMO/target/surefire-reports"
  (cd "$DEMO" && ./mvnw -q test) > "$RUN/demo-tests.log" 2>&1
  rc=$?
  read -r p f s <<< "$(python3 - "$DEMO/target/surefire-reports" <<'PY'
import glob, os, sys, xml.etree.ElementTree as ET
t = f = s = 0
for x in glob.glob(os.path.join(sys.argv[1], "TEST-*.xml")):
    r = ET.parse(x).getroot()
    t += int(r.get("tests", 0)); s += int(r.get("skipped", 0))
    f += int(r.get("failures", 0)) + int(r.get("errors", 0))
print(t - f - s, f, s)
PY
)"
  if [ $rc != 0 ] && [ "${f:-0}" = 0 ]; then
    bad "demo tests: maven failed outside the tests (rc $rc, see demo-tests.log)"
  else
    judge_counts demo "${p:-0}" "${f:-0}" "${s:-0}"
  fi
else
  bad "demo: tools/ensure-framework.sh failed or wrote no private switch (see demo-ensure-framework.log)"
fi
}
gl_suite "$SUITES" demo "$MODE" "demo tests" demo "$RUN/demo-tests.log" step_demo
# The demo's dump against the framework's V scripts (playground model v5 5.6,
# DF3): db/demo.sql's ledger lacks a V script of the framework = a re-dump is
# due (db/demo-db.sh build <db>, then dump <db>). Builds still work (build
# applies the newer V scripts), so a note, red only with an explicit --strict.
VDIR="$BACKEND/framework/src/main/resources/db/migrations"
DEMO_DUMP="$DEMO/db/demo.sql"
step_demo_ledger() {
if [ ! -d "$VDIR" ] || [ ! -f "$DEMO_DUMP" ]; then
  bad "demo dump ledger: $VDIR or $DEMO_DUMP missing"
else
  vfiles="$(ls -1 "$VDIR" | grep -oE '^V[0-9]{4}' | sort -u)"
  vdump="$(grep -oE "^INSERT INTO db_migration VALUES\('V[0-9]{4}'" "$DEMO_DUMP" | grep -oE 'V[0-9]{4}' | sort -u)"
  lag="$(comm -23 <(echo "$vfiles") <(echo "$vdump") | tr '\n' ' ' | sed 's/ $//')"
  if [ -z "$vfiles" ]; then
    bad "demo dump ledger: no V script found in $VDIR"
  elif [ -z "$lag" ]; then
    ok "demo dump ledger: holds all $(echo "$vfiles" | wc -l) framework V scripts"
  elif [ $STRICT_GIVEN = 1 ]; then
    bad "demo dump ledger lags behind the framework: $lag missing (re-dump: db/demo-db.sh build <db>, then dump <db>)"
  else
    note "demo dump ledger lags behind the framework: $lag missing; a re-dump is due (db/demo-db.sh build <db>, then dump <db>); red with --strict"
  fi
fi
}
job demo-ledger - step_demo_ledger
# The demo's release check: the shared tools/app-release-check.sh (offline,
# never JitPack); its PASS/FAIL/SKIP lines become this gate's.
step_demo_release() {
release_args=(--logs "$RUN/demo-release" --keys "$CACHE")
# its builds by their own keys, except with --strict / --no-skip (GS2)
[ -z "$GL_NO_SKIP" ] && release_args+=(--fast)
[ $STRICT_GIVEN = 1 ] && release_args+=(--strict)
FLUTTER="$FLUTTER" CYRODRACS_WORKSPACE="$WS" "$BACKEND/tools/app-release-check.sh" "$DEMO" "$DEMOWEB" "$DEMO/ui-tests" \
  "${release_args[@]}" > "$RUN/demo-release-check.log" 2>&1; rc=$?
while IFS= read -r l; do
  case "$l" in
    "PASS  "*) ok "demo ${l#PASS  }" ;;
    "FAIL  "*) bad "demo ${l#FAIL  }" ;;
    "SKIP  "*) note "demo ${l#SKIP  }" ;;
  esac
done < "$RUN/demo-release-check.log"
if [ $rc != 0 ] && ! grep -q '^FAIL  ' "$RUN/demo-release-check.log"; then
  bad "demo release check: tools/app-release-check.sh failed (rc $rc, see demo-release-check.log)"
fi
}
gl_suite "$SUITES" demo-release "$MODE" "demo release check" demo-release "$RUN/demo-release-check.log" step_demo_release

# --- 4u. full: the demo's browser tests ---------------------------------------
step_demo_ui() {
  UIMARK="$RUN/demo-ui-tests.start"; : > "$UIMARK"
  # built in the prepare stage (GS5): test only
  FLUTTER="$FLUTTER" CYRODRACS_WORKSPACE="$WS" "$DEMO/ui-tests/run.sh" --no-build > "$RUN/demo-ui-tests.log" 2>&1; rc=$?
  line="$(grep -E '^PASS [0-9]+  FAIL [0-9]+  SKIP [0-9]+' "$RUN/demo-ui-tests.log" | tail -1)"
  read -r _ p _ f _ s _ <<< "$line"
  if [ -z "$line" ]; then
    bad "demo UI tests: no summary (rc $rc, see demo-ui-tests.log)"
  elif [ $rc != 0 ] && [ "$f" = 0 ]; then
    bad "demo UI tests: run.sh failed (rc $rc, see demo-ui-tests.log)"
  else
    judge_counts demo-ui "$p" "$f" "$s"
  fi
  # the run's folder from its "artifacts:" line (GS3), else the newest
  art="$(sed -n 's/^artifacts: \(.*\)  reports: .*/\1/p' "$RUN/demo-ui-tests.log" | tail -1)"
  [ -n "$art" ] || art="$(ls -1d "$DEMO"/ui-tests/artifacts/*/ 2>/dev/null | sort | tail -1)"
  art="${art%/}/"
  log="${art}backend.log"
  if [ -z "$art" ] || [ ! -f "$log" ] || [ ! "$log" -nt "$UIMARK" ]; then
    bad "demo UI backend.log: none from this run"
  elif grep -q 'lags behind' "$log"; then
    bad "demo UI backend.log: 'lags behind' ($log)"
  elif grep -q 'Database migrations: up to date (' "$log"; then
    ok "demo UI backend.log: $(grep -o 'Database migrations: up to date ([^)]*)' "$log" | head -1)"
  else
    bad "demo UI backend.log: no 'Database migrations: up to date (' line ($log)"
  fi
}
[ "$MODE" = full ] && gl_suite "$SUITES" demo-ui "$MODE" "demo UI tests" demo-ui "$RUN/demo-ui-tests.log" step_demo_ui

# --- 5. docs -------------------------------------------------------------------
step_docs() {
(cd "$DOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh build) > "$RUN/docs-build.log" 2>&1 \
  && ok "docs build" || bad "docs build (see docs-build.log)"
if [ $STRICT = 1 ]; then
  (cd "$DOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh check --strict) > "$RUN/docs-check.log" 2>&1; rc=$?
else
  (cd "$DOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh check) > "$RUN/docs-check.log" 2>&1; rc=$?
fi
summary="$(grep -E '^(check|drift): (OK|FAILED)' "$RUN/docs-check.log" | tr '\n' ' ')"
stale="$(grep -c '^  STALE' "$RUN/docs-check.log")"
[ $rc = 0 ] && ok "docs check$([ $STRICT = 1 ] && echo ' --strict'): $summary" \
            || bad "docs check$([ $STRICT = 1 ] && echo ' --strict'): $summary (see docs-check.log)"
[ $rc = 0 ] && [ "$stale" != 0 ] && echo "      note: $stale STALE page(s); fine during the work, red with --strict"
}
job docs "$RUN/docs-check.log" step_docs
# the demo's docs site (DF3): build and check, like the framework docs
step_demo_docs() {
(cd "$DEMODOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh build) > "$RUN/demo-docs-build.log" 2>&1 \
  && ok "demo docs build" || bad "demo docs build (see demo-docs-build.log)"
if [ $STRICT = 1 ]; then
  (cd "$DEMODOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh check --strict) > "$RUN/demo-docs-check.log" 2>&1; rc=$?
else
  (cd "$DEMODOCS" && CYRODRACS_WORKSPACE="$WS" ./build.sh check) > "$RUN/demo-docs-check.log" 2>&1; rc=$?
fi
summary="$(grep -E '^(check|drift): (OK|FAILED)' "$RUN/demo-docs-check.log" | tr '\n' ' ')"
stale="$(grep -c '^  STALE' "$RUN/demo-docs-check.log")"
[ $rc = 0 ] && ok "demo docs check$([ $STRICT = 1 ] && echo ' --strict'): $summary" \
            || bad "demo docs check$([ $STRICT = 1 ] && echo ' --strict'): $summary (see demo-docs-check.log)"
[ $rc = 0 ] && [ "$stale" != 0 ] && echo "      note: $stale STALE demo docs page(s); fine during the work, red with --strict"
}
job demo-docs "$RUN/demo-docs-check.log" step_demo_docs
gl_after demo-release demo
gl_first demo-ui demo demo-release flutter docs demo-docs demo-ledger
fi
wait_jobs

# --- summary ------------------------------------------------------------------
echo
echo "small framework gate $MODE$STAGE_TXT summary  ($(date '+%Y-%m-%d %H:%M'))"
for r in "${REPOS[@]}"; do
  printf '  %-20s %s%s\n' "$r" "$(git -C "$WS/$r" rev-parse --short HEAD)" \
    "$([ -n "$(git -C "$WS/$r" status --porcelain)" ] && echo ' +changes')"
done
gl_results | sed 's/^/  /'
gl_timings
if ! gl_failed; then
  while read -r c; do
    set -- $c
    { grep -v "^$1 " "$COUNTS" 2>/dev/null; echo "$1 $2 $3 $4 $(date '+%Y-%m-%d %H:%M')"; } > "$COUNTS.tmp"
    mv "$COUNTS.tmp" "$COUNTS"
  done < "$PENDING"
  echo "small framework gate $MODE$STAGE_TXT: GREEN (the full gate is photracs/tools/gate.sh)"
  exit 0
fi
gl_fail_report
echo "small framework gate $MODE$STAGE_TXT: RED (logs: $RUN)"
exit 1
