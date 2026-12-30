#!/usr/bin/env python3
# side: framework
"""V0078 The Table's slots and flags, Each shown as a table (renderables.md
RN2.4, RN2.8, RN15.16 "3-8 built", phase 3-8, 2026-12-30; parley P18 A,
P28 A, P32 A, P41 A, P120 A).

  python3 V0078__table_slots_and_each_table.py <db> [--dry-run]

Only type rows (descriptors = rows, P57 A); no configuration row is written,
so every table and every Each looks as before:

- the Table's five slots (single children without a legacy place, like the
  form's slots): TableTitle (title), TableActions (actions), TableRowActions
  (rowActions), TableEmpty (empty), TableFooter (footer);
- the Table's flags allowEdit (TableAllowEdit) and allowDelete
  (TableAllowDelete), both on by default (Add keeps GridAllowAdd);
- the columns of an Each shown as a table: the Table's column record
  (sciens.cyrodracs.appconfig.TableColumn) in the relation columns of Each
  with the codes EachColumn, EachColumnKey, EachColumnHeader,
  EachColumnRendererRef and EachColumnRestrictByVisibleRows (the record's
  filter flag; an Each has no filter, so it has no effect there).

The new enum values (ActionType ADD and EDIT, EachShowAs table) need no row.
A row that exists with the same values is passed; one with other values stops
the script. "Already applied" and "predecessor present" are checked by number
(the previous script of this side, how-to "Rules for a new script"). The
ledger row is written in the same transaction.
"""
import hashlib
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'table_slots_and_each_table'

# (code, parent code, field_name, is_collection, is_enum, java_type), as TypeRowView gives them.
ROWS = [
    ('TableTitle',                      None,         'title',             0, 0, 'sciens.cyrodracs.form.TableTitle'),
    ('TableActions',                    None,         'actions',           0, 0, 'sciens.cyrodracs.form.TableActions'),
    ('TableRowActions',                 None,         'rowActions',        0, 0, 'sciens.cyrodracs.form.TableRowActions'),
    ('TableEmpty',                      None,         'empty',             0, 0, 'sciens.cyrodracs.form.TableEmpty'),
    ('TableFooter',                     None,         'footer',            0, 0, 'sciens.cyrodracs.form.TableFooter'),
    ('TableAllowEdit',                  'Table',      'allowEdit',         0, 0, 'java.lang.Boolean'),
    ('TableAllowDelete',                'Table',      'allowDelete',       0, 0, 'java.lang.Boolean'),
    ('EachColumn',                      'Each',       'columns',           1, 0, 'sciens.cyrodracs.appconfig.TableColumn'),
    ('EachColumnKey',                   'EachColumn', 'key',               0, 0, 'java.lang.String'),
    ('EachColumnHeader',                'EachColumn', 'header',            0, 0, 'java.lang.String'),
    ('EachColumnRendererRef',           'EachColumn', 'entityRendererRef', 0, 0, 'java.lang.String'),
    ('EachColumnRestrictByVisibleRows', 'EachColumn', 'restrictByVisibleRows', 0, 0, 'java.lang.Boolean'),
]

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


def stored_row(conn, code):
    """The stored type row as a ROWS tuple, or None."""
    row = conn.execute(
        'SELECT t.code, p.code, t.field_name, t.is_collection, t.is_enum, t.java_type'
        ' FROM app_config_type t LEFT JOIN app_config_type p ON p.id = t.parent_type_id'
        ' WHERE t.code = ?', (code,)).fetchall()
    if len(row) > 1:
        raise Stop(f'type {code} exists {len(row)} times')
    if not row:
        return None
    c, parent, field, coll, enum, java = row[0]
    return (c, parent, field, int(bool(coll)), int(bool(enum)), java)


def type_id(conn, code):
    rows = conn.execute('SELECT id FROM app_config_type WHERE code = ?', (code,)).fetchall()
    if len(rows) != 1:
        raise Stop(f'needs exactly one type row {code}, found {len(rows)}')
    return rows[0][0]


def add_types(conn, report):
    added = 0
    for code, parent, field, coll, enum, java in ROWS:
        have = stored_row(conn, code)
        want = (code, parent, field, coll, enum, java)
        if have == want:
            continue
        if have is not None:
            raise Stop(f'type {code} exists as {have}, expected {want}')
        conn.execute('INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type,'
                     ' parent_type_id) VALUES (?, ?, ?, ?, ?, ?)',
                     (code, coll, enum, field, java, None if parent is None else type_id(conn, parent)))
        added += 1
    report.append(f'type rows: {added} added ({len(ROWS) - added} present)')


def migrate(conn, report):
    add_types(conn, report)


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
