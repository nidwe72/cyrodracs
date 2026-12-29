#!/usr/bin/env bash
# side: framework
# The release check of an application of the framework (playground model v5
# 4.6, review5 S1/S2, phase D2c; guide: cyrodracs_docs dev/testing.md,
# "The release check"). One check for every app: photracs' full gate
# (photracs/tools/gate.sh, step 3r) runs it for photracs, the framework gate
# (tools/gate.sh, step 4) for the demo. It checks that the app's committed
# state builds on a released framework version without the private switches,
# and that both sides of the app name the same one (decision VN). Offline:
# never JitPack, never GitHub; a tag that is not pushed yet counts.
#
#   tools/app-release-check.sh <app backend> <app frontend> [<app ui tests>] [options]
#     <app ui tests>  optional: the app's UI-test Maven project on the
#                   framework's testkit (checks U1-U3): a repo of its own
#                   (photracs_tests_ui) or a folder of the backend repo
#                   (cyrodracs_demo/ui-tests, playground D9a)
#     --strict      framework or library ahead of its tag is a failure
#                   (else a note); only an explicit --strict of the caller
#     --logs DIR    logs and scratch folders (default: a new temp folder)
#     --keys DIR    after a green build, write its key into DIR
#     --fast        skip a build whose key in --keys is unchanged
#
# Two shapes of the framework (decided by the tag's root pom.xml):
#   single jar (up to v0.1.0): JitPack serves com.github.nidwe72:cyrodracs:vX.Y.Z
#   reactor (from v0.2.0; packaging pom with <modules>): JitPack serves every
#     module as com.github.nidwe72.cyrodracs:<artifactId>:vX.Y.Z
#
# Frontend (the app's web app on the library cyrodracs_frontend):
#   F1 pubspec_overrides.yaml not tracked; pubspec.lock tracked (DP = A), the
#      working tree's lock not an override build's lock (path source)
#   F2 the ref is a library tag vX.Y.Z whose pubspec.yaml has version X.Y.Z
#   F3 the committed lock names cyrodracs_frontend from git with the
#      pubspec's URL, the ref and the tag's commit; its shared package
#      versions equal the tag's lock
#   F4 build: the app's working tree on the tag through file:// with its
#      committed lock (--enforce-lockfile), own pub cache, offline: pub get,
#      analyze, test; package versions equal the tag's lock
#   F4b only when F4 fails, the library's committed HEAD differs from the tag
#      and not --strict: the same build on that HEAD (path override); green
#      there is a note "uses unreleased library code" (P142 A), else a failure
#   F5 library lib/, pubspec.yaml, pubspec.lock ahead of the tag: a note,
#      red with --strict
# Backend (the app's Maven project on the framework jar):
#   B1 the private switch .mvn/maven.config is not tracked
#   B2 pom.xml names a release: cyrodracs.groupId as the tag's shape wants,
#      cyrodracs.version vX.Y.Z, the same version as the frontend's ref (VN)
#   B3 the framework tag vX.Y.Z exists with root pom version X.Y.Z and (in a
#      reactor) every module's <parent><version> X.Y.Z; before the tag is
#      created the working tree must carry X.Y.Z and stands in for it (a note)
#   B4 framework ahead of the tag (working tree, untracked files too):
#      src/main, pom.xml, jitpack.yml and, for every module of the tag or the
#      working tree, <module>/src/main and <module>/pom.xml: a note, red with
#      --strict (review5 S2)
#   B5 build: the framework from the tag (git archive) rewritten to the
#      release coordinates and installed offline into a scratch Maven repo
#      (~/.m2 only read as maven.repo.local.tail); then the app's working
#      tree WITHOUT the switch packaged offline there (main and test code
#      compile); its boot jar holds cyrodracs-vX.Y.Z.jar
# UI tests (only with the third argument; the testkit is a framework module
# from 0.3.0, phase D8b):
#   U1 its private switch .mvn/maven.config is not tracked
#   U2 its pom.xml names the same cyrodracs.groupId and cyrodracs.version as
#      the backend's (three places name one framework version)
#   U3 build: its working tree WITHOUT the switch compiled offline (mvn
#      test-compile with the framework's Maven wrapper) in the scratch Maven
#      repo of B5, so on the testkit
#      installed from the tag under the release coordinates
# Not here: whether a pushed app's tag is on GitHub or JitPack (network);
# photracs' gate checks that itself.
#
# Output: one line per check, "PASS  ", "FAIL  " or "SKIP  " (a note) and the
# text; the gates take these lines over. Exit 0 = no FAIL, 1 = a check
# failed, 2 = usage. Environment: CYRODRACS_WORKSPACE, FLUTTER.
set -uo pipefail

