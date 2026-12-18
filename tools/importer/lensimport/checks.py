"""The import of one export, phase by phase (decisions UR, IA, XF; lenses.md
L18.18, L18.32).

For every phase the importer takes the records that carry at least one
field of that phase (fieldmap.FIELDS), matches them by source key against
the database and the other export files, and either stores them (writer of
the phase) or counts them as "would store" (plan: the phase's writer comes
with the phase itself), or skips them with a reason. Conflicts with
photracs' own data, hand edits since the end of track A, model-wide values
and keys that match nothing go on the review list.
"""
import re
from collections import defaultdict

from . import fieldmap
from .export import LISTS, CERTAINTY, PRICES, YearError, parse_dating, parse_year, relation_target, relation_years
from .review import (Review, SKIPPED, UNMATCHED, CONFLICT, EXPORT_CONFLICT, MODEL_WIDE, HAND_EDIT, MISSING,
                     EXPORTER_SKIPPED, FIELD, INFO)
from .store import (Db, DATING_COLUMNS, PHASE_COLUMNS, create_model, history_lookup, key_kind,
                    lens_producer_of_company, write_market_price, write_model_dating, write_source)

WRITERS = {'B0', 'B1', 'B5'}                    # phases whose writer is built (the others: plan only)
OLD_LENS_PSEUDO = ('@none', '@interchangeable', '@cine', '@enlarger', '@projection', '@unknown')
AREA_SUFFIX = {'CINE': '+cine', 'ENLARGER': '+enlarger', 'PROJECTION': '+projection'}
VERSION_RE = re.compile(r'^(lens:[^/@]+)/v(\d+)$')
NUMBER_FIELDS = ('weight_g', 'diameter_mm', 'length_mm', 'min_focus_m', 'max_magnification', 'aperture_blades',
                 'smallest_aperture', 'focal_min', 'focal_max', 'largest_aperture_wide', 'largest_aperture_tele',
                 'flange_mm', 'width_mm', 'height_mm', 'image_circle_mm', 'converter_factor', 'element_count',
                 'group_count')


def _num(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool)


def _same_dating(row, d):
    return all(_db_value(row[c]) == _db_value(d[c]) for c in DATING_COLUMNS)


def _db_value(v):
    return int(v) if isinstance(v, bool) else v


def _count_changes(changes, row, d):
    """What B1 changes on a photracs model (for the INFO line of the review)."""
    if any(row[c] != d[c] for c in ('from_earliest', 'from_latest', 'to_earliest', 'to_latest')):
        changes['years changed'] += 1
    if d['from_circa'] and not row['from_circa']:
        changes['circa set'] += 1
    if d['to_ongoing'] and not row['to_ongoing']:
        changes['ongoing set'] += 1
    if row['dating_certainty'] != d['dating_certainty']:
        changes[f'certainty {row["dating_certainty"]} -> {d["dating_certainty"]}'] += 1
    if row['dating_reason'] != d['dating_reason']:
        changes['reason set or changed'] += 1


