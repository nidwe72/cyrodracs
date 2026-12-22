#!/usr/bin/env bash
# side: framework
# Applies the numbered database migrations to one SQLite database
# (framework phase A0b; two folders since separation phase S1; how-to:
# cyrodracs_docs dev/howtos.md, "Write and apply a database migration").
#
#   tools/apply-migrations.sh [--app-folder DIR] <db>           apply every pending script
#   tools/apply-migrations.sh [--app-folder DIR] <db> --check   list applied/pending, change
#                                             nothing (creates the ledger table if missing)
#
# Runs from any working directory. Scripts: framework/src/main/resources/db/migrations/
# V<4 digits>__<name>.sql|.py (framework) and the application's
# A<4 digits>__<name>.sql|.py in --app-folder (no default: without it only
# the framework scripts count; the application's wrapper, e.g.
# photracs/tools/apply-migrations.sh in the photracs repo, passes its own
# folder), one number sequence, applied in number order. The ledger
# table db_migration(version, name, sha256, applied_at) is created if missing.
# An applied script whose file changed since (sha256) stops everything:
# scripts are never edited after they were applied; write a new one.
# Scripts up to LAST_LEGACY (MigrationLedger.java) keep their V ledger rows.
#
# The rule lives in tools/apply_migrations.py (decision L3); this script only
# checks the tools and calls it. Backups before the first pending script go
# to <workspace>/cyrodracs_db/backups/<file>_<timestamp>_pre_<V|A><nnnn>.db
# (override: BACKUPS); the runner finds the workspace by the locator rule
# ($CYRODRACS_WORKSPACE, else the first folder above it holding cyrodracs_db/).
set -euo pipefail

HERE="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
[ $# -ge 1 ] || { echo "usage: apply-migrations.sh [--app-folder DIR] <db> [--check]" >&2; exit 1; }
command -v sqlite3 >/dev/null || { echo "apply-migrations: sqlite3 not found" >&2; exit 1; }
command -v python3 >/dev/null || { echo "apply-migrations: python3 not found" >&2; exit 1; }
exec python3 "$HERE/apply_migrations.py" "$@"
