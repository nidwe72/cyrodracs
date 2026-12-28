#!/usr/bin/env python3
# side: framework
"""V0071 Renderer templates to trees (renderables.md step 1a, phase 1a-6,
2026-12-28; RN2, RN3.1, RN5, RN9, RN11 "the converter"; metamodel.md MM5;
parley P61 A, P62 A, P74 A).

  python3 V0071__renderer_templates_to_trees.py <db> [--dry-run]
  python3 V0071__renderer_templates_to_trees.py --convert <template>

Every EntityRenderer with a template (type EntityRendererTemplate) gets the
same text as a tree of renderer pieces beside the template (RN11: the
template stays; every place keeps using it until the switch after step 1b):

- a placeholder {{path}} becomes a Field with that path (format asIs: the
  text the old engine LabelRenderer prints, RN2.1);
- words become a Text, stored in the source language (RN9, P61 A); the
  signs around them (blanks, brackets, dots, commas) become Literals
  (RN2.1: "signs only, never translated"), so " (no country)" reads
  Literal " (", Text "no country", Literal ")". Words followed (after
  blanks only) by a placeholder take it in: "surface {{surfaceIndex}}"
  becomes Text "surface {surfaceIndex}" (RN2.1);
- a text of signs only becomes a Literal;
- a section {{#path}}...{{/path}} becomes an OptionalGroup with its
  content (RN2.3). It disappears by itself when its value pieces give no
  words; a path rule "path is set" is added only when the group holds no
  value piece at or below the section's path (RN11), e.g. a section of
  Literals only;
- an inverted section {{^path}}...{{/path}} becomes an OptionalGroup with
  the path rule "path is set", negated (RN3.1: the negate flag);
- {{A}}SEP{{#B}}{{B}}{{/B}}{{^B}}WORD{{/B}} inside a section on A becomes a
  Range A ... B with the separator SEP and the open-end word WORD
  (cameraProducerName's "1950-Now", RN11), with the format year when both
  paths name a year (end in "Year"), else asIs.

Codes (RN5, unique within the renderer; they become translation keys,
RN9): Fields and Ranges by path with "_" for dots (series_name), Literals
lit1, lit2 ... in template order, Texts by their first word, groups by the
section's path (an inverted one "no" + path: noCountry), the rule "rule".
A code that is taken gets 2, 3 ...; leaves are named first, then groups,
then rules. Pieces are written in template order: positions 1, 2, 3 ...
per group; below the renderer after its other list members (search fields:
one numbering per parent, phase 1a-0).

What it refuses (the renderer is skipped with a message naming it and the
construct; its template stays and is converted by hand, RN11): tags other
than {{path}}, {{#path}}, {{^path}} and {{/path}} (triple braces, {{&x}},
comments, partials, delimiters), names that are not a dotted path (., this,
-index), unclosed or crossed sections, braces in words, and a placeholder
inside a section that is not at or below the path of an enclosing section
(a relative name and a full path cannot be told apart without the entity
classes). A renderer that has pieces already is skipped too. Refusals do
not stop the script (one odd template must not block a release); they are
listed.

After writing, the script reads every written tree back from the rows and
compares it with the conversion (its own result). The script cannot see
the entity data, so it cannot prove old = new: that is the gate's part
(phase 1a-7; RendererTreeEqualsTemplateTest in cyrodracs_demo).

--convert prints the tree of one template as one line (or "refused: ...")
without a database; the framework test uses it for every template form.

"Already applied" and "predecessor present" are checked by number: the
previous script of this side (the highest lower number in this folder,
how-to "Rules for a new script"). The ledger row is written in the same
transaction; the version comes from the file name.
"""
import hashlib
import json
import os
import re
import sqlite3
import sys
from datetime import datetime, timezone

VERSION = os.path.basename(__file__).split('__')[0]
NAME = 'renderer_templates_to_trees'