usage() { sed -n '12,22p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }

# --- workspace (dev/howtos.md, "Find the workspace from a script or test") --
find_workspace() {
  if [ -n "${CYRODRACS_WORKSPACE:-}" ]; then
    (CDPATH= cd -- "$CYRODRACS_WORKSPACE" && pwd) && return
    echo "app-release-check: CYRODRACS_WORKSPACE=$CYRODRACS_WORKSPACE is not a folder" >&2; return 1
  fi
  local d; d="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
  while [ "$d" != / ]; do
    [ -d "$d/cyrodracs_db" ] && { echo "$d"; return 0; }
    d="$(dirname "$d")"
  done
  echo "app-release-check: workspace not found (no cyrodracs_db/ above this script; set CYRODRACS_WORKSPACE)" >&2; return 1
}

APPB=""; APPF=""; APPU=""; STRICT=0; LOGS=""; KEYS=""; FAST=0
while [ $# -gt 0 ]; do
  case "$1" in
    --strict) STRICT=1 ;;
    --fast) FAST=1 ;;
    --logs) LOGS="${2:-}"; shift ;;
    --keys) KEYS="${2:-}"; shift ;;
    -h|--help) usage; exit 0 ;;
    -*) echo "app-release-check: unknown option $1" >&2; usage; exit 2 ;;
    *) if [ -z "$APPB" ]; then APPB="$1"; elif [ -z "$APPF" ]; then APPF="$1"
       elif [ -z "$APPU" ]; then APPU="$1"
       else echo "app-release-check: too many arguments" >&2; usage; exit 2; fi ;;
  esac
  shift
done
[ -n "$APPB" ] && [ -n "$APPF" ] || { usage; exit 2; }
[ $FAST = 1 ] && [ -z "$KEYS" ] && { echo "app-release-check: --fast needs --keys" >&2; exit 2; }
WS="$(find_workspace)" || exit 2
FW="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"   # the framework (this repo)
LIB="$WS/cyrodracs_frontend"                                          # the frontend library
APPB="$(CDPATH= cd -- "$APPB" 2>/dev/null && pwd)" || { echo "app-release-check: app backend folder not found" >&2; exit 2; }
APPF="$(CDPATH= cd -- "$APPF" 2>/dev/null && pwd)" || { echo "app-release-check: app frontend folder not found" >&2; exit 2; }
if [ -n "$APPU" ]; then
  APPU="$(CDPATH= cd -- "$APPU" 2>/dev/null && pwd)" || { echo "app-release-check: app ui tests folder not found" >&2; exit 2; }
fi
for r in "$FW" "$LIB" "$APPB" "$APPF"; do
  [ -d "$r/.git" ] || { echo "app-release-check: repo $r not found" >&2; exit 2; }
done
# the UI tests: a repo, or a folder inside the backend repo
if [ -n "$APPU" ] && [ ! -d "$APPU/.git" ] \
   && [ "$(git -C "$APPU" rev-parse --show-toplevel 2>/dev/null)" != "$APPB" ]; then
  echo "app-release-check: app ui tests $APPU are neither a repo nor a folder of $APPB" >&2; exit 2
fi
[ -n "$LOGS" ] || LOGS="$(mktemp -d)"
mkdir -p "$LOGS"; [ -n "$KEYS" ] && mkdir -p "$KEYS"
FLUTTER="${FLUTTER:-$WS/../flutter/bin/flutter}"
[ -x "$FLUTTER" ] || FLUTTER="$(command -v flutter || true)"
NB="$(basename "$APPB")"; NF="$(basename "$APPF")"; NU="${APPU:+$(basename "$APPU")}"
[ -n "$APPU" ] && [ ! -d "$APPU/.git" ] && NU="$NB/${APPU#"$APPB"/}"   # a folder of the backend repo
RELEASE_USER="com.github.nidwe72"   # JitPack's group for github.com/nidwe72
FAILED=0
ok()   { echo "PASS  $1"; }
bad()  { echo "FAIL  $1"; FAILED=1; }
note() { echo "SKIP  $1"; }
ahead() {  # message: a note, a failure with --strict
  if [ $STRICT = 1 ]; then bad "$1; release a new version (dev/howtos.md)"; else note "$1; red with --strict"; fi
}

