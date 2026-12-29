#!/usr/bin/env python3
# side: framework
"""V0073 Forms become trees: the type rows of the form kinds move to their
place and the stored forms are converted (renderables.md RN15.6, RN15.2,
phase 3-2, 2026-12-29; metamodel.md MM4, MM7; parley P91 A, P110 A, P112 A,
P106 A).

  python3 V0073__forms_to_trees.py <db> [--dry-run]

1. Type rows (descriptors = rows, P57 A): the rows of the form kinds become
   what the descriptors give (sciens.cyrodracs.metamodel.TypeRowView of the
   production registry, which describes the form kinds from this script on):
   - DataFormElement (the Input): parent none, field_name children (a piece
     of the content slot), Java type sciens.cyrodracs.form.Input;
   - DataFormElementType: field_name type -> editor; DataBinding:
     dataBinding -> binding (the Input's property names, RN15.2);
   - GridDataFormRef, GridAllowAdd, ParentReference, GridTableColumn: parent
     Table (the GRID element is a Table now).
   Rows are changed by code, never by parent alone. VisibilityRule keeps its
   row: the descriptors keep its legacy place (DataFormElement). The leftover
   photracs row ReloadOnChange (no object uses it) is deleted where it exists;
   VisibilityOperator and VisibilityCompareValue stay (RN15.2). A row that is
   neither the old nor the new value stops the script. Every row of ROWS
   (the type rows of the form kinds, the 8 new ones of V0072 included) is
   checked after writing.
2. The data, per form (DataForm row):
   - one FormContent row <form>_content under the form (no position: a
     single child); its id is the next free one below the test range
     (100000) for a form below it, else the next free one above;
   - every DataFormElement row of the form moves under it, in its stored
     order (position NULL last, then id), numbered 1..n (positions per form);
   - an element of type GRID becomes a Table: its row keeps id, code and
     position and gets the type Table; its rows Editable, EntityProviderRef,
     ReloadOnChangeOf get TableEditable, TableEntityProviderRef,
     TableReloadOnChangeOf; its DataFormElementType row GRID is deleted;
   - a Table's columns (GridTableColumn) without a position get the next
     ones behind the positioned columns, in id order (their read order).
   A form that has a FormContent row already is a tree form and is left as
   it is (it may hold no element directly). Rows under an element that its
   new kind does not hold stop the script (nothing is dropped silently).
   After writing, the script checks its own result: no element or Table
   directly under a form, one content slot per form, no GRID type row, no
   old property code under a Table, every element and column positioned.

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
NAME = 'forms_to_trees'

# (code, parent code, field_name, is_collection, is_enum, java_type): the type
# rows of the form kinds after this script, as TypeRowView of the production
# registry gives them (framework phase 3-2) without the rows of the kinds that
# were in production before (TypeRowViewTest compares).
ROWS = [
    ('DataForm',                              'AppConfig',       'dataForms',             1, 0, 'sciens.cyrodracs.appconfig.DataForm'),
    ('DataFormEntityType',                    'DataForm',        'entity',                0, 1, 'java.lang.String'),
    ('DataFormLabel',                         'DataForm',        'label',                 0, 0, 'java.lang.String'),
    ('FormTitle',                             None,              'title',                 0, 0, 'sciens.cyrodracs.form.FormTitle'),
    ('FormContent',                           None,              'content',               0, 0, 'sciens.cyrodracs.form.FormContent'),
    ('FormMessage',                           None,              'message',               0, 0, 'sciens.cyrodracs.form.FormMessage'),
    ('FormActions',                           None,              'actions',               0, 0, 'sciens.cyrodracs.form.FormActions'),
    ('DataFormElement',                       None,              'children',              1, 0, 'sciens.cyrodracs.form.Input'),
    ('DataFormElementType',                   'DataFormElement', 'editor',                0, 1, 'sciens.cyrodracs.appconfig.DataFormElementType'),
    ('DataBinding',                           'DataFormElement', 'binding',               0, 0, 'java.lang.String'),
    ('Mandatory',                             'DataFormElement', 'mandatory',             0, 0, 'java.lang.Boolean'),
    ('Editable',                              'DataFormElement', 'editable',              0, 0, 'java.lang.Boolean'),
    ('EntityProviderRef',                     'DataFormElement', 'entityProviderRef',     0, 0, 'java.lang.String'),
    ('EntityRendererRef',                     'DataFormElement', 'entityRendererRef',     0, 0, 'java.lang.String'),
    ('ReloadOnChangeOf',                      'DataFormElement', 'reloadOnChangeOf',      1, 0, 'java.lang.String'),
    ('DisplayTone',                           'DataFormElement', 'tone',                  0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('Table',                                 None,              'children',              1, 0, 'sciens.cyrodracs.form.Table'),
    ('TableEntityProviderRef',                'Table',           'entityProviderRef',     0, 0, 'java.lang.String'),
    ('TableEditable',                         'Table',           'editable',              0, 0, 'java.lang.Boolean'),
    ('TableReloadOnChangeOf',                 'Table',           'reloadOnChangeOf',      1, 0, 'java.lang.String'),
    ('GridDataFormRef',                       'Table',           'dataFormRef',           0, 0, 'java.lang.String'),
    ('GridAllowAdd',                          'Table',           'allowAdd',              0, 0, 'java.lang.Boolean'),
    ('ParentReference',                       'Table',           'parentReference',       0, 0, 'java.lang.String'),
    ('GridTableColumn',                       'Table',           'tableColumns',          1, 0, 'sciens.cyrodracs.appconfig.TableColumn'),
    ('GridTableColumnKey',                    'GridTableColumn', 'key',                   0, 0, 'java.lang.String'),
    ('GridTableColumnHeader',                 'GridTableColumn', 'header',                0, 0, 'java.lang.String'),
    ('GridTableColumnRendererRef',            'GridTableColumn', 'entityRendererRef',     0, 0, 'java.lang.String'),
    ('GridTableColumnRestrictByVisibleRows',  'GridTableColumn', 'restrictByVisibleRows', 0, 0, 'java.lang.Boolean'),
    ('ValidityRule',                          'DataFormElement', 'validityRule',          0, 0, 'sciens.cyrodracs.appconfig.ValidityRule'),
    ('ValidityExpressionRef',                 'ValidityRule',    'expressionRef',         0, 0, 'java.lang.String'),
    ('EditabilityRule',                       'DataFormElement', 'editabilityRule',       0, 0, 'sciens.cyrodracs.appconfig.EditabilityRule'),
    ('EditabilityExpressionRef',              'EditabilityRule', 'expressionRef',         0, 0, 'java.lang.String'),
    ('ContextBinding',                        'DataFormElement', 'contextBindings',       1, 0, 'sciens.cyrodracs.appconfig.ContextBinding'),
    ('ContextBindingTarget',                  'ContextBinding',  'target',                0, 0, 'java.lang.String'),
    ('ContextBindingSource',                  'ContextBinding',  'source',                0, 0, 'java.lang.String'),
    ('TableColumn',                           'ViewNode',        'tableColumns',          1, 0, 'sciens.cyrodracs.appconfig.TableColumn'),
    ('TableColumnKey',                        'TableColumn',     'key',                   0, 0, 'java.lang.String'),
    ('TableColumnHeader',                     'TableColumn',     'header',                0, 0, 'java.lang.String'),
    ('TableColumnRendererRef',                'TableColumn',     'entityRendererRef',     0, 0, 'java.lang.String'),
    ('TableColumnRestrictByVisibleRows',      'TableColumn',     'restrictByVisibleRows', 0, 0, 'java.lang.Boolean'),
]

# The rows that change: code -> (old row, new row); everything else in ROWS must already be as wanted.
MOVES = {
    'DataFormElement':     ('DataForm', 'elements', 1, 0, 'sciens.cyrodracs.appconfig.DataFormElement'),
    'DataFormElementType': ('DataFormElement', 'type', 0, 1, 'sciens.cyrodracs.appconfig.DataFormElementType'),
    'DataBinding':         ('DataFormElement', 'dataBinding', 0, 0, 'java.lang.String'),
    'GridDataFormRef':     ('DataFormElement', 'dataFormRef', 0, 0, 'java.lang.String'),
    'GridAllowAdd':        ('DataFormElement', 'allowAdd', 0, 0, 'java.lang.Boolean'),
    'ParentReference':     ('DataFormElement', 'parentReference', 0, 0, 'java.lang.String'),
    'GridTableColumn':     ('DataFormElement', 'tableColumns', 1, 0, 'sciens.cyrodracs.appconfig.TableColumn'),
}

# The leftover type row (photracs only): deleted where it exists and no object uses it.
LEFTOVER = ('ReloadOnChange', 'DataFormElement', 'reloadOnChange', 0, 0, 'java.lang.Boolean')

# A GRID's rows that get the Table's codes.
RETYPE = {'Editable': 'TableEditable', 'EntityProviderRef': 'TableEntityProviderRef',
          'ReloadOnChangeOf': 'TableReloadOnChangeOf'}

# The rows each kind holds (the descriptors' properties and children; the loader refuses others).
INPUT_CHILDREN = {'DataFormElementType', 'DataBinding', 'Mandatory', 'Editable', 'EntityProviderRef',
                  'EntityRendererRef', 'ReloadOnChangeOf', 'DisplayTone', 'VisibilityRule', 'ValidityRule',
                  'EditabilityRule'}
TABLE_CHILDREN = {'TableEntityProviderRef', 'TableEditable', 'TableReloadOnChangeOf', 'GridDataFormRef',
                  'GridAllowAdd', 'ParentReference', 'GridTableColumn', 'VisibilityRule', 'ContextBinding'}
# a GRID's rows before the conversion: the Table's, under their old codes, and the GRID type row
GRID_CHILDREN = (TABLE_CHILDREN - set(RETYPE.values())) | set(RETYPE) | {'DataFormElementType'}

TEST_IDS = 100000  # test configurations write ids from here (test-config.sql); dumps refuse them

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


def move_types(conn, report):
    wanted = {r[0]: r for r in ROWS}
    moved = checked = 0
    for code, old in MOVES.items():
        want = wanted[code]
        have = stored_row(conn, code)
        if have == want:
            checked += 1
            continue
        if have != (code,) + old:
            raise Stop(f'type {code} is neither the old row {(code,) + old} nor the new {want}: found {have}')
        parent_id = None if want[1] is None else type_id(conn, want[1])
        conn.execute('UPDATE app_config_type SET parent_type_id = ?, field_name = ?, is_collection = ?,'
                     ' is_enum = ?, java_type = ? WHERE code = ?', (parent_id, want[2], want[3], want[4],
                                                                   want[5], code))
        moved += 1
    report.append(f'type rows: {moved} moved ({", ".join(MOVES)}), {checked} already in place')
    have = stored_row(conn, LEFTOVER[0])
    if have is None:
        report.append(f'leftover type row {LEFTOVER[0]}: not present')
    elif have != LEFTOVER:
        raise Stop(f'type {LEFTOVER[0]} is not the leftover row {LEFTOVER}: found {have}')
    else:
        tid = type_id(conn, LEFTOVER[0])
        used = conn.execute('SELECT count(*) FROM app_config_object WHERE type_id = ?', (tid,)).fetchone()[0]
        if used:
            report.append(f'leftover type row {LEFTOVER[0]}: kept, {used} objects use it')
        else:
            conn.execute('DELETE FROM app_config_type WHERE id = ?', (tid,))
            report.append(f'leftover type row {LEFTOVER[0]} (id {tid}): deleted')


def check_types(conn):
    for want in ROWS:  # own result: descriptors = rows
        have = stored_row(conn, want[0])
        if have != want:
            raise Stop(f'type {want[0]} is not as expected after writing: expected {want}, found {have}')


class Rows:
    """The configuration rows with their type codes, read once and kept up to date while converting."""

    def __init__(self, conn):
        self.conn = conn
        self.code_of = dict(conn.execute('SELECT id, code FROM app_config_type'))
        self.rows = {}
        self.children = {}
        for oid, code, enum, parent, tid, pos in conn.execute(
                'SELECT id, code, enum_value, parent_object_id, type_id, position FROM app_config_object'):
            self.rows[oid] = {'id': oid, 'code': code, 'enum': enum, 'parent': parent,
                              'type': self.code_of.get(tid), 'position': pos}
            self.children.setdefault(parent, []).append(oid)

    def kids(self, parent, type_code=None):
        out = [self.rows[i] for i in self.children.get(parent, [])]
        if type_code is not None:
            out = [r for r in out if r['type'] == type_code]
        # sibling order (P67 A): position, NULL last, then id
        return sorted(out, key=lambda r: (r['position'] is None, r['position'] or 0, r['id']))

    def next_id(self, test):
        ids = [i for i in self.rows if (i >= TEST_IDS) == test]
        return max(ids, default=TEST_IDS - 1 if test else 0) + 1


def convert(conn, report):
    rows = Rows(conn)
    t = {c: type_id(conn, c) for c in ('FormContent', 'Table', *RETYPE.values())}
    forms = [r for r in rows.rows.values() if r['type'] == 'DataForm']
    contents = elements = tables = deleted = columns = 0
    retyped = {c: 0 for c in RETYPE}
    trees = 0
    for form in sorted(forms, key=lambda r: r['id']):
        slots = rows.kids(form['id'], 'FormContent')
        fields = rows.kids(form['id'], 'DataFormElement') + rows.kids(form['id'], 'Table')
        if slots:
            if fields:
                raise Stop(f"form {form['code']} (row {form['id']}) has a content slot and fields beside it")
            trees += 1
            continue
        test = form['id'] >= TEST_IDS
        cid = rows.next_id(test)
        code = f"{form['code']}_content"
        conn.execute('INSERT INTO app_config_object (id, code, enum_value, parent_object_id, type_id, position)'
                     ' VALUES (?, ?, NULL, ?, ?, NULL)', (cid, code, form['id'], t['FormContent']))
        rows.rows[cid] = {'id': cid, 'code': code, 'enum': None, 'parent': form['id'], 'type': 'FormContent',
                          'position': None}
        rows.children.setdefault(form['id'], []).append(cid)
        contents += 1
        for position, el in enumerate(fields, start=1):
            conn.execute('UPDATE app_config_object SET parent_object_id = ?, position = ? WHERE id = ?',
                         (cid, position, el['id']))
            elements += 1
            kids = rows.kids(el['id'])
            type_rows = [k for k in kids if k['type'] == 'DataFormElementType']
            if len(type_rows) > 1:
                raise Stop(f"element {el['code']} (row {el['id']}) of form {form['code']} has "
                           f"{len(type_rows)} type rows")
            if not type_rows or type_rows[0]['enum'] != 'GRID':
                odd = sorted({k['type'] for k in kids} - INPUT_CHILDREN)
                if odd:
                    raise Stop(f"element {el['code']} (row {el['id']}) of form {form['code']} holds rows an"
                               f" Input does not hold: {odd}")
                continue
            odd = sorted({k['type'] for k in kids} - GRID_CHILDREN)
            if odd:
                raise Stop(f"GRID {el['code']} (row {el['id']}) of form {form['code']} holds rows a Table"
                           f" does not hold: {odd}")
            conn.execute('UPDATE app_config_object SET type_id = ? WHERE id = ?', (t['Table'], el['id']))
            tables += 1
            conn.execute('DELETE FROM app_config_object WHERE id = ?', (type_rows[0]['id'],))
            deleted += 1
            for k in kids:
                if k['type'] in RETYPE:
                    conn.execute('UPDATE app_config_object SET type_id = ? WHERE id = ?',
                                 (t[RETYPE[k['type']]], k['id']))
                    retyped[k['type']] += 1
            cols = rows.kids(el['id'], 'GridTableColumn')
            last = max((c['position'] for c in cols if c['position'] is not None), default=0)
            for c in sorted((c for c in cols if c['position'] is None), key=lambda c: c['id']):
                last += 1
                conn.execute('UPDATE app_config_object SET position = ? WHERE id = ?', (last, c['id']))
                columns += 1
    report.append(f'forms: {len(forms)} ({trees} already trees); {contents} FormContent rows added;'
                  f' {elements} elements moved into them and numbered')
    report.append(f'GRID elements: {tables} became Tables; {sum(retyped.values())} rows retyped ('
                  + ', '.join(f'{c} {n}' for c, n in retyped.items()) + f'); {deleted} GRID type rows deleted;'
                  f' {columns} columns numbered')


def check_data(conn):
    def count(sql):
        return conn.execute(sql).fetchone()[0]
    of = ('SELECT count(*) FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id'
          ' JOIN app_config_object p ON p.id = o.parent_object_id JOIN app_config_type pt ON pt.id = p.type_id ')
    checks = [
        (of + "WHERE t.code IN ('DataFormElement', 'Table') AND pt.code <> 'FormContent'",
         'elements or Tables outside a content slot'),
        ("SELECT count(*) FROM app_config_object f JOIN app_config_type ft ON ft.id = f.type_id"
         " WHERE ft.code = 'DataForm' AND (SELECT count(*) FROM app_config_object c JOIN app_config_type ct"
         " ON ct.id = c.type_id WHERE c.parent_object_id = f.id AND ct.code = 'FormContent') <> 1",
         'forms without exactly one content slot'),
        (of + "WHERE t.code = 'DataFormElementType' AND o.enum_value = 'GRID'", 'GRID type rows left'),
        (of + "WHERE pt.code = 'Table' AND t.code IN ('Editable', 'EntityProviderRef', 'ReloadOnChangeOf',"
         " 'DataFormElementType')", 'old codes under a Table'),
        (of + "WHERE t.code IN ('DataFormElement', 'Table', 'GridTableColumn') AND o.position IS NULL",
         'elements, Tables or columns without a position'),
    ]
    for sql, what in checks:
        n = count(sql)
        if n:
            raise Stop(f'not as expected after writing: {n} {what}')


def migrate(conn, report):
    move_types(conn, report)
    check_types(conn)
    convert(conn, report)
    check_data(conn)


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
