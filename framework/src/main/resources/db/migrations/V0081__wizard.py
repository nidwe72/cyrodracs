#!/usr/bin/env python3
# side: framework
"""V0081 Wizard of Steps (renderables.md RN10, RN15.16 "3-11 built", phase
3-11, 2026-12-30; parley P23 A, P120 A, P136 A; formDesigner.md DS4.10,
FD14 A).

  python3 V0081__wizard.py <db> [--dry-run]

Only type rows (descriptors = rows, P57 A); no configuration row is written,
so every form and view looks as before (the demo's newEventWizard and the
Events list's "+ Add" are written in the demo dump itself, not here):

- Wizard (a piece of the general children relation, like Tabs) with its
  summary flag (WizardSummary, default on: the last step starts with a
  summary of the earlier ones), the form the new record opens in after
  Finish (WizardAfterFinish, a form's code) and its reload entries
  (WizardReloadOnChangeOf), holding Step pieces (children);
- Step (a piece) with its plain label (StepLabel, as a Tab's, FD40 A), its
  reload entries (StepReloadOnChangeOf) and its content slot StepContent (a
  single child without a legacy place, like the Tab's content);
- the form a list view's "+ Add" opens (ViewNodeAddFormRef, under ViewNode;
  none: the view's form, as before). ViewNode is an older kind the metamodel
  does not describe yet, so its row stands in LEGACY_ROWS.

The visibility rule of Wizard and Step is the shared VisibilityRule (no
row). A row that exists with the same values is passed; one with other
values stops the script. "Already applied" and "predecessor present" are
checked by number (the previous script of this side, how-to "Rules for a new
script"). The ledger row is written in the same transaction.
"""
import hashlib
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'wizard'

# (code, parent code, field_name, is_collection, is_enum, java_type), as TypeRowView gives them.
ROWS = [
    ('Wizard',                 None,     'children',         1, 0, 'sciens.cyrodracs.form.Wizard'),
    ('WizardSummary',          'Wizard', 'summary',          0, 0, 'java.lang.Boolean'),
    ('WizardAfterFinish',      'Wizard', 'afterFinish',      0, 0, 'java.lang.String'),
    ('WizardReloadOnChangeOf', 'Wizard', 'reloadOnChangeOf', 1, 0, 'java.lang.String'),
    ('Step',                   None,     'children',         1, 0, 'sciens.cyrodracs.form.Step'),
    ('StepLabel',              'Step',   'label',            0, 0, 'java.lang.String'),
    ('StepReloadOnChangeOf',   'Step',   'reloadOnChangeOf', 1, 0, 'java.lang.String'),
    ('StepContent',            None,     'content',          0, 0, 'sciens.cyrodracs.form.StepContent'),
]

# Rows of older kinds the metamodel does not describe (yet), same shape.
LEGACY_ROWS = [
    ('ViewNodeAddFormRef',     'ViewNode', 'addFormRef',     0, 0, 'java.lang.String'),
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
    for code, parent, field, coll, enum, java in ROWS + LEGACY_ROWS:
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
    report.append(f'type rows: {added} added ({len(ROWS) + len(LEGACY_ROWS) - added} present)')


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