# Same key as photracs_tests_ui/run.sh: HEAD + uncommitted diff + untracked files.
code_key() {
  { git -C "$1" rev-parse HEAD
    git -C "$1" diff HEAD
    git -C "$1" ls-files --others --exclude-standard -z | (cd "$1" && xargs -0 -r sha256sum)
  } | sha256sum | cut -c1-16
}
key_due() {  # name key -> 0 when the build must run
  [ $FAST = 0 ] || [ "$(cat "$KEYS/release-$1.key" 2>/dev/null)" != "$2" ]
}
key_done() { [ -n "$KEYS" ] && echo "$2" > "$KEYS/release-$1.key"; return 0; }
copy_tree() {  # repo target: tracked and untracked (not ignored) files of the working tree
  (cd "$1" && git ls-files -co --exclude-standard -z \
    | xargs -0 -r sh -c 'for f; do [ -e "$f" ] && cp --parents -- "$f" "$0"; done' "$2")
}
sha_of() { local s; s="$(git -C "$1" rev-parse --short HEAD)"
  [ -n "$(git -C "$1" status --porcelain)" ] && s="$s+changes"; echo "$s"; }

# pubspec helper: "ref <pubspec>", "url <pubspec>" (of the cyrodracs_frontend
# git dependency), "version <pubspec>", "rewrite <pubspec> <url>" (git URL),
# "lockcmp <tag lock> <app lock>" (shared package versions),
# "lockdep <lock>" (source url ref resolved-ref of cyrodracs_frontend),
# "lockurl <lock> <url>" (rewrite the git URL of cyrodracs_frontend)
pub_py() {
  python3 - "$@" <<'PY'
import sys, yaml
cmd, path = sys.argv[1], sys.argv[2]
data = yaml.safe_load(open(path)) if cmd not in ("lockcmp", "lockurl") else None
def dep():
    d = (data.get("dependencies") or {}).get("cyrodracs_frontend")
    if not isinstance(d, dict) or not isinstance(d.get("git"), dict):
        sys.exit("no git dependency cyrodracs_frontend")
    return d["git"]
if cmd == "ref": print(dep().get("ref", ""))
elif cmd == "url": print(dep().get("url", ""))
elif cmd == "version": print(data.get("version", ""))
elif cmd == "rewrite":
    old = dep()["url"]; text = open(path).read()
    if text.count(f"url: {old}") != 1: sys.exit(f"url line '{old}' not found once")
    open(path, "w").write(text.replace(f"url: {old}", f"url: {sys.argv[3]}"))
elif cmd == "lockcmp":
    tag = yaml.safe_load(open(path))["packages"]; app = yaml.safe_load(open(sys.argv[3]))["packages"]
    shared = sorted(set(tag) & set(app))
    diff = [f"{k} {tag[k]['version']}->{app[k]['version']}" for k in shared
            if tag[k]["version"] != app[k]["version"]]
    print(f"{len(shared)} shared, {len(diff)} differ" + (": " + ", ".join(diff[:5]) if diff else ""))
    sys.exit(1 if diff or not shared else 0)
elif cmd == "lockdep":
    p = (data.get("packages") or {}).get("cyrodracs_frontend") or {}
    d = p.get("description") if isinstance(p.get("description"), dict) else {}
    print(p.get("source", "none"), d.get("url", "-"), d.get("ref", "-"), d.get("resolved-ref", "-"))
elif cmd == "lockurl":
    p = yaml.safe_load(open(path))["packages"]["cyrodracs_frontend"]
    old = p["description"]["url"]; text = open(path).read()
    if text.count(f'url: "{old}"') != 1: sys.exit(f"url line '{old}' not found once in the lock")
    open(path, "w").write(text.replace(f'url: "{old}"', f'url: "{sys.argv[3]}"'))
PY
}
# pom helper: "cyro <pom>" -> "groupId version" of the cyrodracs properties;
# "ver <pom>" -> project version; "art <pom>" -> artifactId;
# "modules <pom>" -> the modules, one per line (none: single jar);
# "parentver <pom>" -> the <parent><version>
pom_py() {
  python3 - "$@" <<'PY'
import sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
r = ET.parse(sys.argv[2]).getroot()
cmd = sys.argv[1]
if cmd == "cyro":
    pr = r.find("m:properties", ns)
    g = pr.find("m:cyrodracs.groupId", ns) if pr is not None else None
    v = pr.find("m:cyrodracs.version", ns) if pr is not None else None
    print(g.text.strip() if g is not None else "-", v.text.strip() if v is not None else "-")
elif cmd == "ver": print((r.findtext("m:version", "", ns) or "").strip())
elif cmd == "art": print((r.findtext("m:artifactId", "", ns) or "").strip())
elif cmd == "parentver": print((r.findtext("m:parent/m:version", "", ns) or "").strip())
elif cmd == "modules":
    for m in r.findall("m:modules/m:module", ns): print(m.text.strip())
PY
}