SCRIPT = re.compile(r'^[VA][0-9]{4}__[A-Za-z0-9_]+\.(sql|py)$')
TAG = re.compile(r'\{\{(.*?)\}\}', re.S)
PATH = re.compile(r'^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)*$')
PIECE_KINDS = ('Field', 'Literal', 'Text', 'Range', 'OptionalGroup')


class Stop(Exception):
    pass


class Refused(Exception):
    pass


# ---------------------------------------------------------------- parsing

def parse(template):
    """The template as nodes: ('text', s), ('var', path), ('section', path, inverted, nodes)."""
    root = []
    stack = [(None, False, root)]
    pos = 0
    for m in TAG.finditer(template):
        if m.start() > pos:
            stack[-1][2].append(('text', template[pos:m.start()]))
        pos = m.end()
        raw = m.group(1)
        if raw.startswith('{') or (template[m.end():m.end() + 1] == '}'):
            raise Refused('triple braces {{{...}}} (unescaped output)')
        tag = raw.strip()
        sigil = tag[:1]
        if sigil in ('&', '!', '>', '<', '=', '$', '%'):
            raise Refused(f'the tag {{{{{tag}}}}} (only {{{{path}}}}, {{{{#path}}}}, {{{{^path}}}}, {{{{/path}}}})')
        name = tag[1:].strip() if sigil in ('#', '^', '/') else tag
        if not PATH.match(name):
            raise Refused(f'the name {name!r} in {{{{{tag}}}}} is not a path')
        if sigil in ('#', '^'):
            nodes = []
            stack[-1][2].append(('section', name, sigil == '^', nodes))
            stack.append((name, sigil == '^', nodes))
        elif sigil == '/':
            if stack[-1][0] != name:
                raise Refused(f'{{{{/{name}}}}} closes no open section'
                              + (f' (open: {stack[-1][0]})' if stack[-1][0] else ''))
            stack.pop()
        else:
            stack[-1][2].append(('var', name))
    rest = template[pos:]
    if '{{' in rest:
        raise Refused('an unclosed tag {{')
    if rest:
        stack[-1][2].append(('text', rest))
    if len(stack) > 1:
        raise Refused(f'the section {stack[-1][0]} is not closed')
    return root


# ------------------------------------------------------------- converting
# A piece is a dict: kind, code (set later), its properties, children, rule.

def under(path, base):
    return path == base or path.startswith(base + '.')


def is_signs(s):
    return not any(c.isalpha() for c in s)


def text_pieces(s, following):
    """Pieces of one text segment; returns (pieces, took the following placeholder)."""
    if is_signs(s):
        return [{'kind': 'Literal', 'value': s}], False
    letters = [i for i, c in enumerate(s) if c.isalpha()]
    lead, words, trail = s[:letters[0]], s[letters[0]:letters[-1] + 1], s[letters[-1] + 1:]
    if '{' in words or '}' in words:
        raise Refused(f'braces in the words {words!r} (a Text would read them as a placeholder)')
    pieces = [{'kind': 'Literal', 'value': lead}] if lead else []
    took = False
    if following is not None and trail.strip() == '':
        words, trail, took = words + trail + '{' + following + '}', '', True
    pieces.append({'kind': 'Text', 'words': words})
    if trail:
        pieces.append({'kind': 'Literal', 'value': trail})
    return pieces, took


def year_path(path):
    return path.split('.')[-1].lower().endswith('year')


def range_at(nodes, i, contexts):
    """A Range for nodes[i:i+4] (A, SEP, {{#B}}{{B}}{{/B}}, {{^B}}WORD{{/B}}) inside a section on A, or None."""
    if i + 3 >= len(nodes):
        return None
    a, sep, has, hasnt = nodes[i:i + 4]
    if not (a[0] == 'var' and sep[0] == 'text' and is_signs(sep[1]) and sep[1]
            and has[0] == 'section' and not has[2] and has[3] == [('var', has[1])]
            and hasnt[0] == 'section' and hasnt[2] and hasnt[1] == has[1]
            and len(hasnt[3]) == 1 and hasnt[3][0][0] == 'text' and not is_signs(hasnt[3][0][1])):
        return None
    if not contexts or contexts[-1] != a[1]:
        return None  # without the section on A, "-Now" would show for a missing A: no Range
    b = has[1]
    piece = {'kind': 'Range', 'path': a[1], 'toPath': b, 'separator': sep[1], 'openEndWord': hasnt[3][0][1]}
    if year_path(a[1]) and year_path(b):
        piece['format'] = 'year'
    return piece