class Importer:
    def __init__(self, files, conn, baseline=None, review=None):
        self.files = files
        self.conn = conn
        self.db = Db(conn)
        self.baseline = baseline
        self.review = review or Review()
        self.makers = sorted({m for f in files.values() for m in (f.get('makers') or [])})
        self._index()

    # --- the export side --------------------------------------------------

    def records(self, file):
        return (self.files.get(file) or {}).get('records') or []

    def _index(self):
        ex = defaultdict(dict)
        for name, data in self.files.items():
            if name == PRICES:
                continue  # prices are keyed by model but are not export models
            for r in data.get('records') or []:
                k = r.get('key')
                kind = key_kind(k)
                if kind:
                    ex[kind].setdefault(k, r)
        for v in self.records('lens.yaml'):
            for lens in v.get('lenses') or []:
                ex['lens'].setdefault(lens.get('key'), lens)
        for m in self.records('mounts.yaml'):
            for g in m.get('generations') or []:
                ex['generation'].setdefault(g.get('key'), g)
        for s in self.records('shutters.yaml'):
            for z in s.get('sizes') or []:
                ex['shutter_size'].setdefault(z.get('key'), z)
        self.ex = ex
        self.versions_of = defaultdict(list)
        for v in self.records('lens.yaml'):
            self.versions_of[v.get('model')].append(v)
        self.new_models = {r['key'] for r in self.records('lens_model_dating.yaml') if r.get('new') or r.get('split_from')}

    def known(self, key):
        """In the export or in the database."""
        return key in self.ex.get(key_kind(key), {}) or self.db.has(key)

    # --- helpers ------------------------------------------------------------

    def _phase_records(self, phase, file, level='record'):
        """(part, record, parent) for the records of a file level that carry a field of the phase."""
        part = file if level == 'record' else f'{file} {level}'
        fields = set(fieldmap.fields_of_phase(file, level, phase)) - {'certainty'}
        if level == 'record':
            rows = [(r, None) for r in self.records(file)]
        else:
            rows = [(c, r) for r in self.records(file) for c in (r.get(level) or [])]
        for rec, parent in rows:
            if fields & set(rec):
                yield part, rec, parent

    def _each(self, phase, file, level, check, write=None):
        for part, rec, parent in self._phase_records(phase, file, level):
            key = rec.get('key') or (parent or {}).get('key') or '?'
            try:
                reason = check(rec, parent)
            except YearError as e:
                reason = f'dating: {e}'
            if reason:
                self.review.skip(phase, part, key, reason)
            elif write:
                write(phase, part, rec)
            else:
                self.review.stored(phase, part)

    def _value(self, phase, part, key, field, value, lst):
        if value is not None and value not in LISTS[lst]:
            self.review.note(phase, part, FIELD, key, f'{field} {value!r} is not in the list {lst}')
            return False
        return True

    def _ref(self, phase, part, key, field, ref):
        if ref is not None and not self.known(ref):
            self.review.note(phase, part, UNMATCHED, key, f'{field} {ref} matches nothing in photracs or the export')
            return False
        return True

    def _hand_edits(self, phase, part, key, kind, rid):
        """The phase's columns of the row changed since the baseline (listed); [] when none or no baseline."""
        if self.baseline is None or rid is None:
            return []
        cols = PHASE_COLUMNS.get(phase, {}).get(kind)
        if not cols:
            return []
        table = {'model': 'camera_lens_model', 'mount': 'camera_lens_mount', 'version': 'camera_lens_version',
                 'lens': 'camera_lens', 'company': 'photo_equipment_company'}[kind]
        changed = self.baseline.changed(table, rid, cols)
        if changed:
            self.review.note(phase, part, HAND_EDIT, key,
                             f'{table} {rid}: {", ".join(changed)} changed since the end of track A: not overwritten')
        return changed

    def _numbers(self, phase, part, key, rec):
        for f in NUMBER_FIELDS:
            if f in rec and not _num(rec[f]):
                self.review.note(phase, part, FIELD, key, f'{f} {rec[f]!r} is not a number (G7)')

    # --- the passes ----------------------------------------------------------

    def run(self, phases, write=()):
        bad = [p for p in write if p not in WRITERS]
        if bad:
            raise ValueError(f'no writer for {", ".join(bad)} yet (built so far: {", ".join(sorted(WRITERS))})')
        self.field_pass()
        for p in phases:
            getattr(self, f'phase_{p}')(p in write)
        return self.review

    def field_pass(self):
        """Fields the map does not know, the exporter's `skipped` lists and
        `conflicts` entries (G6), on the review list of their phase."""
        for name, data in self.files.items():
            main = fieldmap.main_phase(name)
            for top in data:
                if top in ('export', 'format_version', 'generated', 'makers', 'records', 'skipped'):
                    continue
                if (name, top) not in fieldmap.TOP_LISTS:
                    self.review.note('map', name, FIELD, top, 'top-level list with no phase')
            for s in data.get('skipped') or []:
                self.review.note(main, name, EXPORTER_SKIPPED, s.get('source', '?'), s.get('reason', ''))
            levels = [('record', r, None) for r in data['records']]
            for (f, lvl) in fieldmap.NESTED:
                if f == name:
                    levels += [(lvl, c, r) for r in data['records'] for c in (r.get(lvl) or [])]
            unknown = defaultdict(int)
            for lvl, rec, parent in levels:
                for field in rec:
                    if fieldmap.phase_of(name, lvl, field) is None:
                        unknown[(lvl, field)] += 1
                for c in rec.get('conflicts') or []:
                    ph = fieldmap.phase_of(name, lvl, c.get('field')) or main
                    if ph in (fieldmap.KEY, fieldmap.REVIEW, fieldmap.SNAPSHOT):
                        ph = main
                    self.review.note(ph, name, EXPORT_CONFLICT, rec.get('key') or (parent or {}).get('key'),
                                     f'{c.get("field")}: other value {c.get("value")!r} '
                                     f'({", ".join(c.get("sources") or []) or "no source"})'
                                     + (f'; {c["note"]}' if c.get('note') else ''))
            for (lvl, field), n in sorted(unknown.items()):
                self.review.note('map', name, FIELD, f'{lvl}.{field}', f'field with no phase in {n} records')

    # B0: sources ---------------------------------------------------------------

    def phase_B0(self, write):
        def check(r, _):
            if key_kind(r.get('key')) != 'source':
                return f'key {r.get("key")!r} is not source:/url:'
            if r.get('kind') is not None and r['kind'] not in LISTS['source_kind']:
                return f'kind {r["kind"]!r} is not a source kind (SK)'
            if r['key'].startswith('url:') and r.get('link') not in (None, r['key'][4:]):
                self.review.note('B0', 'sources.yaml', CONFLICT, r['key'], f'link {r.get("link")} differs from the key')
            for f in ('title', 'author', 'link', 'key'):
                if r.get(f) is not None and len(str(r[f])) > 1000:
                    return f'{f} longer than 1000 characters'
            return None

        def store(phase, part, r):
            state, info = write_source(self.conn, r)
            if state == 'conflict':
                self.review.skip(phase, part, r['key'], f'already in photracs with other {", ".join(info)}: '
                                                        f'not overwritten')
            elif state == 'same':
                self.review.skip(phase, part, r['key'], 'already in photracs, the same')
            else:
                self.review.stored(phase, part)

        self._each('B0', 'sources.yaml', 'record', check, store if write else None)

    # B1: model dating, new and split models --------------------------------------

    def phase_B1(self, write):
        """Model dating (MDT, YI, LN, IA) and the new models (`new: true`) and
        split models (`split_from`) of lens_model_dating.yaml. A photracs
        model gets the export's eight dating fields (the values of track A
        are replaced, IA) unless a hand edit since the end of track A is
        found (then listed, not overwritten); a new model is created with
        name, kind and producer (the company's lens-producer role, created
        when the company has none) and its version `<model key>/v1` with
        empty dating (VY; its lenses come in B3)."""
        f = 'lens_model_dating.yaml'
        seen = set()
        changes = defaultdict(int)

        def check(r, _):
            key = r.get('key')
            if key_kind(key) != 'model':
                return f'key {key!r} is not a model key'
            seen.add(key)
            d = parse_dating(r)
            rid = self.db.id(key)
            if rid is not None:
                if r.get('new') and not _same_dating(self.db.row('camera_lens_model', rid), d):
                    self.review.note('B1', f, CONFLICT, key, 'marked new: true, but photracs has the model')
                if self._hand_edits('B1', f, key, 'model', rid):
                    return 'hand edit since the end of track A: not overwritten (IA)'
                self._dating_conflict(f, key, rid, d)
                return None
            if r.get('split_from'):
                if not self.db.has(r['split_from']):
                    return f'split_from {r["split_from"]} is not a photracs model'
            elif not r.get('new'):
                return 'model not in photracs and not marked new: true / split_from'
            for need in ('name', 'producer', 'kind'):
                if not r.get(need):
                    return f'new model without {need}'
            if len(r['name']) > 255:
                return f'name longer than 255 characters ({len(r["name"])})'
            if key_kind(r['producer']) != 'company' or not self.db.has(r['producer']):
                return f'producer {r["producer"]} is not a photracs company (B6 brings new companies)'
            if r['kind'] not in LISTS['model_kind']:
                return f'kind {r["kind"]!r} not in the lens type list'
            return None

        def store(phase, part, r):
            key = r['key']
            d = parse_dating(r)
            rid = self.db.id(key)
            if rid is not None:
                row = self.db.row('camera_lens_model', rid)
                if _same_dating(row, d):
                    self.review.skip(phase, part, key, 'already in photracs, the same')
                    return
                _count_changes(changes, row, d)
                write_model_dating(self.conn, rid, d)
                self.review.stored(phase, part)
                return
            company = self.db.id(r['producer'])
            producer, created = lens_producer_of_company(self.conn, company)
            if created:
                self.review.note(phase, part, INFO, r['producer'],
                                 f'lens-producer role {producer} created for company {company} (new models need it)')
            mid, vid = create_model(self.conn, key, r['name'], r['kind'], producer, d)
            self.db.ids['model'][key] = mid
            self.db.ids['version'][f'{key}/v1'] = vid
            changes['new models'] += 1
            self.review.stored(phase, part)

        self._each('B1', f, 'record', check, store if write else None)
        db_models = self.db.models_of_makers(self.makers)
        for key in sorted(set(db_models) - seen):
            self.review.note('B1', f, MISSING, key, f'photracs model {db_models[key]["id"]} '
                                                    f'"{db_models[key]["name"]}" has no dating record')
        if changes:
            self.review.note('B1', f, INFO, 'changes', ', '.join(f'{k} {v}' for k, v in sorted(changes.items())))

    def _dating_conflict(self, part, key, rid, d):
        """photracs' own from range (A2b, from year_min / year_max) against the
        export's: replaced by B1 (IA), listed only when they do not overlap."""
        row = self.db.row('camera_lens_model', rid)
        pe, pl = row['from_earliest'], row['from_latest']
        ee, el = d['from_earliest'], d['from_latest']
        if pe is not None and pl is None and el is not None:
            self.review.note('B1', part, INFO, key, f'photracs knows only a lower bound {pe} (from earliest), the '
                                                    f'export gives from {ee}–{el}; reason: "{d["dating_reason"]}"')
        if None in (pe, pl, ee, el):
            return
        if el < pe or ee > pl:
            self.review.note('B1', part, CONFLICT, key, f'from {ee}–{el} in the export, {pe}–{pl} in photracs '
                                                        f'({row["dating_certainty"]}): ranges do not overlap')

    # B2: mounts, generations, formats -----------------------------------------------

    def phase_B2(self, write):
        f = 'mounts.yaml'

        def mount(r, _):
            key = r.get('key')
            if key_kind(key) != 'mount':
                return f'key {key!r} is not a mount key'
            if r.get('kind') not in LISTS['mount_kind']:
                return f'kind {r.get("kind")!r} not in the mount kind list'
            self._numbers('B2', f, key, r)
            self._ref('B2', f, key, 'producer', r.get('producer'))
            self._ref('B2', f, key, 'default_format', r.get('default_format'))
            try:
                fy, _, _, _ = parse_year(r.get('from'), 'from')
                ty, _, _, _ = parse_year(r.get('to'), 'to', allow_ongoing=True)
            except YearError as e:
                return f'years: {e}'
            mid = key[len('mount:'):]
            gens = [g.get('key') for g in r.get('generations') or []]
            if f'{mid}#unknown' not in gens:
                self.review.note('B2', f, FIELD, key, f'no generation {mid}#unknown')
            rid = self.db.id(key)
            if rid is not None:
                row = self.db.row('camera_lens_mount', rid)
                for col, val in (('name', r.get('name')), ('flange_mm', r.get('flange_mm')),
                                 ('from_year', fy), ('to_year', ty)):
                    if val is not None and row[col] is not None and row[col] != val:
                        self.review.note('B2', f, CONFLICT, key, f'{col}: {val!r} in the export, {row[col]!r} in photracs')
                if row['kind'] not in (None, 'UNKNOWN') and row['kind'] != r['kind']:
                    self.review.note('B2', f, CONFLICT, key, f'kind: {r["kind"]} in the export, {row["kind"]} in photracs')
                self._hand_edits('B2', f, key, 'mount', rid)
            return None

        def generation(g, m):
            key, mkey = g.get('key'), m.get('key', '')
            if not isinstance(key, str) or not key.startswith(mkey[len('mount:'):] + '#'):
                return f'generation key {key!r} does not start with {mkey[len("mount:"):]}#'
            try:
                parse_year(g.get('from'), 'from')
                parse_year(g.get('to'), 'to', allow_ongoing=True)
            except YearError as e:
                return f'years: {e}'
            return None

        def fmt(r, _):
            if key_kind(r.get('key')) != 'format':
                return f'key {r.get("key")!r} is not format:'
            self._numbers('B2', 'image_formats.yaml', r['key'], r)
            return None

        def model_format(r, _):
            if not (self.db.has(r['key']) or r['key'] in self.new_models):
                return 'model matches nothing'
            self._ref('B2', 'lens_model.yaml', r['key'], 'format', r.get('format'))
            self._numbers('B2', 'lens_model.yaml', r['key'], r)
            return None

        self._each('B2', f, 'record', mount)
        self._each('B2', f, 'generations', generation)
        self._each('B2', 'image_formats.yaml', 'record', fmt)
        self._each('B2', 'adapters.yaml', 'record', lambda r, _: None)
        self._each('B2', 'lens_model.yaml', 'record', model_format)
        used = {lens.get('mount') for v in self.records('lens.yaml') for lens in v.get('lenses') or []}
        for key in sorted(k for k in used if k and not self.ex['mount'].get(k) and k.startswith('mount:')):
            if self.db.has(key):
                self.review.note('B2', f, MISSING, key, 'mount used by export lenses, in photracs, not in mounts.yaml')

    # B3: versions, lenses, model-wide values ------------------------------------------

    def phase_B3(self, write):
        f = 'lens.yaml'
        replaced = {}
        lens_keys = {}

        def version(v, _):
            key = v.get('key')
            m = VERSION_RE.match(key or '')
            if not m:
                return f'key {key!r} is not <model key>/v<n>'
            if v.get('model') != m.group(1):
                return f'model {v.get("model")} is not the model of the key'
            if not (self.db.has(m.group(1)) or m.group(1) in self.new_models):
                return f'model {m.group(1)} is neither in photracs nor new in lens_model_dating.yaml'
            parse_dating(v)
            self._numbers('B3', f, key, v)
            if v.get('aperture_scale') not in (None, 'F_NUMBER', 'RELATIVE_EXPOSURE'):
                self.review.note('B3', f, INFO, key, f'aperture_scale {v["aperture_scale"]!r} (a new scale name)')
            rid = self.db.id(key)
            if rid is not None:
                self._hand_edits('B3', f, key, 'version', rid)
            return None

        def lens(le, v):
            key, vkey = le.get('key'), v.get('key')
            part = f'{f} lenses'
            if not isinstance(key, str) or not key.startswith(f'{vkey}@'):
                return f'key does not start with its version {vkey}@'
            mount = le.get('mount')
            if key_kind(mount) != 'mount' or not self.known(mount):
                return f'mount {mount!r} matches nothing'
            mid = mount[len('mount:'):]
            gen = le.get('generation')
            if not isinstance(gen, str) or not gen.startswith(f'{mid}#'):
                return f'generation {gen!r} is not of {mount}'
            if not self.known(gen):
                return f'generation {gen} is in neither mounts.yaml nor photracs'
            area = le.get('application_area', 'CAMERA')
            if area not in LISTS['application_area']:
                return f'application_area {area!r} not in the list'
            expect = f'{vkey}@{gen}' + AREA_SUFFIX.get(area, '')
            if not (key == expect or key.startswith(f'{vkey}@{gen}~')):
                self.review.note('B3', part, FIELD, key, f'key does not follow the rule (expected {expect}[~focal])')
            if le.get('focal_kind') not in LISTS['focal_kind']:
                return f'focal_kind {le.get("focal_kind")!r} not in the list'
            if le.get('mount_certainty', 'UNKNOWN') not in CERTAINTY:
                return f'mount_certainty {le.get("mount_certainty")!r} not in the certainty list'
            self._numbers('B3', part, key, le)
            if _num(le.get('focal_min')) and _num(le.get('focal_max')) and le['focal_min'] > le['focal_max']:
                return f'focal_min {le["focal_min"]} > focal_max {le["focal_max"]}'
            parse_dating(le)
            tup = (vkey, mount, gen, le.get('focal_min') if le.get('focal_min') is not None else -1, area)
            if tup in lens_keys:
                return f'same version, mount, generation, focal and area as {lens_keys[tup]} (uk_camera_lens_key)'
            lens_keys[tup] = key
            for n in le.get('notes') or []:
                self._value('B3', part, key, 'notes.kind', n.get('kind'), 'lens_note_kind')
            old = le.get('replaces')
            if old is not None:
                if old in replaced:
                    return f'replaces {old}, already replaced by {replaced[old]}'
                replaced[old] = key
                rid = self.db.id(old)
                if rid is None:
                    self.review.note('B3', part, UNMATCHED, key, f'replaces {old}: no such photracs lens (new row)')
                else:
                    row = self.db.lenses_of_models([old.split('@')[0]]).get(old)
                    if row is not None:
                        vmodel = vkey.split('/v')[0]
                        if row['model'] != vmodel:
                            self.review.note('B3', part, INFO, key, f'replaces {old} of another model {row["model"]} (MV)')
                        if row['mount'] not in (mount, 'mount:unknown') and not old.endswith(OLD_LENS_PSEUDO):
                            self.review.note('B3', part, CONFLICT, key,
                                             f'replaces {old} on {row["mount"]}, the export puts it on {mount}')
                    self._hand_edits('B3', part, key, 'lens', rid)
            return None

        self._each('B3', f, 'record', version)
        self._each('B3', f, 'lenses', lens)
        n_match = sum(1 for o in replaced if self.db.id(o) is not None)
        self.review.note('B3', f, INFO, 'replaces', f'{len(replaced)} lenses carry replaces: {n_match} match a '
                                                    f'photracs lens (updated in place, RP), {len(replaced) - n_match} '
                                                    f'match none')
        # weakness (1) of the pilot: several versions with the same mount set
        for model, vs in self.versions_of.items():
            if len(vs) < 2:
                continue
            sets = [frozenset(le.get('mount') for le in v.get('lenses') or []) for v in vs]
            multi = {m for s_ in sets for m in s_}
            if len(multi) > 1 and len(set(sets)) == 1:
                self.review.note('B3', f, INFO, model, f'{len(vs)} versions all on the same {len(multi)} mounts '
                                                       f'({", ".join(sorted(multi))}): mounts not restricted per '
                                                       f'version?')
        # versions: every model that photracs has keeps /v1
        for model, vs in self.versions_of.items():
            if self.db.has(model) and f'{model}/v1' not in {v.get('key') for v in vs}:
                self.review.note('B3', f, MISSING, model, 'photracs version /v1 has no record in lens.yaml')
        # old lenses that nobody continues (they keep their old key and version /v1)
        exp_models = set(self.versions_of)
        skipped = {s.get('source') for s in (self.files.get(f) or {}).get('skipped') or []}
        for old, row in sorted(self.db.lenses_of_models(exp_models).items()):
            if old not in replaced and old not in skipped:
                self.review.note('B3', f, MISSING, old, f'photracs lens {row["id"]} is replaced by no export lens')
        # UF: model-wide values and the converter factor (lens_model.yaml)
        for r in self.records('lens_model.yaml'):
            mw = r.get('model_wide')
            if mw:
                n = len(self.versions_of.get(r['key'], []))
                if n == 1:
                    self.review.stored('B3', 'lens_model.yaml model_wide')
                else:
                    self.review.skip('B3', 'lens_model.yaml model_wide', r['key'],
                                     f'model-wide {", ".join(k for k in mw if k != "sources")} with {n} versions (UF)')
                    self.review.note('B3', 'lens_model.yaml model_wide', MODEL_WIDE, r['key'],
                                     f'{ {k: v for k, v in mw.items() if k != "sources"} } fits no single version '
                                     f'of {n}')
            if 'converter_factor' in r:
                if _num(r['converter_factor']):
                    self.review.stored('B3', 'lens_model.yaml converter_factor')
                else:
                    self.review.skip('B3', 'lens_model.yaml converter_factor', r['key'],
                                     f'converter_factor {r["converter_factor"]!r} is not a number')

    # B4: shutters and shutter options ----------------------------------------------

    def phase_B4(self, write):
        def shutter(r, _):
            key = r.get('key')
            if key_kind(key) != 'shutter':
                return f'key {key!r} is not shutter:<slug>'
            self._ref('B4', 'shutters.yaml', key, 'producer', r.get('producer'))
            for z in r.get('sizes') or []:
                if not str(z.get('key', '')).startswith(f'{key}:'):
                    self.review.note('B4', 'shutters.yaml', FIELD, z.get('key'), f'size key not under {key}:')
            return None

        def options(le, v):
            key = le['key']
            if le.get('mount') != 'mount:shutter':
                return f'shutter options on a lens on {le.get("mount")}, not on mount:shutter'
            for o in le.get('shutter_options') or []:
                size = o.get('size')
                if size != 'unknown' and not self.known(size):
                    return f'shutter size {size!r} matches nothing'
                if o.get('certainty', 'UNKNOWN') not in CERTAINTY:
                    return f'certainty {o.get("certainty")!r} not in the certainty list'
                extra = set(o) - {'size', 'from', 'to', 'certainty'}
                if extra:
                    self.review.note('B4', 'lens.yaml lenses', FIELD, key,
                                     f'shutter option with extra keys {sorted(extra)} (ignored)')
                parse_year(o.get('from'), 'from')
                parse_year(o.get('to'), 'to')
            return None

        self._each('B4', 'shutters.yaml', 'record', shutter)
        self._each('B4', 'shutters.yaml', 'sizes', lambda z, s: None)
        self._each('B4', 'lens.yaml', 'lenses', options)

    # B6: companies, brands, producers and builders -----------------------------------

    def phase_B6(self, write):
        def company(r, _):
            key = r.get('key')
            if key_kind(key) != 'company':
                return f'key {key!r} is not maker:<id>'
            rid = self.db.id(key)
            if rid is None and not r.get('new'):
                return 'company not in photracs and not marked new: true'
            if rid is not None:
                row = self.db.row('photo_equipment_company', rid)
                if r.get('new'):
                    self.review.note('B6', 'companies.yaml', CONFLICT, key, 'marked new: true, but photracs has it')
                if r.get('name') and r['name'] not in (row['name'], row['full_name']):
                    self.review.note('B6', 'companies.yaml', CONFLICT, key,
                                     f'name "{r["name"]}" in the export, "{row["name"]}" in photracs')
                for col, fld in (('founded_year', 'from'), ('closed_year', 'to')):
                    if r.get(fld) is not None and row[col] is not None and row[col] != r[fld]:
                        self.review.note('B6', 'companies.yaml', CONFLICT, key,
                                         f'{fld} {r[fld]} in the export, {col} {row[col]} in photracs')
                self._hand_edits('B6', 'companies.yaml', key, 'company', rid)
            for rel in r.get('relations') or []:
                target = relation_target(rel)
                if not target:
                    self.review.note('B6', 'companies.yaml', FIELD, key, f'relation without a target: {rel}')
                else:
                    self._ref('B6', 'companies.yaml', key, 'relation to', target)
                self._value('B6', 'companies.yaml', key, 'relation kind', rel.get('kind'), 'company_relation')
                start, end = relation_years(rel)
                for y in (start, end):
                    if y is not None and not isinstance(y, int):
                        self.review.note('B6', 'companies.yaml', FIELD, key, f'relation year {y!r} is not a year')
            return None

        def brand(r, _):
            if key_kind(r.get('key')) != 'brand':
                return f'key {r.get("key")!r} is not brand:'
            for o in r.get('ownerships') or []:
                self._ref('B6', 'brands.yaml', r['key'], 'ownership company', o.get('company'))
                self._value('B6', 'brands.yaml', r['key'], 'ownership kind', o.get('kind'), 'brand_ownership')
            return None

        def producer(r, _):
            key = r['key']
            if not (self.db.has(key) or key in self.new_models):
                return 'model matches nothing'
            p = r.get('producer')
            if p is not None:
                if not self._ref('B6', 'lens_model.yaml', key, 'producer', p):
                    return f'producer {p} matches nothing'
                row = self.db.models_of_makers([p[len('maker:'):]]).get(key) if self.db.has(key) else None
                if self.db.has(key) and row is None:
                    self.review.note('B6', 'lens_model.yaml', CONFLICT, key, f'producer {p} in the export, another '
                                                                            f'company in photracs')
            self._ref('B6', 'lens_model.yaml', key, 'brand', r.get('brand'))
            for b in r.get('builders') or []:
                if b.get('company'):
                    self._ref('B6', 'lens_model.yaml', key, 'builder', b['company'])
            return None

        self._each('B6', 'companies.yaml', 'record', company)
        self._each('B6', 'brands.yaml', 'record', brand)
        self._each('B6', 'lens_model.yaml', 'record', producer)

    # B7: names, texts, model relations ------------------------------------------------

    def phase_B7(self, write):
        f = 'lens_model.yaml'
        seen = set()
        db_models = self.db.models_of_makers(self.makers)

        def model(r, _):
            key = r.get('key')
            if key_kind(key) != 'model':
                return f'key {key!r} is not a model key'
            seen.add(key)
            rid = self.db.id(key)
            if rid is None and key not in self.new_models:
                return 'model neither in photracs nor new in lens_model_dating.yaml'
            if r.get('kind') is not None and r['kind'] not in LISTS['model_kind']:
                return f'kind {r["kind"]!r} not in the lens type list'
            if rid is not None:
                row = self.db.row('camera_lens_model', rid)
                if r.get('name') and r['name'] != row['name']:
                    self.review.note('B7', f, CONFLICT, key, f'name "{r["name"]}" in the export, "{row["name"]}" in photracs')
                if r.get('kind') and row['kind'] and r['kind'] != row['kind']:
                    self.review.note('B7', f, CONFLICT, key, f'kind {r["kind"]} in the export, {row["kind"]} in photracs')
                self._hand_edits('B7', f, key, 'model', rid)
            for n in r.get('names') or []:
                self._value('B7', f, key, 'names.kind', n.get('kind'), 'name_kind')
            for rel in r.get('relations') or []:
                self._value('B7', f, key, 'relation kind', rel.get('kind'), 'model_relation')
                if not (rel.get('to_model') or rel.get('to_maker')):
                    self.review.note('B7', f, FIELD, key, f'relation without to_model / to_maker: {rel}')
                self._ref('B7', f, key, 'relation to_model', rel.get('to_model'))
                self._ref('B7', f, key, 'relation to_maker', rel.get('to_maker'))
            if r.get('summary') and len(r['summary']) > 160:
                self.review.note('B7', f, INFO, key, f'summary of {len(r["summary"])} characters (about 120 asked)')
            return None

        self._each('B7', f, 'record', model)
        for key in sorted(set(db_models) - seen):
            self.review.note('B7', f, MISSING, key, f'photracs model "{db_models[key]["name"]}" has no record')

    # B8: constructions, types, patents ----------------------------------------------------

    def phase_B8(self, write):
        def construction(r, _):
            key = r.get('key')
            if key_kind(key) != 'construction':
                return f'key {key!r} is not construction:'
            self._numbers('B8', 'constructions.yaml', key, r)
            for m in r.get('models') or []:
                self._ref('B8', 'constructions.yaml', key, 'model', m.get('model'))
                self._value('B8', 'constructions.yaml', key, 'link kind', m.get('kind'), 'construction_link')
                self._value('B8', 'constructions.yaml', key, 'link certainty', m.get('certainty'), 'certainty')
            for p in r.get('patents') or []:
                self._ref('B8', 'constructions.yaml', key, 'patent', p.get('patent'))
            self._ref('B8', 'constructions.yaml', key, 'type', r.get('type'))
            for feat in r.get('features') or []:
                self._value('B8', 'constructions.yaml', key, 'feature', feat, 'construction_feature')
            return None

        def patent(r, _):
            key = r.get('key')
            if key != f'patent:{r.get("country")}{r.get("number")}':
                return f'key {key!r} is not patent:<country><number> of its fields (XF P5)'
            if str(r.get('number', '')).startswith('0'):
                self.review.note('B8', 'patents.yaml', FIELD, key, 'number with leading zero')
            return None

        def ctype(r, _):
            if key_kind(r.get('key')) != 'ctype':
                return f'key {r.get("key")!r} is not ctype:'
            self._ref('B8', 'construction_types.yaml', r['key'], 'parent', r.get('parent'))
            return None

        def model_links(r, _):
            self._ref('B8', 'lens_model.yaml', r['key'], 'construction_type', r.get('construction_type'))
            for c in r.get('refuted_constructions') or []:
                self._ref('B8', 'lens_model.yaml', r['key'], 'refuted construction',
                          c.get('construction') if isinstance(c, dict) else c)
            return None

        self._each('B8', 'constructions.yaml', 'record', construction)
        self._each('B8', 'patents.yaml', 'record', patent)
        self._each('B8', 'construction_types.yaml', 'record', ctype)
        self._each('B8', 'lens_model.yaml', 'record', model_links)
        for lk in (self.files.get('constructions.yaml') or {}).get('refuted_links') or []:
            self._ref('B8', 'constructions.yaml refuted_links', lk.get('model'), 'model', lk.get('model'))
            self._ref('B8', 'constructions.yaml refuted_links', lk.get('model'), 'design', lk.get('design'))

    def phase_B9(self, write):
        """B9 copies setup data from lenses.sqlite by design id: no export field."""

    # B10: lines ------------------------------------------------------------------------

    def phase_B10(self, write):
        def line(r, _):
            key = r.get('key')
            if key_kind(key) != 'line':
                return f'key {key!r} is not line:'
            self._value('B10', 'lines.yaml', key, 'kind', r.get('kind'), 'line_kind')
            self._ref('B10', 'lines.yaml', key, 'producer', r.get('producer'))
            self._ref('B10', 'lines.yaml', key, 'parent', r.get('parent'))
            for m in r.get('members') or []:
                self._ref('B10', 'lines.yaml', key, 'member', m)
            return None

        self._each('B10', 'lines.yaml', 'record', line)
        for s in (self.files.get('lines.yaml') or {}).get('system_lines') or []:
            t = s.get('target')
            if t and not self.known(t):
                self.review.note('B10', 'lines.yaml system_lines', UNMATCHED, s.get('line'), f'target {t} matches nothing')

    # B12: sources of the facts (claims later; here: every cited source exists) ---------

    def phase_B12(self, write):
        for name, data in self.files.items():
            if name == 'sources.yaml':
                continue
            levels = [('record', r) for r in data['records']]
            for (f, lvl) in fieldmap.NESTED:
                if f == name:
                    levels += [(lvl, c) for r in data['records'] for c in (r.get(lvl) or [])]
            for lvl, rec in levels:
                cited = list(rec.get('sources') or [])
                for c in rec.get('claims') or []:
                    cited += list(c.get('sources') or [])
                if not ('sources' in rec or 'claims' in rec):
                    continue
                part = name if lvl == 'record' else f'{name} {lvl}'
                # a patent may be cited as a source (request 5.1): it needs a
                # record in patents.yaml, else it is listed (B8 / B12 decide)
                for s in cited:
                    if key_kind(s) == 'patent' and not self.known(s):
                        self.review.note('B12', part, UNMATCHED, rec.get('key', '?'),
                                         f'cites {s}, which is not in patents.yaml')
                missing = [s for s in cited if key_kind(s) != 'patent' and not self.known(s)]
                if missing:
                    self.review.skip('B12', part, rec.get('key', '?'), f'cites sources not in sources.yaml: '
                                                                       f'{", ".join(missing[:3])}')
                else:
                    self.review.stored('B12', part)

    # B13: collection --------------------------------------------------------------------

    def phase_B13(self, write):
        def item(r, _):
            key = r.get('key')
            if key_kind(key) != 'item':
                return f'key {key!r} is not item:'
            what = [f for f in ('lens', 'camera', 'model') if r.get(f)]
            if len(what) != 1:
                return f'needs exactly one of lens / camera / model, has {what or "none"}'
            if r.get('status') not in LISTS['item_status']:
                return f'status {r.get("status")!r} not in the list'
            if r.get('lens') and not self.known(r['lens']):
                return f'lens {r["lens"]} matches no lens of lens.yaml'
            if r.get('model') and not self.known(r['model']):
                return f'model {r["model"]} matches nothing'
            if r.get('camera'):
                self.review.note('B13', 'collection.yaml', INFO, key,
                                 f'camera {r["camera"]}: photracs cameras have no source key yet (camera-key step)')
            if r.get('shutter') and not self.known(r['shutter']):
                self.review.note('B13', 'collection.yaml', UNMATCHED, key, f'shutter {r["shutter"]} matches nothing')
            elif r.get('shutter') and key_kind(r['shutter']) == 'shutter':
                self.review.note('B13', 'collection.yaml', FIELD, key,
                                 f'shutter {r["shutter"]} is a shutter, not a size shutter:<slug>:<size>')
            if isinstance(r.get('fitted_with'), str) and key_kind(r['fitted_with']):
                self.review.note('B13', 'collection.yaml', INFO, key,
                                 f'fitted_with is a key ({r["fitted_with"]}); photracs keeps it as text')
            parse_year(r.get('built'), 'built')
            return None

        self._each('B13', 'collection.yaml', 'record', item)
        for t in (self.files.get('collection.yaml') or {}).get('serial_tables') or []:
            part = 'collection.yaml serial_tables'
            if not self.known(t.get('company')) or t.get('method') not in LISTS['serial_method']:
                self.review.skip('B13', part, t.get('company'), 'company unknown or method not TABLE / LINEAR')
            else:
                self.review.stored('B13', part)

    def phase_B11(self, write):
        """B11 waits for the cameras topic: no export file yet."""

    def phase_B5(self, write):
        """Used-market prices (MU, L18.16): knowhowAi lens-prices/*.yaml, read
        directly (XF P6, export.load_prices), one CameraLensMarketPrice on the
        model per entry with its own Source per thelensdb page (L18.13); a
        model photracs does not have (also not by an old key, RP) is skipped;
        an entry with `variant: true` keeps its name as version text."""
        f = PRICES
        followed = {}

        def model_id(key):
            rid = self.db.id(key)
            if rid is None and key_kind(key) == 'model':
                new = history_lookup(self.conn, key)
                if new is not None:
                    rid = self.db.id(new)
                    if rid is not None:
                        followed[key] = new
            return rid

        def check(r, _):
            key = r.get('key')
            if key_kind(key) != 'model':
                return f'key {key!r} is not a model key'
            if r.get('price_source') != 'thelensdb':
                return f'price source {r.get("price_source")!r} is not thelensdb'
            if model_id(key) is None:
                return 'model not in photracs'
            try:
                price(r)
            except ValueError as e:
                return str(e)
            return None

        def store(phase, part, r):
            state, _, source_state = write_market_price(self.conn, model_id(r['key']), price(r))
            if isinstance(source_state, list):
                self.review.note(phase, part, CONFLICT, f'url:{r["url"]}',
                                 f'source already in photracs with other {", ".join(source_state)}: '
                                 f'not overwritten, the price of {r["key"]} links to it')
            if state == 'same':
                self.review.skip(phase, part, r['key'], 'the model has a price from this page already')
            else:
                self.review.stored(phase, part)

        self._each('B5', f, 'record', check, store if write else None)
        for old, new in sorted(followed.items()):
            self.review.note('B5', f, INFO, old, f'old model key, the price goes to {new} (source key history)')