echo "app release check: $NB $(sha_of "$APPB") + $NF $(sha_of "$APPF")${APPU:+ + $NU $(sha_of "$APPU")} on cyrodracs $(sha_of "$FW") + cyrodracs_frontend $(sha_of "$LIB")$([ $STRICT = 1 ] && echo ' (strict)'); logs $LOGS"

# ============================================================================
# Frontend
# --- F1. override not tracked, lock tracked and not an override build's lock --
[ -z "$(git -C "$APPF" ls-files -- pubspec_overrides.yaml)" ] \
  && ok "frontend: pubspec_overrides.yaml not tracked in $NF" \
  || bad "frontend: pubspec_overrides.yaml tracked in $NF (must stay ignored)"
APPLOCK="$LOGS/app-committed.lock"
if [ -z "$(git -C "$APPF" ls-files -- pubspec.lock)" ]; then
  bad "frontend: pubspec.lock not tracked in $NF (decision DP = A: the app's lock is committed)"
  : > "$APPLOCK"
else
  git -C "$APPF" show :pubspec.lock > "$APPLOCK"
  wdep="$(pub_py lockdep "$APPF/pubspec.lock" 2>/dev/null)"
  if [ "${wdep%% *}" = path ]; then
    bad "frontend: $NF/pubspec.lock is an override build's lock (path source); run $NF/tools/prepare-build.sh --restore"
  elif ! git -C "$APPF" diff --quiet -- pubspec.lock; then
    note "frontend: $NF/pubspec.lock has uncommitted changes (checked: the working tree's lock)"
    cp "$APPF/pubspec.lock" "$APPLOCK"
  fi
