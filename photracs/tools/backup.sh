#!/usr/bin/env bash
#
# Backs up cyrodracs SQLite databases with a timestamp.
# Usage:  ./backup.sh           # keep all backups
#         ./backup.sh --prune 5 # keep only the 5 most recent backups
#
set -euo pipefail

DB_DIR="$(cd "$(dirname "$0")" && pwd)"
BACKUP_DIR="$DB_DIR/backups"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"

mkdir -p "$BACKUP_DIR"

backed_up=0
for db in "$DB_DIR"/appConfig.db "$DB_DIR"/appConfigBootstrap.db; do
    [ -f "$db" ] || continue
    name="$(basename "$db" .db)"
    dest="$BACKUP_DIR/${name}_${TIMESTAMP}.db"
    # Use sqlite3 .backup for a consistent copy (safe even if the DB is in use)
    sqlite3 "$db" ".backup '$dest'"
    echo "Backed up: $dest"
    backed_up=$((backed_up + 1))
done

if [ "$backed_up" -eq 0 ]; then
    echo "No databases found to back up."
    exit 1
fi

# Optional pruning: keep only the N most recent backups per database
if [ "${1:-}" = "--prune" ] && [ -n "${2:-}" ]; then
    keep="$2"
    for prefix in appConfig appConfigBootstrap; do
        # List backups newest-first, skip the first $keep, delete the rest
        ls -t "$BACKUP_DIR"/${prefix}_*.db 2>/dev/null | tail -n +"$((keep + 1))" | while read -r old; do
            rm -f "$old"
            echo "Pruned: $old"
        done
    done
fi

echo "Done. Backups in $BACKUP_DIR"
