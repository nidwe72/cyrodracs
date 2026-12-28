#!/usr/bin/env python3
# side: framework
"""V0069 Renderer types and the position column (renderables.md step 1a,
phase 1a-0, 2026-12-28; RN5, RN11; metamodel.md MM4, MM7; parley P57 A,
P66 A, P67 A).

  python3 V0069__renderer_types_and_position.py <db> [--dry-run]

Two changes, one transaction:

1. app_config_object gets the nullable integer column `position`: a row's
   place among its siblings. Positions are written in today's id order for
   the rows that are members of a list (their type has is_collection = 1),
   numbered 1, 2, 3 ... per parent across all such rows of that parent;
   single values (is_collection = 0) and the root keep NULL. The backend
   sorts siblings by position, NULL last, then by id (P67 A), so every list
   keeps exactly the order it had.
2. The type rows of the renderer kinds of step 1a (Text, Field, Literal,
   Range, OptionalGroup and their properties) and the path form of the
   shared VisibilityRule (VisibilityRulePath, VisibilityRuleNegate), exactly
   as the descriptors produce them (sciens.cyrodracs.metamodel.TypeRowView
   with the kinds registered; generated from the view, P57 A: "descriptors =
   rows"). The renderer kinds have no parent type (they may hang under many
   parents, MM4) and field_name `children`, the relation they usually sit in
   (the EntityRenderer's and the OptionalGroup's ordered relation
   `children`, which has no type row of its own). VisibilityRule and
   VisibilityExpressionRef exist already: they are only checked.

A type row that exists with other values stops the script (the descriptors
are the truth; nothing is overwritten). So does a column `position` that
exists already with values in it. After writing, the script checks its own
result (every row of ROWS present and equal).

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
NAME = 'renderer_types_and_position'

# (code, parent code, field_name, is_collection, is_enum, java_type), parents first:
# TypeRowView.lines(registry) of the kinds Text, Field, Literal, Range,
# OptionalGroup and VisibilityRule (framework 1a-0).
ROWS = [
    ('Text',                    None,                'children',       1, 0, 'sciens.cyrodracs.renderer.Text'),
    ('TextWords',               'Text',              'words',          0, 0, 'java.lang.String'),
    ('Field',                   None,                'children',       1, 0, 'sciens.cyrodracs.renderer.Field'),
    ('FieldPath',               'Field',             'path',           0, 0, 'java.lang.String'),
    ('FieldFormat',             'Field',             'format',         0, 1, 'sciens.cyrodracs.renderer.format.Format'),
    ('FieldPattern',            'Field',             'pattern',        0, 0, 'java.lang.String'),
    ('FieldDigits',             'Field',             'digits',         0, 0, 'java.lang.Integer'),
    ('FieldCurrency',           'Field',             'currency',       0, 0, 'java.lang.String'),
    ('FieldCurrencyPath',       'Field',             'currencyPath',   0, 0, 'java.lang.String'),
    ('FieldStyle',              'Field',             'style',          0, 1, 'sciens.cyrodracs.renderer.format.DateStyle'),
    ('FieldSeconds',            'Field',             'seconds',        0, 0, 'java.lang.Boolean'),
    ('FieldYesWord',            'Field',             'yesWord',        0, 0, 'java.lang.String'),
    ('FieldNoWord',             'Field',             'noWord',         0, 0, 'java.lang.String'),
    ('FieldCheckMark',          'Field',             'checkMark',      0, 0, 'java.lang.Boolean'),
    ('Literal',                 None,                'children',       1, 0, 'sciens.cyrodracs.renderer.Literal'),
    ('LiteralValue',            'Literal',           'value',          0, 0, 'java.lang.String'),
    ('Range',                   None,                'children',       1, 0, 'sciens.cyrodracs.renderer.Range'),
    ('RangePath',               'Range',             'path',           0, 0, 'java.lang.String'),
    ('RangeFormat',             'Range',             'format',         0, 1, 'sciens.cyrodracs.renderer.format.Format'),
    ('RangePattern',            'Range',             'pattern',        0, 0, 'java.lang.String'),
    ('RangeDigits',             'Range',             'digits',         0, 0, 'java.lang.Integer'),
    ('RangeCurrency',           'Range',             'currency',       0, 0, 'java.lang.String'),
    ('RangeCurrencyPath',       'Range',             'currencyPath',   0, 0, 'java.lang.String'),
    ('RangeStyle',              'Range',             'style',          0, 1, 'sciens.cyrodracs.renderer.format.DateStyle'),
    ('RangeSeconds',            'Range',             'seconds',        0, 0, 'java.lang.Boolean'),
    ('RangeYesWord',            'Range',             'yesWord',        0, 0, 'java.lang.String'),
    ('RangeNoWord',             'Range',             'noWord',         0, 0, 'java.lang.String'),
    ('RangeCheckMark',          'Range',             'checkMark',      0, 0, 'java.lang.Boolean'),
    ('RangeToPath',             'Range',             'toPath',         0, 0, 'java.lang.String'),
    ('RangeSeparator',          'Range',             'separator',      0, 0, 'java.lang.String'),
    ('RangeOpenEndWord',        'Range',             'openEndWord',    0, 0, 'java.lang.String'),
    ('OptionalGroup',           None,                'children',       1, 0, 'sciens.cyrodracs.renderer.OptionalGroup'),
    ('VisibilityRule',          'DataFormElement',   'visibilityRule', 0, 0, 'sciens.cyrodracs.appconfig.VisibilityRule'),
    ('VisibilityExpressionRef', 'VisibilityRule',    'expressionRef',  0, 0, 'java.lang.String'),
    ('VisibilityRulePath',      'VisibilityRule',    'path',           0, 0, 'java.lang.String'),
    ('VisibilityRuleNegate',    'VisibilityRule',    'negate',         0, 0, 'java.lang.Boolean'),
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


def add_position(conn, report):
    columns = [r[1] for r in conn.execute('PRAGMA table_info(app_config_object)')]
    if 'position' in columns:
        used = conn.execute('SELECT COUNT(*) FROM app_config_object WHERE position IS NOT NULL').fetchone()[0]
        if used:
            raise Stop(f'app_config_object has a column position with {used} values already')
        report.append('column position exists already (empty)')
    else:
        conn.execute('ALTER TABLE app_config_object ADD COLUMN position INTEGER')
        report.append('added column app_config_object.position')
    # list members (is_collection = 1) numbered per parent in id order
    conn.execute(
        'UPDATE app_config_object AS o SET position = ('
        ' SELECT COUNT(*) FROM app_config_object s JOIN app_config_type st ON st.id = s.type_id'
        ' WHERE s.parent_object_id = o.parent_object_id AND st.is_collection = 1 AND s.id <= o.id)'
        ' WHERE o.parent_object_id IS NOT NULL'
        ' AND o.type_id IN (SELECT id FROM app_config_type WHERE is_collection = 1)')
    written = conn.execute('SELECT COUNT(*) FROM app_config_object WHERE position IS NOT NULL').fetchone()[0]
    parents = conn.execute('SELECT COUNT(DISTINCT parent_object_id) FROM app_config_object'
                           ' WHERE position IS NOT NULL').fetchone()[0]
    report.append(f'positions written: {written} rows under {parents} parents (id order)')


def add_types(conn, report):
    added = checked = 0
    for want in ROWS:
        code, parent, field, coll, enum, java = want
        have = stored_row(conn, code)
        if have is not None:
            if have != want:
                raise Stop(f'type {code} differs from the descriptors: expected {want}, found {have}')
            checked += 1
            continue
        parent_id = None
        if parent is not None:
            p = conn.execute('SELECT id FROM app_config_type WHERE code = ?', (parent,)).fetchall()
            if len(p) != 1:
                raise Stop(f'type {code} needs exactly one parent type {parent}, found {len(p)}')
            parent_id = p[0][0]
        conn.execute('INSERT INTO app_config_type (code, is_collection, is_enum, field_name, java_type,'
                     ' parent_type_id) VALUES (?, ?, ?, ?, ?, ?)', (code, coll, enum, field, java, parent_id))
        added += 1
    for want in ROWS:  # own result: descriptors = rows
        if stored_row(conn, want[0]) != want:
            raise Stop(f'type {want[0]} is not as expected after writing')
    report.append(f'type rows: {added} added, {checked} present and equal ({len(ROWS)} rows = descriptors)')


def migrate(conn, report):
    add_position(conn, report)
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