def check_context(path, contexts):
    if contexts and not any(under(path, c) for c in contexts):
        raise Refused(f'{{{{{path}}}}} inside the section {{{{#{contexts[-1]}}}}}: not at or below a section\'s path'
                      ' (a relative name or a full path?)')


def convert_nodes(nodes, contexts):
    pieces = []
    i = 0
    while i < len(nodes):
        node = nodes[i]
        rng = range_at(nodes, i, contexts)
        if rng is not None:
            check_context(rng['path'], contexts)
            pieces.append(rng)
            i += 4
            continue
        if node[0] == 'text':
            nxt = nodes[i + 1] if i + 1 < len(nodes) else None
            following = nxt[1] if nxt is not None and nxt[0] == 'var' else None
            if following is not None:
                check_context(following, contexts)
            ps, took = text_pieces(node[1], following)
            pieces.extend(ps)
            i += 2 if took else 1
        elif node[0] == 'var':
            check_context(node[1], contexts)
            pieces.append({'kind': 'Field', 'path': node[1]})
            i += 1
        else:
            _, path, inverted, inner = node
            check_context(path, contexts)
            i += 1
            if not inner:
                continue  # an empty section shows nothing either way
            children = convert_nodes(inner, contexts if inverted else contexts + [path])
            group = {'kind': 'OptionalGroup', 'section': path, 'inverted': inverted, 'children': children}
            values = value_paths(group)
            if inverted:
                group['rule'] = {'path': path, 'negate': True}
            elif not values or not all(under(v, path) for v in values):
                group['rule'] = {'path': path, 'negate': False}
            pieces.append(group)
    return pieces


def value_paths(group):
    """The paths of the group's value pieces (RN2.3), nested groups included."""
    paths = []
    for p in group['children']:
        if p['kind'] == 'Field':
            paths.append(p['path'])
        elif p['kind'] == 'Range':
            paths.append(p['path'])  # without its first value a Range gives nothing (1a-3)
        elif p['kind'] == 'Text':
            paths += re.findall(r'\{([^{}:]+)[^{}]*\}', p['words'])
        elif p['kind'] == 'OptionalGroup':
            paths += value_paths(p)
    return paths


def walk(pieces):
    for p in pieces:
        yield p
        if p['kind'] == 'OptionalGroup':
            yield from walk(p['children'])


def first_word(words):
    m = re.search(r'[^\W\d_]+', words)
    return m.group(0).lower() if m else 'text'


def assign_codes(pieces):
    taken = set()

    def claim(code):
        c, n = code, 2
        while c in taken:
            c, n = f'{code}{n}', n + 1
        taken.add(c)
        return c

    literal = 0
    for p in walk(pieces):  # leaves first, in template order
        if p['kind'] == 'Literal':
            literal += 1
            p['code'] = claim(f'lit{literal}')
        elif p['kind'] in ('Field', 'Range'):
            p['code'] = claim(p['path'].replace('.', '_'))
        elif p['kind'] == 'Text':
            p['code'] = claim(first_word(p['words']))
    for p in walk(pieces):  # then groups
        if p['kind'] == 'OptionalGroup':
            base = p['section'].replace('.', '_')
            if p['inverted']:
                base = 'no' + base[0].upper() + base[1:]
            p['code'] = claim(base) if base not in taken else claim(base + 'Group')
    for p in walk(pieces):  # then rules
        if p.get('rule') is not None:
            p['rule']['code'] = claim('rule')
    return pieces


def convert(template):
    """The pieces of a template (codes assigned); raises Refused."""
    return assign_codes(convert_nodes(parse(template), []))


