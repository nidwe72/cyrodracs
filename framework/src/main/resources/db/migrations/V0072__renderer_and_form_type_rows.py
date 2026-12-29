#!/usr/bin/env python3
# side: framework
"""V0072 Type rows of the renderer kinds of steps 1b and 2 and the new codes of
step 3 (renderables.md RN15.6, phase 3-0, 2026-12-29; metamodel.md MM4, MM7;
parley P107 B, P112 A, P120 A).

  python3 V0072__renderer_and_form_type_rows.py <db> [--dry-run]

This script only ADDS type rows (P112 A): nothing is moved, retyped or
converted (that is V0073, phase 3-2). It writes, exactly as the descriptors
produce them (sciens.cyrodracs.metamodel.TypeRowView; P57 A: "descriptors =
rows"):

1. The 24 renderer kinds of steps 1b and 2 (Badge, Chip, StatusDot, Box,
   HBoxLayout, VBoxLayout, LayoutHints, Stretch, Spacing, Ref, Each,
   EachEmpty, Injectable; Group, GroupTitle, GroupContent, Alert, AlertTitle,
   AlertContent, GridLayout, Separator, Icon, Image, FormLayout) with their
   properties: 108 rows; they join the framework's production kinds
   (MetamodelConfiguration.FRAMEWORK_KINDS) with this script. Kinds have no
   parent type (MM4); field_name is the relation they usually sit in
   (children, layout, hints, title, content, empty).
2. The 4 role rows TextRole, FieldRole, LiteralRole, RangeRole: the step-1a
   word kinds gain the property role while GroupTitle is registered.
3. The new codes of step 3's storage part (RN15.2), only what the storage
   part stores and draws (P120 A): the Form's slot kinds FormTitle,
   FormContent, FormMessage, FormActions (single children of the Form; like
   the slots of step 2 without a parent type), the piece Table (the general
   relation children, like the kinds of V0069) and its new properties
   TableEntityProviderRef, TableEditable, TableReloadOnChangeOf: 8 rows. The
   form kinds stay test-only (STEP_3_KINDS) until V0073; no Save/Delete
   flags, no Input label/placeholder/help/widget, no Table slots.

120 rows in all. A type row that exists with other values stops the script
(the descriptors are the truth; nothing is overwritten); one that exists
with the same values is only checked. After writing, the script checks its
own result (every row of ROWS present and equal).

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
NAME = 'renderer_and_form_type_rows'

# (code, parent code, field_name, is_collection, is_enum, java_type), parents first:
# TypeRowView.lines(registry) of the kinds of steps 1b and 2 (production since
# phase 3-0) without the rows V0069 wrote, then the new step-3 rows of
# TypeRowView.lines(MetamodelConfiguration.withStep3Kinds()) (framework 3-0).
ROWS = [
    ('TextRole',                       'Text',             'role',             0, 1, 'sciens.cyrodracs.renderer.TextRole'),
    ('FieldRole',                      'Field',            'role',             0, 1, 'sciens.cyrodracs.renderer.TextRole'),
    ('LiteralRole',                    'Literal',          'role',             0, 1, 'sciens.cyrodracs.renderer.TextRole'),
    ('RangeRole',                      'Range',            'role',             0, 1, 'sciens.cyrodracs.renderer.TextRole'),
    ('Badge',                          None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Badge'),
    ('BadgeWords',                     'Badge',            'words',            0, 0, 'java.lang.String'),
    ('BadgePath',                      'Badge',            'path',             0, 0, 'java.lang.String'),
    ('BadgeFormat',                    'Badge',            'format',           0, 1, 'sciens.cyrodracs.renderer.format.Format'),
    ('BadgePattern',                   'Badge',            'pattern',          0, 0, 'java.lang.String'),
    ('BadgeDigits',                    'Badge',            'digits',           0, 0, 'java.lang.Integer'),
    ('BadgeCurrency',                  'Badge',            'currency',         0, 0, 'java.lang.String'),
    ('BadgeCurrencyPath',              'Badge',            'currencyPath',     0, 0, 'java.lang.String'),
    ('BadgeStyle',                     'Badge',            'style',            0, 1, 'sciens.cyrodracs.renderer.format.DateStyle'),
    ('BadgeSeconds',                   'Badge',            'seconds',          0, 0, 'java.lang.Boolean'),
    ('BadgeYesWord',                   'Badge',            'yesWord',          0, 0, 'java.lang.String'),
    ('BadgeNoWord',                    'Badge',            'noWord',           0, 0, 'java.lang.String'),
    ('BadgeCheckMark',                 'Badge',            'checkMark',        0, 0, 'java.lang.Boolean'),
    ('BadgeTone',                      'Badge',            'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('BadgeInPlain',                   'Badge',            'inPlain',          0, 1, 'sciens.cyrodracs.renderer.InPlain'),
    ('Chip',                           None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Chip'),
    ('ChipWords',                      'Chip',             'words',            0, 0, 'java.lang.String'),
    ('ChipPath',                       'Chip',             'path',             0, 0, 'java.lang.String'),
    ('ChipFormat',                     'Chip',             'format',           0, 1, 'sciens.cyrodracs.renderer.format.Format'),
    ('ChipPattern',                    'Chip',             'pattern',          0, 0, 'java.lang.String'),
    ('ChipDigits',                     'Chip',             'digits',           0, 0, 'java.lang.Integer'),
    ('ChipCurrency',                   'Chip',             'currency',         0, 0, 'java.lang.String'),
    ('ChipCurrencyPath',               'Chip',             'currencyPath',     0, 0, 'java.lang.String'),
    ('ChipStyle',                      'Chip',             'style',            0, 1, 'sciens.cyrodracs.renderer.format.DateStyle'),
    ('ChipSeconds',                    'Chip',             'seconds',          0, 0, 'java.lang.Boolean'),
    ('ChipYesWord',                    'Chip',             'yesWord',          0, 0, 'java.lang.String'),
    ('ChipNoWord',                     'Chip',             'noWord',           0, 0, 'java.lang.String'),
    ('ChipCheckMark',                  'Chip',             'checkMark',        0, 0, 'java.lang.Boolean'),
    ('ChipTone',                       'Chip',             'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('ChipInPlain',                    'Chip',             'inPlain',          0, 1, 'sciens.cyrodracs.renderer.InPlain'),
    ('StatusDot',                      None,               'children',         1, 0, 'sciens.cyrodracs.renderer.StatusDot'),
    ('StatusDotWords',                 'StatusDot',        'words',            0, 0, 'java.lang.String'),
    ('StatusDotPath',                  'StatusDot',        'path',             0, 0, 'java.lang.String'),
    ('StatusDotFormat',                'StatusDot',        'format',           0, 1, 'sciens.cyrodracs.renderer.format.Format'),
    ('StatusDotPattern',               'StatusDot',        'pattern',          0, 0, 'java.lang.String'),
    ('StatusDotDigits',                'StatusDot',        'digits',           0, 0, 'java.lang.Integer'),
    ('StatusDotCurrency',              'StatusDot',        'currency',         0, 0, 'java.lang.String'),
    ('StatusDotCurrencyPath',          'StatusDot',        'currencyPath',     0, 0, 'java.lang.String'),
    ('StatusDotStyle',                 'StatusDot',        'style',            0, 1, 'sciens.cyrodracs.renderer.format.DateStyle'),
    ('StatusDotSeconds',               'StatusDot',        'seconds',          0, 0, 'java.lang.Boolean'),
    ('StatusDotYesWord',               'StatusDot',        'yesWord',          0, 0, 'java.lang.String'),
    ('StatusDotNoWord',                'StatusDot',        'noWord',           0, 0, 'java.lang.String'),
    ('StatusDotCheckMark',             'StatusDot',        'checkMark',        0, 0, 'java.lang.Boolean'),
    ('StatusDotTone',                  'StatusDot',        'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('StatusDotInPlain',               'StatusDot',        'inPlain',          0, 1, 'sciens.cyrodracs.renderer.InPlain'),
    ('Box',                            None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Box'),
    ('HBoxLayout',                     None,               'layout',           0, 0, 'sciens.cyrodracs.renderer.HBoxLayout'),
    ('HBoxLayoutSpacing',              'HBoxLayout',       'spacing',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('HBoxLayoutMargins',              'HBoxLayout',       'margins',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('HBoxLayoutAlignment',            'HBoxLayout',       'alignment',        0, 1, 'sciens.cyrodracs.renderer.Alignment'),
    ('HBoxLayoutWrap',                 'HBoxLayout',       'wrap',             0, 0, 'java.lang.Boolean'),
    ('VBoxLayout',                     None,               'layout',           0, 0, 'sciens.cyrodracs.renderer.VBoxLayout'),
    ('VBoxLayoutSpacing',              'VBoxLayout',       'spacing',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('VBoxLayoutMargins',              'VBoxLayout',       'margins',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('VBoxLayoutAlignment',            'VBoxLayout',       'alignment',        0, 1, 'sciens.cyrodracs.renderer.Alignment'),
    ('LayoutHints',                    None,               'hints',            0, 0, 'sciens.cyrodracs.renderer.LayoutHints'),
    ('LayoutHintsStretch',             'LayoutHints',      'stretch',          0, 0, 'java.lang.Integer'),
    ('LayoutHintsAlignment',           'LayoutHints',      'alignment',        0, 1, 'sciens.cyrodracs.renderer.Alignment'),
    ('LayoutHintsColumnSpan',          'LayoutHints',      'columnSpan',       0, 0, 'java.lang.Integer'),
    ('LayoutHintsLabel',               'LayoutHints',      'label',            0, 0, 'java.lang.String'),
    ('LayoutHintsSpanBothColumns',     'LayoutHints',      'spanBothColumns',  0, 0, 'java.lang.Boolean'),
    ('Stretch',                        None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Stretch'),
    ('Spacing',                        None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Spacing'),
    ('SpacingSize',                    'Spacing',          'size',             0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('Ref',                            None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Ref'),
    ('RefPath',                        'Ref',              'path',             0, 0, 'java.lang.String'),
    ('RefRenderer',                    'Ref',              'renderer',         0, 0, 'java.lang.String'),
    ('Each',                           None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Each'),
    ('EachPath',                       'Each',             'path',             0, 0, 'java.lang.String'),
    ('EachRenderer',                   'Each',             'renderer',         0, 0, 'java.lang.String'),
    ('EachShowAs',                     'Each',             'showAs',           0, 1, 'sciens.cyrodracs.renderer.EachShowAs'),
    ('EachMax',                        'Each',             'max',              0, 0, 'java.lang.Integer'),
    ('EachSeparator',                  'Each',             'separator',        0, 0, 'java.lang.String'),
    ('EachMoreWords',                  'Each',             'moreWords',        0, 0, 'java.lang.String'),
    ('EachEmpty',                      None,               'empty',            0, 0, 'sciens.cyrodracs.renderer.EachEmpty'),
    ('Injectable',                     None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Injectable'),
    ('InjectableExpressionRef',        'Injectable',       'expressionRef',    0, 0, 'java.lang.String'),
    ('Group',                          None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Group'),
    ('GroupFrame',                     'Group',            'frame',            0, 1, 'sciens.cyrodracs.renderer.GroupFrame'),
    ('GroupTone',                      'Group',            'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('GroupCollapsible',               'Group',            'collapsible',      0, 1, 'sciens.cyrodracs.renderer.GroupCollapsible'),
    ('GroupTitle',                     None,               'title',            0, 0, 'sciens.cyrodracs.renderer.GroupTitle'),
    ('GroupContent',                   None,               'content',          0, 0, 'sciens.cyrodracs.renderer.GroupContent'),
    ('Alert',                          None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Alert'),
    ('AlertTone',                      'Alert',            'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('AlertTitle',                     None,               'title',            0, 0, 'sciens.cyrodracs.renderer.AlertTitle'),
    ('AlertContent',                   None,               'content',          0, 0, 'sciens.cyrodracs.renderer.AlertContent'),
    ('GridLayout',                     None,               'layout',           0, 0, 'sciens.cyrodracs.renderer.GridLayout'),
    ('GridLayoutColumns',              'GridLayout',       'columns',          0, 0, 'java.lang.Integer'),
    ('GridLayoutColumnWeights',        'GridLayout',       'columnWeights',    1, 0, 'java.lang.Integer'),
    ('GridLayoutSpacing',              'GridLayout',       'spacing',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('GridLayoutMargins',              'GridLayout',       'margins',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('Separator',                      None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Separator'),
    ('SeparatorSpacing',               'Separator',        'spacing',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('Icon',                           None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Icon'),
    ('IconIcon',                       'Icon',             'icon',             0, 1, 'java.lang.String'),
    ('IconAlt',                        'Icon',             'alt',              0, 0, 'java.lang.String'),
    ('IconTone',                       'Icon',             'tone',             0, 1, 'sciens.cyrodracs.appconfig.DisplayTone'),
    ('IconSize',                       'Icon',             'size',             0, 1, 'sciens.cyrodracs.renderer.PictureSize'),
    ('Image',                          None,               'children',         1, 0, 'sciens.cyrodracs.renderer.Image'),
    ('ImageSource',                    'Image',            'source',           0, 0, 'java.lang.String'),
    ('ImageSize',                      'Image',            'size',             0, 1, 'sciens.cyrodracs.renderer.PictureSize'),
    ('ImageShape',                     'Image',            'shape',            0, 1, 'sciens.cyrodracs.renderer.ImageShape'),
    ('ImageFit',                       'Image',            'fit',              0, 1, 'sciens.cyrodracs.renderer.ImageFit'),
    ('ImageWhenEmpty',                 'Image',            'whenEmpty',        0, 1, 'sciens.cyrodracs.renderer.ImageWhenEmpty'),
    ('ImageAlt',                       'Image',            'alt',              0, 0, 'java.lang.String'),
    ('FormLayout',                     None,               'layout',           0, 0, 'sciens.cyrodracs.renderer.FormLayout'),
    ('FormLayoutSpacing',              'FormLayout',       'spacing',          0, 1, 'sciens.cyrodracs.renderer.SpacingSize'),
    ('FormTitle',                      None,               'title',            0, 0, 'sciens.cyrodracs.form.FormTitle'),
    ('FormContent',                    None,               'content',          0, 0, 'sciens.cyrodracs.form.FormContent'),
    ('FormMessage',                    None,               'message',          0, 0, 'sciens.cyrodracs.form.FormMessage'),
    ('FormActions',                    None,               'actions',          0, 0, 'sciens.cyrodracs.form.FormActions'),
    ('Table',                          None,               'children',         1, 0, 'sciens.cyrodracs.form.Table'),
    ('TableEntityProviderRef',         'Table',            'entityProviderRef',0, 0, 'java.lang.String'),
    ('TableEditable',                  'Table',            'editable',         0, 0, 'java.lang.Boolean'),
    ('TableReloadOnChangeOf',          'Table',            'reloadOnChangeOf', 1, 0, 'java.lang.String'),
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