USED_USD = re.compile(r'^\$(\d{1,3}(?:,\d{3})*|\d+)(?:–\$(\d{1,3}(?:,\d{3})*|\d+))?$')
DATE = re.compile(r'^\d{4}-\d{2}-\d{2}$')


def parse_used_usd(text):
    """'$352–$429' -> (352, 429); a single '$999' -> (999, 999) (XF P6: one
    price format). Raises ValueError."""
    m = USED_USD.match(str(text or '').strip())
    if not m:
        raise ValueError(f'used_usd {text!r} is not "$low–$high" or "$price"')
    low = int(m.group(1).replace(',', ''))
    high = int((m.group(2) or m.group(1)).replace(',', ''))
    if high < low:
        raise ValueError(f'used_usd {text!r}: high below low')
    return low, high


def price(r):
    """The values of one price entry for write_market_price; raises ValueError."""
    low, high = parse_used_usd(r.get('used_usd'))
    url, name, date = r.get('url'), r.get('name'), r.get('date')
    if not isinstance(url, str) or not url.startswith('https://'):
        raise ValueError(f'url {url!r} is not a web address')
    if len(url) > 1000 - len('url:'):
        raise ValueError('url longer than 996 characters')
    if not isinstance(name, str) or not name.strip() or len(name) > 1000:
        raise ValueError('name empty or longer than 1000 characters')
    if not isinstance(date, str) or not DATE.match(date):
        raise ValueError(f'date {date!r} is not YYYY-MM-DD')
    if not isinstance(r.get('variant'), bool):
        raise ValueError(f'variant {r.get("variant")!r} is not true / false')
    return {'low': low, 'high': high, 'currency': 'USD', 'date': date,
            'version_text': name if r['variant'] else None,
            'title': name, 'link': url, 'kind': 'DATABASE'}
