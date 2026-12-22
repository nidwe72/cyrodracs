#!/usr/bin/env bash
# side: framework
# The small framework gate (decision R5-Q5, repo split phase E3; guide:
# cyrodracs_docs dev/testing.md, "The gate"). It checks what the framework
# repos hold on their own. The full gate, with the application's tests,
# the databases and the UI tests, is photracs/tools/gate.sh; run that one at
# the end of a piece of work. No check may pass silently: a missing folder,
# a suite that ran nothing or a skipped test more than last time is red.
#
#   tools/gate.sh fast [--strict]   during the work (about 1 min)
#   tools/gate.sh full [--strict]   flutter test always, docs check strict
#
#   1. ./mvnw verify in cyrodracs, a Maven reactor (the unit tests of every
#      module, summed over */target/surefire-reports, and the library jar;
#      the run also writes the GraphQL schema to a scratch file)
#   2. schema from step 1 equals cyrodracs_docs
#      docs/reference/_generated/schema.graphqls
#   3. flutter test in cyrodracs_frontend, when the library changed since
#      the last green small gate (full: always)
#   4. the demo (cyrodracs_demo, the framework's own application; playground
#      model v5 4.6): cyrodracs_demo/tools/ensure-framework.sh (installs the
#      framework when stale; the private switch must exist afterwards, else
#      the demo would test the release), ./mvnw test in cyrodracs_demo, and a
#      light release check: the switch .mvn/maven.config not tracked; in
#      cyrodracs_demo_frontend pubspec_overrides.yaml not tracked, pubspec.lock
#      tracked, without a path source and naming the library tag (ref and
#      tag commit); the same framework version in the demo's pom.xml and its
#      web app's pubspec.yaml (VN); the demo's working tree WITHOUT the switch
#      packaged offline (scratch Maven repo, ~/.m2 only read as
#      maven.repo.local.tail; never JitPack), its boot jar holding
#      cyrodracs-vX.Y.Z.jar
#   5. cyrodracs_docs build.sh build and check (--strict with --strict or
#      full). The docs check reads the application repos too (photracs,
#      photracs_tests_ui, the demo repos), so they must be there.
# Test counts: FAIL 0 and PASS > 0 per suite; SKIP must not exceed the last
# green small gate (never fixed numbers).
#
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
FRONT_KEY="$CACHE/gate.frontend.key"
DEMO="$WS/cyrodracs_demo"                  # the framework's own application (playground)
DEMOWEB="$WS/cyrodracs_demo_frontend"      # its web app
REPOS=(cyrodracs cyrodracs_frontend cyrodracs_docs cyrodracs_demo cyrodracs_demo_frontend)

usage() { sed -n '3,11p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }

MODE="${1:-}"; shift || true
STRICT=0
case "$MODE" in
  fast|full)
    for a in "$@"; do
      case "$a" in --strict) STRICT=1 ;; *) echo "gate: unknown option $a" >&2; usage; exit 2 ;; esac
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

# Same key as photracs_tests_ui/run.sh: HEAD + uncommitted diff + untracked files.
code_key() {
  { git -C "$1" rev-parse HEAD
    git -C "$1" diff HEAD
    git -C "$1" ls-files --others --exclude-standard -z | (cd "$1" && xargs -0 -r sha256sum)
  } | sha256sum | cut -c1-16
}

# counts file: one line "<suite> <pass> <fail> <skip> <date>" per suite,
# written only by a green run
count_get_skip() { awk -v s="$1" '$1 == s { print $4 }' "$COUNTS" 2>/dev/null; }
PENDING_COUNTS=()

RUN="$CACHE/gate/$(date +%Y-%m-%dT%H-%M-%S)"
mkdir -p "$RUN"
RESULTS=()
FAILED=0
ok()   { RESULTS+=("PASS  $1"); echo "PASS  $1"; }
bad()  { RESULTS+=("FAIL  $1"); echo "FAIL  $1"; FAILED=1; }
note() { RESULTS+=("SKIP  $1"); echo "SKIP  $1"; }

