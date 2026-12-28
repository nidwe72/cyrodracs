#!/usr/bin/env python3
# side: framework
"""V0070 Empty texts to NULL (renderables.md step 1a, phase 1a-5,
2026-12-28; RN3.3, RN11; parley R11 D, O8 B, P74 A).

  python3 V0070__empty_texts_to_null.py <db> [--dry-run]

An empty text is never stored; the framework stores NULL instead (RN3.3).
This script turns the empty texts already in the entity data into NULL, so
the converter of the templates and the old = new check see one meaning of
"no value" (a section over NULL is hidden, over "" it is shown).

What counts as empty: a value of storage class TEXT with zero length ('').
Texts made only of blanks ('   ') are kept as they are (RN3.3: "the rule is
about zero length"). Values of other storage classes (a BLOB X'', numbers)
are not texts and stay.

Where: every column of every table of the entity data, i.e. every table of
the database except the configuration (app_config_type, app_config_object:
RN3.3 "entity data only, not configuration"; empty configuration texts are
a T1 matter), the migration ledger (db_migration) and SQLite's own tables.
The framework does not know the application's tables, so it reads them from
the database itself (sqlite_master); app_user (the framework's user
records) is entity data too.

A column declared NOT NULL that holds empty texts stops the script with the
list of such columns: NULL is not allowed there, so the data needs a
decision first (nothing is written). After writing, the script checks its
own result (no empty text left in the tables it covers).

"Already applied" and "predecessor present" are checked by number: the
previous script of this side (the highest lower number in this folder,
how-to "Rules for a new script"). The ledger row is written in the same
transaction; the version comes from the file name.
"""
import hashlib
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'empty_texts_to_null'

# not entity data (RN3.3): the configuration and the migration ledger
NOT_ENTITY_DATA = {'app_config_type', 'app_config_object', 'db_migration'}
EXAMPLES = 3  # row ids shown per column in the report

SCRIPT = re.compile(r'^[VA][0-9]{4}__[A-Za-z0-9_]+\.(sql|py)$')


class Stop(Exception):
    pass


def applied(conn, number):
    return conn.execute('SELECT 1 FROM db_migration WHERE substr(version, 2) = ?',
                        (f'{number:04d}',)).fetchone() is not None


def predecessor(n):
    """The previous script of this script's side: the highest lower number in its own folder."""
    here = os.path.dirname(os.path.abspath(__file__))
    lower = [int(f[1:5]) for f in os.listdir(here) if SCRIPT.match(f) and int(f[1:5]) < n]
    return max(lower, default=None)


def q(name):
    """An SQL identifier in double quotes."""
    return '"' + name.replace('"', '""') + '"'


def entity_tables(conn):
    rows = conn.execute("SELECT name FROM sqlite_master WHERE type = 'table'"
                        " AND name NOT LIKE 'sqlite_%' ORDER BY name").fetchall()
    return [name for (name,) in rows if name not in NOT_ENTITY_DATA]


def empty_columns(conn):
    """(table, column, not null, count) of every entity data column holding empty texts."""
    found = []
    for table in entity_tables(conn):
        for _cid, column, _type, notnull, _default, _pk in conn.execute(f'PRAGMA table_info({q(table)})').fetchall():
            n = conn.execute(f"SELECT COUNT(*) FROM {q(table)}"
                             f" WHERE typeof({q(column)}) = 'text' AND {q(column)} = ''").fetchone()[0]
            if n:
                found.append((table, column, bool(notnull), n))
    return found


def examples(conn, table, column):
    try:
        ids = conn.execute(f"SELECT rowid FROM {q(table)} WHERE typeof({q(column)}) = 'text'"
                           f" AND {q(column)} = '' ORDER BY rowid LIMIT {EXAMPLES}").fetchall()
        return ', '.join(str(i) for (i,) in ids)
    except sqlite3.OperationalError:  # a WITHOUT ROWID table
        return '-'


def migrate(conn, report):
    found = empty_columns(conn)
    refused = [f'{t}.{c} ({n})' for t, c, notnull, n in found if notnull]
    if refused:
        raise Stop('empty texts in NOT NULL columns (NULL not allowed there; decide first): ' + ', '.join(refused))
    total = 0
    for table, column, _notnull, n in found:
        report.append(f'{table}.{column}: {n} empty texts -> NULL (row ids {examples(conn, table, column)})')
        conn.execute(f"UPDATE {q(table)} SET {q(column)} = NULL"
                     f" WHERE typeof({q(column)}) = 'text' AND {q(column)} = ''")
        total += n
    left = empty_columns(conn)  # own result
    if left:
        raise Stop('empty texts left after writing: ' + ', '.join(f'{t}.{c} ({n})' for t, c, _, n in left))
    report.append(f'{total} empty texts set to NULL in {len(found)} columns'
                  f' ({len(entity_tables(conn))} entity data tables checked; texts of blanks kept)')


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 1
    path, dry = argv[1], '--dry-run' in argv[2:]
    conn = sqlite3.connect(path, isolation_level=None)
    n = int(VERSION[1:])
    if applied(conn, n) and not dry:
        raise Stop(f'{n:04d} is already in the ledger of {path}')
    p = predecessor(n)
    if p is not None and not applied(conn, p):
        raise Stop(f'needs {p:04d}')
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