def describe(pieces):
    """One line per tree, for the report, the test and the self-check."""
    out = []
    for p in pieces:
        q = lambda s: json.dumps(s, ensure_ascii=False)
        k = p['kind']
        if k == 'Field':
            s = f'Field {p["code"]} ({p["path"]}' + (f' {p["format"]}' if p.get('format') else '') + ')'
        elif k == 'Literal':
            s = f'Literal {p["code"]} {q(p["value"])}'
        elif k == 'Text':
            s = f'Text {p["code"]} {q(p["words"])}'
        elif k == 'Range':
            s = (f'Range {p["code"]} ({p["path"]} .. {p["toPath"]}' + (f' {p["format"]}' if p.get('format') else '')
                 + f' separator {q(p["separator"])}'
                 + (f' openEnd {q(p["openEndWord"])}' if p.get('openEndWord') is not None else '') + ')')
        else:
            s = f'OptionalGroup {p["code"]}'
            r = p.get('rule')
            if r is not None:
                s += f' if {"not " if r["negate"] else ""}{r["path"]} ({r["code"]})'
            s += ' [' + describe(p['children']) + ']'
        out.append(s)
    return ' · '.join(out)


# ---------------------------------------------------------------- writing

PROPERTIES = {  # kind -> (piece key, type code, enum?)
    'Field': [('path', 'FieldPath', False), ('format', 'FieldFormat', True)],
    'Literal': [('value', 'LiteralValue', False)],
    'Text': [('words', 'TextWords', False)],
    'Range': [('path', 'RangePath', False), ('toPath', 'RangeToPath', False), ('format', 'RangeFormat', True),
              ('separator', 'RangeSeparator', False), ('openEndWord', 'RangeOpenEndWord', False)],
}
RANGE_DEFAULT_SEPARATOR = '\u2013'


def type_ids(conn):
    need = list(PIECE_KINDS) + [t for props in PROPERTIES.values() for _, t, _ in props] + [
        'EntityRenderer', 'EntityRendererTemplate', 'VisibilityRule', 'VisibilityRulePath', 'VisibilityRuleNegate']
    ids = {}
    for code in need:
        rows = conn.execute('SELECT id FROM app_config_type WHERE code = ?', (code,)).fetchall()
        if len(rows) != 1:
            raise Stop(f'needs exactly one type row {code}, found {len(rows)} (V0069 writes them)')
        ids[code] = rows[0][0]
    return ids


def insert(conn, types, parent, type_code, code, enum_value=None, position=None):
    cur = conn.execute('INSERT INTO app_config_object (code, enum_value, parent_object_id, type_id, position)'
                       ' VALUES (?, ?, ?, ?, ?)', (code, enum_value, parent, types[type_code], position))
    return cur.lastrowid


def write_pieces(conn, types, parent, pieces, first_position):
    for n, p in enumerate(pieces):
        pid = insert(conn, types, parent, p['kind'], p['code'], position=first_position + n)
        for key, type_code, enum in PROPERTIES.get(p['kind'], []):
            value = p.get(key)
            if value is None or (key == 'separator' and value == RANGE_DEFAULT_SEPARATOR):
                continue  # no row for an absent value or a default (write path by descriptor, 1a-0b)
            insert(conn, types, pid, type_code, value, enum_value=value if enum else None)
        if p['kind'] == 'OptionalGroup':
            r = p.get('rule')
            if r is not None:
                rid = insert(conn, types, pid, 'VisibilityRule', r['code'])
                insert(conn, types, rid, 'VisibilityRulePath', r['path'])
                if r['negate']:
                    insert(conn, types, rid, 'VisibilityRuleNegate', 'true')
            write_pieces(conn, types, pid, p['children'], 1)