judge_counts() {  # name pass fail skip
  local name="$1" p="$2" f="$3" s="$4" last
  last="$(count_get_skip "$name")"
  if [ "$f" != 0 ]; then bad "$name tests: $p passed, $f failed, $s skipped"; return 1; fi
  if [ "$p" -le 0 ] 2>/dev/null; then bad "$name tests: none passed (ran nothing?)"; return 1; fi
  if [ -n "$last" ] && [ "$s" -gt "$last" ]; then
    bad "$name tests: $s skipped, the last green small gate had $last"; return 1
  fi
  ok "$name tests: $p passed, 0 failed, $s skipped"
  PENDING_COUNTS+=("$name $p $f $s")
}

echo "small framework gate $MODE$([ $STRICT = 1 ] && echo ' (strict)')  workspace $WS  logs $RUN"

# --- 1. framework verify (+ schema to a scratch file) -----------------------
SCHEMA_TMP="$RUN/schema.graphqls"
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

# --- 3. flutter test (library) ----------------------------------------------
fkey="$(code_key "$FRONTEND")"
FLUTTER_RAN=0
if [ "$MODE" = full ] || [ "$(cat "$FRONT_KEY" 2>/dev/null)" != "$fkey" ]; then
  FLUTTER_RAN=1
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
else
  note "flutter tests: library unchanged since the last green small gate (key $fkey; full always runs them)"
fi

# --- 4. the demo: framework Spring tests on the framework's own app + light release check --
# (D2c replaces the light release check by the shared app-release-check.sh.)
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
# The light release check (playground model v5, D1 step 3): offline, never JitPack.
demo_facts() {  # pom pubspec lock -> "pomgroup pomversion ref lockSource lockRef lockResolvedRef"
  python3 - "$@" <<'PY'
import re, sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
pr = ET.parse(sys.argv[1]).getroot().find("m:properties", ns)
g = (pr.findtext("m:cyrodracs.groupId", "-", ns) or "-").strip()
v = (pr.findtext("m:cyrodracs.version", "-", ns) or "-").strip()
m = re.search(r"^  cyrodracs_frontend:\n    git:\n      url: \S+\n      ref: (\S+)", open(sys.argv[2]).read(), re.M)
ref = m.group(1) if m else "-"
m = re.search(r"^  cyrodracs_frontend:\n((?:    .*\n)*)", open(sys.argv[3]).read(), re.M)
blk = m.group(1) if m else ""
def val(k):
    mm = re.search(rf"^ +{k}: \"?([^\"\n]+)\"?$", blk, re.M)
    return mm.group(1) if mm else "-"
print(g, v, ref, val("source"), val("ref"), val("resolved-ref"))
PY
}
[ -z "$(git -C "$DEMO" ls-files -- .mvn/maven.config)" ] \
  && ok "demo: the private switch .mvn/maven.config is not tracked in cyrodracs_demo" \
  || bad "demo: .mvn/maven.config is tracked in cyrodracs_demo (the private switch must stay ignored)"
[ -z "$(git -C "$DEMOWEB" ls-files -- pubspec_overrides.yaml)" ] \
  && ok "demo: pubspec_overrides.yaml not tracked in cyrodracs_demo_frontend" \
  || bad "demo: pubspec_overrides.yaml tracked in cyrodracs_demo_frontend (must stay ignored)"
if [ -z "$(git -C "$DEMOWEB" ls-files -- pubspec.lock)" ]; then
  bad "demo: pubspec.lock not tracked in cyrodracs_demo_frontend (decision DP = A: the app's lock is committed)"
