#!/usr/bin/env bash
# Applies the numbered database migrations to one SQLite database
# (framework phase A0b; how-to: cyrodracs_docs dev/howtos.md,
# "Write and apply a database migration").
#
#   tools/apply-migrations.sh <db>            apply every pending script
#   tools/apply-migrations.sh <db> --check    list applied/pending, change nothing
#
# Scripts: src/main/resources/db/migrations/V<4 digits>__<name>.sql|.py,
# applied in version order. The ledger table db_migration(version, name,
# sha256, applied_at) is created if missing. An applied script whose file
# changed since (sha256) stops everything: scripts are never edited after
# they were applied; write a new one.
#
# .sql: run with `sqlite3 -bail` inside one transaction together with its
#       ledger row (the script itself must not contain BEGIN/COMMIT).
# .py:  run as `python3 <script> <db>`; the script writes its own ledger
#       row in its own transaction (it may need more than SQL).
#
# Before the first pending script the database is backed up (sqlite3
# .backup) into cyrodracs_db/backups/<file>_<timestamp>_pre_V<nnnn>.db.
set -euo pipefail

HERE="$(cd "$(dirname "$0")/.." && pwd)"
DIR="$HERE/src/main/resources/db/migrations"
BACKUPS="$(cd "$HERE/../cyrodracs_db" && pwd)/backups"
db="${1:?usage: apply-migrations.sh <db> [--check]}"
mode="${2:-apply}"
[ -f "$db" ] || { echo "apply-migrations: no database file $db" >&2; exit 1; }
command -v sqlite3 >/dev/null || { echo "apply-migrations: sqlite3 not found" >&2; exit 1; }

sqlite3 -bail "$db" "CREATE TABLE IF NOT EXISTS db_migration (
  version TEXT PRIMARY KEY, name TEXT NOT NULL, sha256 TEXT NOT NULL, applied_at TEXT NOT NULL);"

backed_up=""
pending=0
shopt -s nullglob
for f in $(ls "$DIR" | grep -E '^V[0-9]{4}__[A-Za-z0-9_]+\.(sql|py)$' | sort); do
  path="$DIR/$f"; version="${f%%__*}"; rest="${f#*__}"; name="${rest%.*}"
  sum="$(sha256sum "$path" | cut -d' ' -f1)"
  have="$(sqlite3 "$db" "SELECT sha256 FROM db_migration WHERE version = '$version';")"
  if [ -n "$have" ]; then
    if [ "$have" != "$sum" ]; then
      echo "apply-migrations: $f was changed after it was applied to $db (ledger $have, file $sum). Never edit an applied script; write a new one." >&2
      exit 3
    fi
    [ "$mode" = --check ] && echo "applied  $f"
    continue
  fi
  pending=$((pending + 1))
  if [ "$mode" = --check ]; then echo "pending  $f"; continue; fi
  if [ -z "$backed_up" ]; then
    mkdir -p "$BACKUPS"
    backed_up="$BACKUPS/$(basename "$db" .db)_$(date +%Y%m%d_%H%M%S)_pre_${version}.db"
    sqlite3 "$db" ".backup '$backed_up'"
    echo "backup   $backed_up"
  fi
  case "$f" in
    *.sql)
      { echo "BEGIN;"; cat "$path"; echo ";"
        echo "INSERT INTO db_migration(version, name, sha256, applied_at) VALUES ('$version', '$name', '$sum', datetime('now'));"
        echo "COMMIT;"; } | sqlite3 -bail "$db" \
        || { echo "apply-migrations: $f failed; nothing of it was applied (restore: $backed_up)" >&2; exit 2; } ;;
    *.py)
      python3 "$path" "$db" \
        || { echo "apply-migrations: $f failed (restore: $backed_up)" >&2; exit 2; }
      [ -n "$(sqlite3 "$db" "SELECT 1 FROM db_migration WHERE version = '$version';")" ] \
        || { echo "apply-migrations: $f did not write its ledger row" >&2; exit 2; } ;;
  esac
  echo "applied  $f"
done
[ "$pending" -eq 0 ] && [ "$mode" != --check ] && echo "up to date: $db"
[ "$mode" = --check ] && echo "$pending pending"
exit 0