def read_pieces(conn, types, parent):
    """The tree below a row as pieces (the self-check), in sibling order."""
    kind_of = {types[k]: k for k in PIECE_KINDS}
    rows = conn.execute('SELECT id, code, type_id FROM app_config_object WHERE parent_object_id = ?'
                        ' AND type_id IN (%s) ORDER BY position IS NULL, position, id'
                        % ','.join('?' * len(kind_of)), (parent, *kind_of)).fetchall()
    pieces = []
    for rid, code, type_id in rows:
        kind = kind_of[type_id]
        p = {'kind': kind, 'code': code}
        values = {}
        for c, e, t in conn.execute('SELECT code, enum_value, type_id FROM app_config_object'
                                    ' WHERE parent_object_id = ?', (rid,)).fetchall():
            values[t] = (c, e)
        for key, type_code, enum in PROPERTIES.get(kind, []):
            if types[type_code] in values:
                c, e = values[types[type_code]]
                p[key] = e if enum else c
        if kind == 'Range':
            p.setdefault('separator', RANGE_DEFAULT_SEPARATOR)
        if kind == 'OptionalGroup':
            rule = conn.execute('SELECT id, code FROM app_config_object WHERE parent_object_id = ? AND type_id = ?',
                                (rid, types['VisibilityRule'])).fetchone()
            if rule is not None:
                sub = {t: c for c, t in conn.execute('SELECT code, type_id FROM app_config_object'
                                                     ' WHERE parent_object_id = ?', (rule[0],)).fetchall()}
                p['rule'] = {'code': rule[1], 'path': sub.get(types['VisibilityRulePath']),
                             'negate': (sub.get(types['VisibilityRuleNegate']) or '').strip().lower() == 'true'}
            p['children'] = read_pieces(conn, types, rid)
        pieces.append(p)
    return pieces


def renderers(conn, types):
    """(id, code, template) of every renderer with a template row, in id order."""
    return conn.execute(
        'SELECT r.id, r.code, t.code FROM app_config_object r'
        ' JOIN app_config_object t ON t.parent_object_id = r.id AND t.type_id = ?'
        ' WHERE r.type_id = ? ORDER BY r.id', (types['EntityRendererTemplate'], types['EntityRenderer'])).fetchall()


def migrate(conn, report):
    types = type_ids(conn)
    converted, refused, skipped, written = [], [], [], 0
    for rid, code, template in renderers(conn, types):
        if read_pieces(conn, types, rid):
            skipped.append(code)
            report.append(f'skipped {code}: it has pieces already')
            continue
        try:
            pieces = convert(template)
        except Refused as e:
            refused.append(code)
            report.append(f'REFUSED {code}: {e} (template kept; convert by hand)  {template}')
            continue
        before = conn.execute('SELECT COUNT(*) FROM app_config_object').fetchone()[0]
        last = conn.execute('SELECT MAX(o.position) FROM app_config_object o JOIN app_config_type t'
                            ' ON t.id = o.type_id WHERE o.parent_object_id = ? AND t.is_collection = 1',
                            (rid,)).fetchone()[0]
        write_pieces(conn, types, rid, pieces, (last or 0) + 1)
        written += conn.execute('SELECT COUNT(*) FROM app_config_object').fetchone()[0] - before
        back = describe(read_pieces(conn, types, rid))  # own result
        if back != describe(pieces):
            raise Stop(f'{code}: the rows read back differ from the conversion:\n  {describe(pieces)}\n  {back}')
        converted.append(code)
        report.append(f'converted {code}: {describe(pieces)}')
    report.append(f'{len(converted)} converted ({written} rows), {len(refused)} refused'
                  + (f' ({", ".join(refused)})' if refused else '')
                  + f', {len(skipped)} skipped (pieces present)')


def applied(conn, number):
    return conn.execute('SELECT 1 FROM db_migration WHERE substr(version, 2) = ?',
                        (f'{number:04d}',)).fetchone() is not None


def predecessor(n):
    """The previous script of this script's side: the highest lower number in its own folder."""
    here = os.path.dirname(os.path.abspath(__file__))
    lower = [int(f[1:5]) for f in os.listdir(here) if SCRIPT.match(f) and int(f[1:5]) < n]
    return max(lower, default=None)


def main(argv):
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    if len(argv) == 3 and argv[1] == '--convert':
        try:
            print(describe(convert(argv[2])))
        except Refused as e:
            print(f'refused: {e}')
        return 0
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