else
  read -r dgroup dver dref lsrc lref lres <<< "$(demo_facts "$DEMO/pom.xml" "$DEMOWEB/pubspec.yaml" "$DEMOWEB/pubspec.lock" 2>/dev/null)"
  if [ "$dver" = "$dref" ] && [[ "$dver" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    ok "demo: the demo names framework $dver on both sides (pom.xml and cyrodracs_demo_frontend/pubspec.yaml)"
  else
    bad "demo: the demo names framework '$dver' in pom.xml but library '$dref' in cyrodracs_demo_frontend/pubspec.yaml (decision VN: one framework version, a tag vX.Y.Z)"
  fi
  dtagsha="$(git -C "$FRONTEND" rev-parse -q --verify "refs/tags/$dref^{commit}" 2>/dev/null)"
  if [ "$lsrc" = path ]; then
    bad "demo: cyrodracs_demo_frontend/pubspec.lock is an override build's lock (path source); run cyrodracs_demo_frontend/tools/prepare-build.sh --restore"
  elif [ "$lsrc" = git ] && [ "$lref" = "$dref" ] && [ -n "$dtagsha" ] && [ "$lres" = "$dtagsha" ]; then
    ok "demo: web app lock names cyrodracs_frontend $dref (${dtagsha:0:7})"
  else
    bad "demo: web app lock names cyrodracs_frontend '$lsrc $lref ${lres:0:7}', expected git $dref ${dtagsha:0:7} (regenerate it: cyrodracs_demo_frontend/tools/update-lock.sh)"
  fi
  DREL="$RUN/demo-release"; DLOG="$RUN/demo-release.log"
  mkdir -p "$DREL/m2" "$DREL/app"
  demosha="$(git -C "$DEMO" rev-parse --short HEAD)"
  [ -n "$(git -C "$DEMO" status --porcelain)" ] && demosha="$demosha+changes"
  echo "demo release check: cyrodracs_demo $demosha without the switch on $dgroup:cyrodracs:$dver, offline, scratch repo $DREL/m2 (~/.m2 read as tail)" > "$DLOG"
  (cd "$DEMO" && git ls-files -co --exclude-standard -z \
    | xargs -0 -r sh -c 'for f; do [ -e "$f" ] && cp --parents -- "$f" "$0"; done' "$DREL/app")
  if [ ! -e "$DREL/app/.mvn/maven.config" ] \
     && (cd "$DREL/app" && ./mvnw -o -B -q "-Dmaven.repo.local=$DREL/m2" \
           "-Dmaven.repo.local.tail=$HOME/.m2/repository" package -DskipTests) >> "$DLOG" 2>&1 \
     && unzip -l "$(ls "$DREL"/app/target/cyrodracs-demo-*.jar | grep -v plain | head -1)" \
        "BOOT-INF/lib/cyrodracs-$dver.jar" >> "$DLOG" 2>&1; then
    ok "demo release check: cyrodracs_demo $demosha packages without the switch on $dgroup:cyrodracs:$dver (offline, scratch Maven repo; main and test code, boot jar)"
  else
    bad "demo release check: cyrodracs_demo $demosha does not package without the switch on $dgroup:cyrodracs:$dver (see demo-release.log)"
  fi
fi

# --- 5. docs -------------------------------------------------------------------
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

# --- summary ------------------------------------------------------------------
echo
echo "small framework gate $MODE summary  ($(date '+%Y-%m-%d %H:%M'))"
for r in "${REPOS[@]}"; do
  printf '  %-20s %s%s\n' "$r" "$(git -C "$WS/$r" rev-parse --short HEAD)" \
    "$([ -n "$(git -C "$WS/$r" status --porcelain)" ] && echo ' +changes')"
done
printf '  %s\n' "${RESULTS[@]}"
if [ $FAILED = 0 ]; then
  [ $FLUTTER_RAN = 1 ] && echo "$fkey" > "$FRONT_KEY"
  for c in "${PENDING_COUNTS[@]}"; do
    set -- $c
    { grep -v "^$1 " "$COUNTS" 2>/dev/null; echo "$1 $2 $3 $4 $(date '+%Y-%m-%d %H:%M')"; } > "$COUNTS.tmp"
    mv "$COUNTS.tmp" "$COUNTS"
  done
  echo "small framework gate $MODE: GREEN (the full gate is photracs/tools/gate.sh)"
  exit 0
fi
echo "small framework gate $MODE: RED (logs: $RUN)"
exit 1