fi
# --- F2. the ref is a library tag vX.Y.Z with version X.Y.Z -----------------
REF="$(pub_py ref "$APPF/pubspec.yaml" 2>/dev/null)" || REF=""
LIBURL="$(pub_py url "$APPF/pubspec.yaml" 2>/dev/null)" || LIBURL=""
TAGSHA="$(git -C "$LIB" rev-parse -q --verify "refs/tags/$REF^{commit}" 2>/dev/null)"
REF_OK=0
if ! [[ "$REF" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  bad "frontend: ref '$REF' in $NF/pubspec.yaml is not a tag vX.Y.Z"
elif [ -z "$TAGSHA" ]; then
  bad "frontend: tag $REF not found in cyrodracs_frontend"
else
  libver="$(git -C "$LIB" show "$REF:pubspec.yaml" > "$LOGS/tag-pubspec.yaml" 2>/dev/null \
            && pub_py version "$LOGS/tag-pubspec.yaml")"
  if [ "$libver" = "${BASH_REMATCH[1]}" ]; then
    REF_OK=1; ok "frontend: ref $REF is a library tag (${TAGSHA:0:7}), version $libver"
  else
    bad "frontend: library version at $REF is '$libver', expected ${REF#v}"
  fi
fi
# --- F3. the committed lock was resolved against the tag ----------------------
if [ $REF_OK = 1 ] && [ -s "$APPLOCK" ]; then
  git -C "$LIB" show "$REF:pubspec.lock" > "$LOGS/tag.lock"
  read -r lsrc lurl lref lres <<< "$(pub_py lockdep "$APPLOCK" 2>/dev/null)"
  if [ "$lsrc" = git ] && [ "$lurl" = "$LIBURL" ] && [ "$lref" = "$REF" ] && [ "$lres" = "$TAGSHA" ]; then
    ok "frontend: app lock names cyrodracs_frontend $REF (${TAGSHA:0:7}) from $LIBURL"
  else
    bad "frontend: app lock names cyrodracs_frontend '$lsrc $lurl $lref ${lres:0:7}', expected git $LIBURL $REF ${TAGSHA:0:7} (regenerate it: $NF/tools/update-lock.sh)"
  fi
  if lcmp=$(pub_py lockcmp "$LOGS/tag.lock" "$APPLOCK" 2>&1); then
    ok "frontend: app lock's package versions equal the lock of $REF ($lcmp)"
  else
    bad "frontend: app lock's package versions differ from the lock of $REF ($lcmp)"
  fi
fi
# --- F4. build: the app on the tag, offline, committed lock enforced ---------
fkey="$( { code_key "$LIB"; code_key "$APPF"; echo "$REF $TAGSHA"; } | sha256sum | cut -c1-16)"
if [ $REF_OK != 1 ]; then
  bad "frontend release build: no valid tag ref (check above)"
elif ! key_due "frontend-$NF" "$fkey"; then
  note "frontend release build: library, $NF and tag unchanged since the last green check (key $fkey)"
elif [ -z "$FLUTTER" ]; then
  bad "frontend release build: flutter not found (set FLUTTER)"
else
  REL="$LOGS/frontend-release"; RLOG="$LOGS/frontend-release.log"
  rm -rf "$REL"; mkdir -p "$REL/app" "$REL/pub-cache"
  # own pub cache: git clones of the library stay out of ~/.pub-cache; the
  # hosted packages are read from it, so it runs offline
  real_cache="${PUB_CACHE:-$HOME/.pub-cache}"
  ln -s "$real_cache/hosted" "$REL/pub-cache/hosted"
  [ -d "$real_cache/hosted-hashes" ] && cp -r "$real_cache/hosted-hashes" "$REL/pub-cache/"
  appsha="$(sha_of "$APPF")"
  echo "frontend release build: $NF $appsha against cyrodracs_frontend $REF (${TAGSHA:0:7}), file://$LIB" > "$RLOG"
  copy_tree "$APPF" "$REL/app"
  git -C "$LIB" show "$REF:pubspec.lock" > "$REL/tag.lock"
  cp "$APPLOCK" "$REL/app/pubspec.lock"
  if pub_py rewrite "$REL/app/pubspec.yaml" "file://$LIB" >> "$RLOG" 2>&1 \
     && pub_py lockurl "$REL/app/pubspec.lock" "file://$LIB" >> "$RLOG" 2>&1 \
     && (cd "$REL/app" && export PUB_CACHE="$REL/pub-cache" \
         && "$FLUTTER" pub get --offline --enforce-lockfile && "$FLUTTER" analyze \
         && "$FLUTTER" test --reporter expanded) >> "$RLOG" 2>&1; then
    ok "frontend release build: $NF $appsha on cyrodracs_frontend $REF (offline, committed lock enforced): pub get, analyze, test green"
    if lcmp=$(pub_py lockcmp "$REL/tag.lock" "$REL/app/pubspec.lock" 2>&1); then
      ok "frontend: package versions of the build equal the lock of $REF ($lcmp)"
      key_done "frontend-$NF" "$fkey"
    else
      bad "frontend: package versions of the build differ from the lock of $REF ($lcmp)"
    fi
  elif [ $STRICT = 0 ] && [ $REF_OK = 1 ] \
       && ! git -C "$LIB" diff --quiet "$REF" HEAD -- lib pubspec.yaml pubspec.lock; then
    # F4b (P142 A): the app may use library code committed after the tag.
    # Build it again on the library's committed HEAD (a path override, no
    # lock enforced): green there means "ahead of the released library", a
    # note until the next release; red with --strict, where F4b never runs.
    libsha="$(git -C "$LIB" rev-parse --short HEAD)"
    rm -rf "$REL/head-lib" && mkdir -p "$REL/head-lib"
    echo "--- F4b: $NF on the library's committed HEAD $libsha (path override)" >> "$RLOG"
    git -C "$LIB" archive HEAD | tar -x -C "$REL/head-lib"
    printf 'dependency_overrides:\n  cyrodracs_frontend:\n    path: %s\n' "$REL/head-lib" > "$REL/app/pubspec_overrides.yaml"
    if (cd "$REL/app" && export PUB_CACHE="$REL/pub-cache" \
         && "$FLUTTER" pub get --offline && "$FLUTTER" analyze \
         && "$FLUTTER" test --reporter expanded) >> "$RLOG" 2>&1; then
      ahead "frontend release build: $NF $appsha does not build on cyrodracs_frontend $REF but builds on the library's committed HEAD $libsha: it uses unreleased library code (see $RLOG)"
    else
      bad "frontend release build: $NF $appsha does not build on cyrodracs_frontend $REF nor on the library's committed HEAD $libsha (see $RLOG)"
    fi
  else
    bad "frontend release build: $NF $appsha does not build on cyrodracs_frontend $REF (see $RLOG)"
  fi
fi
# --- F5. library ahead of the tag ----------------------------------------------
if [ $REF_OK = 1 ]; then
  if git -C "$LIB" diff --quiet "$REF" -- lib pubspec.yaml pubspec.lock \
     && [ -z "$(git -C "$LIB" ls-files --others --exclude-standard -- lib)" ]; then
    ok "frontend: library lib/, pubspec.yaml, pubspec.lock equal the tag $REF"
  else
    ahead "frontend: library differs from the tag $REF in lib/, pubspec.yaml or pubspec.lock (unreleased library changes)"
  fi
fi

# ============================================================================
# Backend
# --- B1. switch not tracked ---------------------------------------------------
[ -z "$(git -C "$APPB" ls-files -- .mvn/maven.config)" ] \
  && ok "backend: the private switch .mvn/maven.config is not tracked in $NB" \
  || bad "backend: .mvn/maven.config is tracked in $NB (the private switch must stay ignored)"
# --- B2/B3. the app names a release; the framework tag and its shape ---------
read -r fwgroup FWREF <<< "$(pom_py cyro "$APPB/pom.xml" 2>/dev/null)"
FW_OK=0; FWSRC=""; FWVER=""; SHAPE=""; RELGROUP=""; MODS=""
if ! [[ "$FWREF" =~ ^v([0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  bad "backend: $NB/pom.xml names cyrodracs '$fwgroup:$FWREF', expected a release vX.Y.Z"
else
  FWVER="${BASH_REMATCH[1]}"
  [ "$FWREF" = "$REF" ] \
    && ok "backend: $NB names framework $FWREF on both sides (pom.xml and $NF/pubspec.yaml)" \
    || bad "backend: $NB names framework $FWREF in pom.xml but library $REF in $NF/pubspec.yaml (decision VN: one framework version)"
  FWSHA="$(git -C "$FW" rev-parse -q --verify "refs/tags/$FWREF^{commit}" 2>/dev/null)"
  POMS="$LOGS/fw-poms"; rm -rf "$POMS"; mkdir -p "$POMS"
  if [ -n "$FWSHA" ]; then
    FWSRC="$FWSHA"
    git -C "$FW" show "$FWREF:pom.xml" > "$POMS/pom.xml" 2>/dev/null
    MODS="$(pom_py modules "$POMS/pom.xml" 2>/dev/null)"
    for m in $MODS; do
      mkdir -p "$POMS/$m"; git -C "$FW" show "$FWREF:$m/pom.xml" > "$POMS/$m/pom.xml" 2>/dev/null
    done
  else
    FWSRC="worktree"
    cp "$FW/pom.xml" "$POMS/pom.xml"
    MODS="$(pom_py modules "$POMS/pom.xml" 2>/dev/null)"
    for m in $MODS; do mkdir -p "$POMS/$m"; cp "$FW/$m/pom.xml" "$POMS/$m/pom.xml" 2>/dev/null; done
  fi
  if [ -n "$MODS" ]; then SHAPE=reactor; RELGROUP="$RELEASE_USER.cyrodracs"
  else SHAPE="single jar"; RELGROUP="$RELEASE_USER"; fi
  where="the tag $FWREF"; [ "$FWSRC" = worktree ] && where="the working tree"
  # the root version and every module's <parent><version>
  rootver="$(pom_py ver "$POMS/pom.xml" 2>/dev/null)"; wrong=""
  for m in $MODS; do
    pv="$(pom_py parentver "$POMS/$m/pom.xml" 2>/dev/null)"
    [ "$pv" = "$FWVER" ] || wrong="$wrong $m/pom.xml:'$pv'"
  done
  if [ "$rootver" != "$FWVER" ] || [ -n "$wrong" ]; then
    bad "backend: framework at $where: pom version '$rootver'${wrong:+, module <parent><version>$wrong}, expected $FWVER$([ "$FWSRC" = worktree ] && echo " (tag $FWREF not created yet)")"
  elif [ "$FWSRC" = worktree ]; then
    FW_OK=1
    note "backend: framework tag $FWREF not created yet; the release check uses the cyrodracs working tree ($SHAPE, version $rootver), the state to tag"
  else
    FW_OK=1
    ok "backend: $FWREF is a framework tag (${FWSHA:0:7}, $SHAPE$([ -n "$MODS" ] && echo ": $(echo $MODS | tr ' ' ',')"), version $rootver)"
  fi
  [ "$fwgroup" = "$RELGROUP" ] \
    && ok "backend: $NB/pom.xml names the release coordinates of a $SHAPE: $RELGROUP:cyrodracs:$FWREF" \
    || { bad "backend: $NB/pom.xml names cyrodracs.groupId '$fwgroup', but $FWREF is a $SHAPE: expected $RELGROUP"; FW_OK=0; }
  # --- B4. framework ahead of the tag ------------------------------------------
  if [ -n "$FWSHA" ]; then
    wmods="$(pom_py modules "$FW/pom.xml" 2>/dev/null)"
    paths=(src/main pom.xml jitpack.yml); allmods="$(printf '%s\n' $MODS $wmods | sort -u | tr '\n' ' ' | sed 's/ $//')"
    for m in $allmods; do paths+=("$m/src/main" "$m/pom.xml"); done
    pathtext="src/main, pom.xml, jitpack.yml${allmods:+ and src/main, pom.xml of the modules ${allmods// /, }}"
    changed="$( { git -C "$FW" diff --name-only "$FWREF" -- "${paths[@]}"
                  git -C "$FW" ls-files --others --exclude-standard -- "${paths[@]}"; } | sort -u)"
    if [ -z "$changed" ]; then
      ok "backend: framework equals the tag $FWREF in $pathtext"
    else
      n="$(echo "$changed" | wc -l)"
      ahead "backend: framework differs from the tag $FWREF in $n file(s) of $pathtext (unreleased framework changes; first: $(echo "$changed" | head -3 | tr '\n' ' ' | sed 's/ $//'))"
    fi
  fi
fi
# --- U1/U2. the UI tests: switch not tracked, the same framework release -----
if [ -n "$APPU" ]; then
  [ -z "$(git -C "$APPU" ls-files -- .mvn/maven.config)" ] \
    && ok "ui tests: the private switch .mvn/maven.config is not tracked in $NU" \
    || bad "ui tests: .mvn/maven.config is tracked in $NU (the private switch must stay ignored)"
  read -r ugroup uref <<< "$(pom_py cyro "$APPU/pom.xml" 2>/dev/null)"
  if [ "$ugroup" = "$fwgroup" ] && [ "$uref" = "$FWREF" ]; then
    ok "ui tests: $NU/pom.xml names the testkit of the same release as $NB: $ugroup:cyrodracs-testkit:$uref"
  else
    bad "ui tests: $NU/pom.xml names '$ugroup:$uref', but $NB/pom.xml names '$fwgroup:$FWREF' (one framework version for backend, web app and UI tests)"
  fi
fi
# --- B5. build: the framework at the tag as JitPack serves it, the app without the switch --
# release coordinates: "single <pom> group ver ref" rewrites the project's
# own groupId and version (the first ones after </parent>); "reactor <dir>
# group ver ref" rewrites the root and every module: each <groupId>sciens</groupId>
# (the reactor's own artifacts and the modules' <parent>) to the release
# group, the root version and every module's <parent><version> to the tag
release_coords() {
  python3 - "$@" <<'PY'
import os, re, sys, xml.etree.ElementTree as ET
shape, where, group, ver, ref = sys.argv[1:]
G = "<groupId>sciens</groupId>"
def own(t, what):  # the project's own groupId/version after </parent>
    head, sep, rest = t.partition("</parent>")
    if not sep: sys.exit(f"release pom {what}: no </parent>")
    return head + sep, rest
if shape == "single":
    t = open(where).read(); head, rest = own(t, where)
    rest, n1 = re.subn(re.escape(G), f"<groupId>{group}</groupId>", rest, count=1)
    rest, n2 = re.subn(rf"<version>{re.escape(ver)}</version>", f"<version>{ref}</version>", rest, count=1)
    if n1 != 1 or n2 != 1: sys.exit(f"release pom: groupId/version not found once ({n1}, {n2})")
    open(where, "w").write(head + rest)
    print(f"release pom (single jar): {group}:cyrodracs:{ref}")
    sys.exit(0)
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
root = os.path.join(where, "pom.xml")
mods = [m.text.strip() for m in ET.parse(root).getroot().findall("m:modules/m:module", ns)]
t = open(root).read(); head, rest = own(t, "pom.xml")
rest, n2 = re.subn(rf"<version>{re.escape(ver)}</version>", f"<version>{ref}</version>", rest, count=1)
n1 = rest.count(G); rest = rest.replace(G, f"<groupId>{group}</groupId>")
if n1 < 1 or n2 != 1: sys.exit(f"release pom pom.xml: groupId/version not found ({n1}, {n2})")
open(root, "w").write(head + rest)
arts = []
for m in mods:
    p = os.path.join(where, m, "pom.xml"); t = open(p).read()
    mm = re.search(r"<parent>.*?</parent>", t, re.S)
    if not mm: sys.exit(f"release pom {m}/pom.xml: no <parent>")
    par = mm.group(0)
    par, a = re.subn(re.escape(G), f"<groupId>{group}</groupId>", par, count=1)
    par, b = re.subn(rf"<version>{re.escape(ver)}</version>", f"<version>{ref}</version>", par, count=1)
    if a != 1 or b != 1: sys.exit(f"release pom {m}/pom.xml: <parent> groupId/version not found once ({a}, {b})")
    t = t[:mm.start()] + par + t[mm.end():]
    t = t.replace(G, f"<groupId>{group}</groupId>")
    open(p, "w").write(t)
    arts.append(ET.parse(p).getroot().findtext("m:artifactId", "", ns).strip())
left = [p for p in [root] + [os.path.join(where, m, "pom.xml") for m in mods] if G in open(p).read()]
if left: sys.exit(f"release pom: {G} left in {left}")
print(f"release poms (reactor): {group}:{{{','.join(arts)}}}:{ref}, parent {group}:cyrodracs-parent:{ref}")
PY
}
bkey="$( { code_key "$FW"; code_key "$APPB"; [ -n "$APPU" ] && code_key "$APPU"; echo "$fwgroup $FWREF $FWSRC"; } | sha256sum | cut -c1-16)"
if [ $FW_OK != 1 ]; then
  bad "backend release build: no valid framework release (checks above)"
elif ! key_due "backend-$NB" "$bkey"; then
  note "backend release build: framework, $NB, version and tag unchanged since the last green check (key $bkey)"
else
  BREL="$LOGS/backend-release"; BLOG="$LOGS/backend-release.log"
  FWSHOW="${FWSRC:0:7}"; [ "$FWSRC" = worktree ] && FWSHOW="working tree"
  rm -rf "$BREL"; mkdir -p "$BREL/m2" "$BREL/framework" "$BREL/app"
  mvn_rel() { ./mvnw -o -B -q "-Dmaven.repo.local=$BREL/m2" "-Dmaven.repo.local.tail=$HOME/.m2/repository" "$@"; }
  appsha="$(sha_of "$APPB")"
  echo "backend release build: $NB $appsha against cyrodracs $FWREF ($FWSHOW, $SHAPE) as $RELGROUP, scratch repo $BREL/m2" > "$BLOG"
  if [ "$FWSRC" = worktree ]; then copy_tree "$FW" "$BREL/framework"
  else git -C "$FW" archive "$FWSRC" | tar -x -C "$BREL/framework"; fi
  copy_tree "$APPB" "$BREL/app"
  art="$(pom_py art "$APPB/pom.xml" 2>/dev/null)"
  if [ "$SHAPE" = reactor ]; then rc_args=(reactor "$BREL/framework"); else rc_args=(single "$BREL/framework/pom.xml"); fi
  if release_coords "${rc_args[@]}" "$RELGROUP" "$FWVER" "$FWREF" >> "$BLOG" 2>&1 \
     && (cd "$BREL/framework" && mvn_rel install -DskipTests) >> "$BLOG" 2>&1 \
     && [ ! -e "$BREL/app/.mvn/maven.config" ] \
     && (cd "$BREL/app" && mvn_rel package -DskipTests) >> "$BLOG" 2>&1 \
     && jar="$(ls "$BREL"/app/target/"$art"-*.jar 2>/dev/null | grep -v plain | head -1)" && [ -n "$jar" ] \
     && unzip -l "$jar" "BOOT-INF/lib/cyrodracs-$FWREF.jar" >> "$BLOG" 2>&1; then
    ok "backend release build: $NB $appsha builds without the switch on $RELGROUP:cyrodracs:$FWREF ($FWSHOW, $SHAPE; offline, scratch Maven repo; main and test code, boot jar)"
    ui_ok=1
    # --- U3. the UI tests without their switch on the released testkit ------
    if [ -n "$APPU" ]; then
      ui_ok=0; usha="$(sha_of "$APPU")"; ULOG="$LOGS/ui-tests-release.log"
      # the UI tests have no Maven wrapper: the framework's (Maven 3.9, which
      # knows maven.repo.local.tail; the system mvn may be older)
      mvn_rel_ui() { "$BREL/framework/mvnw" -o -B -q -f "$BREL/ui/pom.xml" "-Dmaven.repo.local=$BREL/m2" "-Dmaven.repo.local.tail=$HOME/.m2/repository" "$@"; }
      mkdir -p "$BREL/ui"; copy_tree "$APPU" "$BREL/ui"
      echo "ui tests release build: $NU $usha against $RELGROUP:cyrodracs-testkit:$FWREF" > "$ULOG"
      if [ ! -e "$BREL/ui/.mvn/maven.config" ] \
         && (cd "$BREL/ui" && mvn_rel_ui test-compile) >> "$ULOG" 2>&1 \
         && ls "$BREL/m2/${RELGROUP//.//}/cyrodracs-testkit/$FWREF/cyrodracs-testkit-$FWREF.jar" >> "$ULOG" 2>&1; then
        ui_ok=1
        ok "ui tests release build: $NU $usha compiles without the switch on $RELGROUP:cyrodracs-testkit:$FWREF ($FWSHOW; offline, scratch Maven repo)"
      else
        bad "ui tests release build: $NU $usha does not compile on $RELGROUP:cyrodracs-testkit:$FWREF without the switch (see $ULOG)"
      fi
    fi
    [ $ui_ok = 1 ] && key_done "backend-$NB" "$bkey"
  else
    bad "backend release build: $NB $appsha does not build on $RELGROUP:cyrodracs:$FWREF without the switch (see $BLOG)"
  fi
fi

if [ $FAILED = 0 ]; then echo "app release check: GREEN"; exit 0; fi
echo "app release check: RED (logs: $LOGS)"
exit 1
