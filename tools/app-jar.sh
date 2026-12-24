#!/usr/bin/env bash
# side: framework
# The app backend jar on the installed framework jar (bug run, BF1a = A).
# One helper for every script that builds an app's Spring Boot jar for a
# run: photracs/dev-app.sh, photracs_tests_ui/run.sh, cyrodracs_demo/dev-app.sh,
# cyrodracs_demo/ui-tests/run.sh and cyrodracs_demo/db/demo-db.sh.
#
# Why: while we work, the framework keeps its version (e.g. 0.3.0), so
# "./mvnw package" without clean sees nothing changed in the app and keeps
# the old target/<app>-*.jar, which still holds the old framework jar in
# BOOT-INF/lib. Browser tests then ran on an old framework (BCP2, 24.12.).
#
#   tools/app-jar.sh hash <app>               the first 16 hex digits of the
#                    sha256 of the installed framework jar the app's build
#                    uses ("none" when it is not installed); the callers put
#                    it into their backend build key
#   tools/app-jar.sh package <app> <artifact> builds target/<artifact>-*.jar
#                    on the installed framework jar: when the old jar's
#                    BOOT-INF/lib framework jar differs from the installed
#                    one, the old jar (and its .jar.original) is deleted
#                    first; then ./mvnw -q package -DskipTests; then the new
#                    jar must hold exactly the installed framework jar
#   tools/app-jar.sh check <jar> <app>        exit 0 when the jar holds the
#                    installed framework jar
#
# <app> = the app's Maven project (photracs, cyrodracs_demo). The framework
# jar is the artifact "cyrodracs" (the only framework jar in BOOT-INF/lib;
# test support and testkit are test scope) of the coordinates the build
# uses: the private switch .mvn/maven.config (-Dcyrodracs.groupId,
# -Dcyrodracs.version), else the properties in pom.xml (the release), in
# ${MAVEN_REPO:-~/.m2/repository}. The callers run ensure-framework.sh first.
# Exit 0 = ok, 1 = build failed or the jar holds another framework jar,
# 2 = usage or framework jar not found.
set -uo pipefail

M2="${MAVEN_REPO:-$HOME/.m2/repository}"
usage() { sed -n '/^#   tools\/app-jar.sh/,/^# <app>/p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//' >&2; exit 2; }

coord() {  # app name (groupId | version) -> the value the build uses
  local v
  v="$(sed -n "s/^-Dcyrodracs\.$2=//p" "$1/.mvn/maven.config" 2>/dev/null | tail -1)"
  [ -n "$v" ] || v="$(sed -n "s:.*<cyrodracs\.$2>\(.*\)</cyrodracs\.$2>.*:\1:p" "$1/pom.xml" 2>/dev/null | head -1)"
  echo "$v"
}
fw_version() { coord "$1" version; }
fw_jar() {  # app -> path of the installed framework jar
  local g v; g="$(coord "$1" groupId)"; v="$(fw_version "$1")"
  echo "$M2/${g//.//}/cyrodracs/$v/cyrodracs-$v.jar"
}
fw_hash() {  # app -> full sha256 of the installed framework jar, or "none"
  local j; j="$(fw_jar "$1")"
  if [ -f "$j" ]; then sha256sum < "$j" | cut -d' ' -f1; else echo none; fi
}
embedded_hash() {  # jar app -> full sha256 of BOOT-INF/lib/cyrodracs-<v>.jar in the jar, or "none"
  local e="BOOT-INF/lib/cyrodracs-$(fw_version "$2").jar"
  if unzip -l "$1" "$e" > /dev/null 2>&1; then unzip -p "$1" "$e" | sha256sum | cut -d' ' -f1; else echo none; fi
}

cmd="${1:-}"; shift || true
case "$cmd" in
  hash)
    [ $# = 1 ] && [ -d "$1" ] || usage
    h="$(fw_hash "$1")"; echo "${h:0:16}"
    ;;
  check)
    [ $# = 2 ] && [ -f "$1" ] && [ -d "$2" ] || usage
    want="$(fw_hash "$2")"
    [ "$want" != none ] && [ "$(embedded_hash "$1" "$2")" = "$want" ]
    ;;
  package)
    [ $# = 2 ] && [ -d "$1" ] || usage
    app="$1"; art="$2"
    want="$(fw_hash "$app")"
    [ "$want" != none ] || { echo "app-jar: framework jar $(fw_jar "$app") not installed (run tools/ensure-framework.sh)" >&2; exit 2; }
    for j in "$app"/target/"$art"-*.jar; do
      [ -f "$j" ] || continue
      case "$j" in *plain*) continue ;; esac
      if [ "$(embedded_hash "$j" "$app")" != "$want" ]; then
        echo "app-jar: $(basename "$j") holds another framework jar than the installed one: deleted before package"
        rm -f "$j" "$j.original"
      fi
    done
    (cd "$app" && ./mvnw -q package -DskipTests) || { echo "app-jar: ./mvnw package in $app failed" >&2; exit 1; }
    jar="$(ls "$app"/target/"$art"-*.jar 2>/dev/null | grep -v plain | head -1)"
    [ -n "$jar" ] || { echo "app-jar: the build produced no target/$art-*.jar" >&2; exit 1; }
    got="$(embedded_hash "$jar" "$app")"
    if [ "$got" != "$want" ]; then
      echo "app-jar: $(basename "$jar") holds framework jar ${got:0:16}, installed is ${want:0:16}" >&2; exit 1
    fi
    echo "app-jar: $(basename "$jar") holds the installed framework jar ${want:0:16}"
    ;;
  *) usage ;;
esac
