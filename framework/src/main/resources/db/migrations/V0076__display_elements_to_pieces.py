#!/usr/bin/env python3
# side: framework
"""V0076 Display elements become pieces; the containers Group and Box get
reload entries (renderables.md RN15.13, RN10, RN3.4, phase 3-6,
2026-12-30; parley P108 A, P133 A).

  python3 V0076__display_elements_to_pieces.py <db> [--dry-run]

1. Type rows (descriptors = rows, P57 A): GroupReloadOnChangeOf and
   BoxReloadOnChangeOf, the property reloadOnChangeOf (a list of field
   codes) of the kinds Group and Box, which hold input fields in a form from
   3-6 on (a hidden container hides and saves empty everything inside it).
   A row that exists with other values stops the script.
2. The data: every Input (kind DataFormElement) whose editor is one of the
   five display types becomes a renderer piece, by its editor type, not by
   the demo's codes (formDesigner.md DS4.5). The row keeps its id, code,
   position and parent; its look stays (old = new, P133 A): the label the
   web app showed above it (the Input's label, else its code) becomes
   - BADGE, CHIP, STATUS_DOT: a Badge, Chip, StatusDot whose path is the
     binding (else the code), with the hint label (LayoutHints
     <code>_hints, LayoutHintsLabel); the tone stays (BadgeTone …);
   - ALERT: an Alert with the tone, the title <code>_title holding a Literal
     <code>_label with the label, the content <code>_content holding a Field
     <code>_value on the binding (an Alert whose content draws nothing is
     not drawn, as before);
   - CARD: a Group (frame card, the default), its tone if any (GroupTone),
     the title and content as for the Alert.
   The rows DataFormElementType, DataBinding, DataFormElementLabel,
   Editable and Mandatory go (a display element was never written); the
   visibility rule stays (every piece takes one). Any other row under such
   an Input (a provider, a renderer, reload entries, validity or
   editability rules) stops the script: nothing is dropped silently. New
   rows take the next free ids below the test range (100000), above it for
   an Input above it. After writing, no Input with a display editor is left.

"Already applied" and "predecessor present" are checked by number (the
previous script of this side, how-to "Rules for a new script"). The ledger
row is written in the same transaction.
"""
import hashlib
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'display_elements_to_pieces'

# (code, parent code, field_name, is_collection, is_enum, java_type), as TypeRowView gives them.
ROWS = [
    ('GroupReloadOnChangeOf', 'Group', 'reloadOnChangeOf', 1, 0, 'java.lang.String'),
    ('BoxReloadOnChangeOf',   'Box',   'reloadOnChangeOf', 1, 0, 'java.lang.String'),
]

DISPLAY = {'BADGE': 'Badge', 'CHIP': 'Chip', 'STATUS_DOT': 'StatusDot', 'ALERT': 'Alert', 'CARD': 'Group'}
# rows of a display element that go (never used by a display element)
DROPPED = {'DataFormElementType', 'DataBinding', 'DataFormElementLabel', 'Editable', 'Mandatory'}
KEPT = {'VisibilityRule', 'DisplayTone'}

TEST_IDS = 100000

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
                     (code, coll, enum, field, java, type_id(conn, parent)))
        added += 1
    report.append(f'type rows: {added} added ({len(ROWS) - added} present)')


def convert(conn, report):
    rows = Rows(conn)
    need = {'Badge', 'Chip', 'StatusDot', 'Alert', 'Group', 'LayoutHints', 'LayoutHintsLabel', 'AlertTitle',
            'AlertContent', 'GroupTitle', 'GroupContent', 'Literal', 'LiteralValue', 'Field', 'FieldPath',
            'BadgePath', 'ChipPath', 'StatusDotPath', 'BadgeTone', 'ChipTone', 'StatusDotTone', 'AlertTone',
            'GroupTone'}
    t = {c: type_id(conn, c) for c in need}
    counts = {k: 0 for k in DISPLAY.values()}

    def insert(code, enum, parent, type_code, position, test):
        oid = rows.next_id(test)
        conn.execute('INSERT INTO app_config_object (id, code, enum_value, parent_object_id, type_id, position)'
                     ' VALUES (?, ?, ?, ?, ?, ?)', (oid, code, enum, parent, t[type_code], position))
        rows.rows[oid] = {'id': oid, 'code': code, 'enum': enum, 'parent': parent, 'type': type_code,
                          'position': position}
        rows.children.setdefault(parent, []).append(oid)
        return oid

    inputs = [r for r in rows.rows.values() if r['type'] == 'DataFormElement']
    for el in sorted(inputs, key=lambda r: r['id']):
        kids = rows.kids(el['id'])
        editor = [k for k in kids if k['type'] == 'DataFormElementType']
        if len(editor) != 1 or editor[0]['enum'] not in DISPLAY:
            continue
        kind = DISPLAY[editor[0]['enum']]
        odd = sorted({k['type'] for k in kids} - DROPPED - KEPT)
        if odd:
            raise Stop(f"display element {el['code']} (row {el['id']}) holds rows a {kind} does not hold: {odd}")
        binding = next((k['code'] for k in kids if k['type'] == 'DataBinding' and k['code']), None) or el['code']
        label_rows = [k['code'] for k in kids if k['type'] == 'DataFormElementLabel' and k['code'] and k['code'].strip()]
        label = label_rows[0] if label_rows else el['code']
        tone = next((k for k in kids if k['type'] == 'DisplayTone'), None)
        test = el['id'] >= TEST_IDS
        conn.execute('UPDATE app_config_object SET type_id = ? WHERE id = ?', (t[kind], el['id']))
        for k in kids:
            if k['type'] in DROPPED:
                conn.execute('DELETE FROM app_config_object WHERE id = ?', (k['id'],))
        if tone is not None:
            conn.execute('UPDATE app_config_object SET type_id = ? WHERE id = ?', (t[kind + 'Tone'], tone['id']))
        code = el['code']
        if kind in ('Badge', 'Chip', 'StatusDot'):
            insert(binding, None, el['id'], kind + 'Path', None, test)
            hints = insert(f'{code}_hints', None, el['id'], 'LayoutHints', None, test)
            insert(label, None, hints, 'LayoutHintsLabel', None, test)
        else:
            title = insert(f'{code}_title', None, el['id'], kind + 'Title', None, test)
            literal = insert(f'{code}_label', None, title, 'Literal', 1, test)
            insert(label, None, literal, 'LiteralValue', None, test)
            content = insert(f'{code}_content', None, el['id'], kind + 'Content', None, test)
            field = insert(f'{code}_value', None, content, 'Field', 1, test)
            insert(binding, None, field, 'FieldPath', None, test)
        counts[kind] += 1
    report.append('display elements: ' + ', '.join(f'{n} {k}' for k, n in counts.items()) + ' made pieces')


def check_data(conn):
    n = conn.execute("SELECT count(*) FROM app_config_object o JOIN app_config_type t ON t.id = o.type_id"
                     " WHERE t.code = 'DataFormElementType' AND o.enum_value IN ('ALERT', 'BADGE', 'CHIP', 'CARD',"
                     " 'STATUS_DOT')").fetchone()[0]
    if n:
        raise Stop(f'not as expected after writing: {n} display editor rows left')


def migrate(conn, report):
    add_types(conn, report)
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
