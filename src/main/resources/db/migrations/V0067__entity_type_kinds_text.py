#!/usr/bin/env python3
# side: framework
"""V0067 Entity type kinds store text (separation phase S2c, 2026-12-19;
specifications.md, separation section, review-5 F10).

  python3 V0067__entity_type_kinds_text.py <db> [--dry-run]

The enum sciens.cyrodracs.appconfig.DataFormEntityType is deleted in S2c:
entity type names are text, checked against the EntityTypeRegistry (the
JPA entities of the setting cyrodracs.app.model-package). The three
configuration types whose value is an entity type name still name the enum
as their java_type:

    DataFormEntityType, EntityProviderEntityType, EntityRendererEntityType

This script sets their java_type to java.lang.String; is_enum stays 1 (the
value still lives in enum_value and is picked from a list, now the list of
the query entityTypeNames). AppConfigTypeSeeder makes the same change for a
new database. Framework only: the types are found by code, no configuration
row of the application is touched. The script stops when a type is missing
or names another java_type than the enum or java.lang.String.

"Already applied" and "predecessor present" are checked by number
(specifications.md L2): a real run is refused when the ledger holds this
number, and it needs the number before it. The ledger row is written in the
same transaction; the version comes from the file name.
"""
import hashlib
import os
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'entity_type_kinds_text'

OLD_JAVA_TYPE = 'sciens.cyrodracs.appconfig.DataFormEntityType'
NEW_JAVA_TYPE = 'java.lang.String'
KINDS = ['DataFormEntityType', 'EntityProviderEntityType', 'EntityRendererEntityType']


class Stop(Exception):
    pass


def applied(conn, number):
    return conn.execute('SELECT 1 FROM db_migration WHERE substr(version, 2) = ?',
                        (f'{number:04d}',)).fetchone() is not None


def migrate(conn, report):
    changed = 0
    for code in KINDS:
        row = conn.execute('SELECT java_type, is_enum FROM app_config_type WHERE code = ?', (code,)).fetchone()
        if row is None:
            raise Stop(f'no type {code}')
        java_type, is_enum = row
        if java_type not in (OLD_JAVA_TYPE, NEW_JAVA_TYPE):
            raise Stop(f'type {code} has java_type {java_type}, expected {OLD_JAVA_TYPE}')
        if java_type == OLD_JAVA_TYPE:
            conn.execute('UPDATE app_config_type SET java_type = ? WHERE code = ?', (NEW_JAVA_TYPE, code))
            changed += 1
        report.append(f'{code}: {java_type} -> {NEW_JAVA_TYPE} (is_enum {is_enum})')
    left = conn.execute('SELECT COUNT(*) FROM app_config_type WHERE java_type = ?', (OLD_JAVA_TYPE,)).fetchone()[0]
    if left:
        raise Stop(f'{left} other types still name {OLD_JAVA_TYPE}')
    report.append(f'changed {changed} type rows')


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 1
    path, dry = argv[1], '--dry-run' in argv[2:]
    conn = sqlite3.connect(path, isolation_level=None)
    n = int(VERSION[1:])
    if applied(conn, n) and not dry:
        raise Stop(f'{n:04d} is already in the ledger of {path}')
    if not applied(conn, n - 1):
        raise Stop(f'needs {n - 1:04d}')
    report = []
    conn.execute('BEGIN')
    try:
        migrate(conn, report)
        if dry:
            conn.execute('ROLLBACK')
        else:
            with open(os.path.abspath(__file__), 'rb') as f:
                digest = hashlib.sha256(f.read()).hexdigest()
            conn.execute('INSERT INTO db_migration(version, name, sha256, applied_at) VALUES (?, ?, ?, ?)',
                         (VERSION, NAME, digest, datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M:%S')))
            conn.execute('COMMIT')
    except BaseException:
        conn.execute('ROLLBACK')
        raise
    for line in report:
        print(f'  {line}')
    print(f'{"DRY RUN (nothing written)" if dry else "applied"}: {path}')
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main(sys.argv))
    except Stop as e:
        print(f'{VERSION}: {e}', file=sys.stderr)
        sys.exit(2)
