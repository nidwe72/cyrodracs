#!/usr/bin/env bash
# side: framework
# Applies the numbered database migrations to one SQLite database
# (framework phase A0b; two folders since separation phase S1; how-to:
# cyrodracs_docs dev/howtos.md, "Write and apply a database migration").
#
#   tools/apply-migrations.sh <db>            apply every pending script
#   tools/apply-migrations.sh <db> --check    list applied/pending, change nothing
#                                             (creates the ledger table if missing)
#
# Scripts: src/main/resources/db/migrations/V<4 digits>__<name>.sql|.py
# (framework) and src/main/resources/db/migrations-app/A<4 digits>__<name>.sql|.py
# (application), one number sequence, applied in number order. The ledger
# table db_migration(version, name, sha256, applied_at) is created if missing.
# An applied script whose file changed since (sha256) stops everything:
# scripts are never edited after they were applied; write a new one.
# Scripts up to LAST_LEGACY (MigrationLedger.java) keep their V ledger rows.
#
# The rule lives in tools/apply_migrations.py (decision L3); this script only
# checks the tools and calls it. Backups before the first pending script go
# to cyrodracs_db/backups/<file>_<timestamp>_pre_<V|A><nnnn>.db.
set -euo pipefail

HERE="$(cd "$(dirname "$0")/.." && pwd)"
db="${1:?usage: apply-migrations.sh <db> [--check]}"
command -v sqlite3 >/dev/null || { echo "apply-migrations: sqlite3 not found" >&2; exit 1; }
command -v python3 >/dev/null || { echo "apply-migrations: python3 not found" >&2; exit 1; }
export BACKUPS="${BACKUPS:-$(cd "$HERE/.." && pwd)/cyrodracs_db/backups}"
exec python3 "$HERE/tools/apply_migrations.py" "$@"
