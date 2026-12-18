"""Reading the knowhowAi export files (lenses.md L18.18; request R1, rule G1).

Each file is YAML with the header `export: <file name>`, `format_version: 1`,
`generated`, `makers` and the list `records`; a few files carry extra
top-level lists (`skipped`, `serial_tables`, `system_lines`, ...).
"""
import hashlib
import os

import yaml

try:
    _Loader = yaml.CSafeLoader
except AttributeError:  # pragma: no cover - libyaml missing
    _Loader = yaml.SafeLoader

# The export files in the delivery order of the request (L18.18, KS).
FILES = [
    'mounts.yaml', 'image_formats.yaml', 'adapters.yaml',
    'lens_model_dating.yaml', 'lens.yaml', 'lens_model.yaml',
    'companies.yaml', 'brands.yaml',
    'constructions.yaml', 'construction_types.yaml', 'patents.yaml',
    'shutters.yaml', 'lines.yaml', 'sources.yaml', 'collection.yaml',
]
HEADER = ('export', 'format_version', 'generated', 'makers')
FORMAT_VERSION = 1

# Value lists of the request, section 5.1 (= photracs' enums where one exists).
CERTAINTY = ('SURE', 'PROBABLE', 'GUESSED', 'UNKNOWN')
LISTS = {
    'certainty': CERTAINTY,
    'model_kind': ('NORMAL', 'WIDE', 'TELE', 'ZOOM', 'MACRO', 'FISHEYE', 'MIRROR', 'CONVERTER', 'ENLARGER',
                   'SPECIAL', 'OTHER'),
    'application_area': ('CAMERA', 'ENLARGER', 'CINE', 'PROJECTION'),
    'focal_kind': ('UNIFOCAL', 'VARIOFOCAL', 'RANGE', 'UNKNOWN'),
    'mount_kind': ('BAYONET', 'THREAD', 'BARREL', 'SHUTTER', 'ATTACHMENT', 'FIXED', 'UNKNOWN', 'ADAPTER_SYSTEM'),
    'lens_note_kind': ('COATING', 'FINISH', 'EDITION'),
    'name_kind': ('ENGRAVED', 'CATALOGUE', 'REGIONAL', 'CODE', 'FORMER'),
    'model_relation': ('LICENSED', 'UNLICENSED_COPY', 'BRAND_ONLY', 'TAKEN_OVER', 'UNCLEAR', 'SUCCESSOR'),
    'company_relation': ('TAKEOVER', 'MERGER', 'RENAME', 'CONTRACT', 'DISTRIBUTION', 'SPIN_OFF', 'PARTNER'),
    'brand_ownership': ('OWNER', 'LICENCE'),
    'construction_link': ('OWN_DESIGN', 'TYPE_EXAMPLE'),
    'construction_feature': ('SYMMETRIC', 'AIR_SPACED', 'CEMENTED', 'CONVERTIBLE_SET', 'SOFT_FOCUS', 'ASPHERICAL',
                             'ED', 'INTERNAL_FOCUSING'),
    'line_kind': ('SERIES', 'SYSTEM', 'GROUP'),
    'source_kind': ('BOOK', 'ALMANAC', 'CATALOGUE', 'DEALER', 'EXHIBITION', 'WEBSITE', 'DATABASE', 'OWN_OBSERVATION'),
    'serial_method': ('TABLE', 'LINEAR'),
    'item_status': ('OWNED', 'WISHED', 'SOLD'),
}


class ExportError(Exception):
    """The file cannot be read as an export file (header, not a list ...)."""


def sha256(path):
    with open(path, 'rb') as f:
        return hashlib.sha256(f.read()).hexdigest()


def load_file(path):
    """The parsed file; raises ExportError when the G1 header is broken."""
    name = os.path.basename(path)
    with open(path, encoding='utf-8') as f:
        data = yaml.load(f, Loader=_Loader)
    if not isinstance(data, dict):
        raise ExportError(f'{name}: not a YAML mapping')
    missing = [h for h in HEADER if h not in data]
    if missing:
        raise ExportError(f'{name}: header without {", ".join(missing)}')
    if data['export'] != name:
        raise ExportError(f'{name}: header says export: {data["export"]}')
    if data['format_version'] != FORMAT_VERSION:
        raise ExportError(f'{name}: format_version {data["format_version"]}, expected {FORMAT_VERSION}')
    records = data.get('records')
    if not isinstance(records, list) or not all(isinstance(r, dict) for r in records):
        raise ExportError(f'{name}: records is not a list of mappings')
    return data


# knowhowAi `lens-prices/<maker>.yaml` (decision XF P6): read directly, there
# is no export file for used-market prices. Kept under this pseudo file name.
PRICES = 'lens-prices'


def load_prices(folder):
    """The used-market prices of knowhowAi `lens-prices/*.yaml` (phase B5;
    lenses.md L18.16, decision XF P6). Each file maps a model id (the model
    source key without `lens:`) to its price sources (today only
    `thelensdb`) with date, name, url, used_usd and variant. Returns the
    parsed data as one pseudo export file {'export', 'records'} with one
    record per model and price source (key `lens:<id>`, the source in
    `price_source`), and the `sha256sum` lines of the files read (the same
    text as the snapshot's SHA256SUMS)."""
    records, sums = [], []
    for name in sorted(os.listdir(folder)):
        if not name.endswith('.yaml'):
            continue
        path = os.path.join(folder, name)
        sums.append(f'{sha256(path)}  {name}\n')
        with open(path, encoding='utf-8') as f:
            data = yaml.load(f, Loader=_Loader)
        if data is None:
            continue
        if not isinstance(data, dict):
            raise ExportError(f'{PRICES}/{name}: not a YAML mapping')
        for model, sources in data.items():
            if not isinstance(sources, dict):
                raise ExportError(f'{PRICES}/{name}: {model}: not a mapping of price sources')
            for src, entry in sources.items():
                if not isinstance(entry, dict):
                    raise ExportError(f'{PRICES}/{name}: {model}.{src}: not a mapping')
                rec = {'key': f'lens:{model}', 'price_source': src}
                rec.update(entry)
                records.append(rec)
    return {'export': PRICES, 'records': records}, ''.join(sums)


def load_dir(folder):
    """{file name: parsed file} for every known export file in the folder, plus
    the list of unknown .yaml files (listed, never read)."""
    files, unknown = {}, []
    for name in sorted(os.listdir(folder)):
        if not name.endswith('.yaml'):
            continue
        if name in FILES:
            files[name] = load_file(os.path.join(folder, name))
        else:
            unknown.append(name)
    return files, unknown


# --- years (rule G9) -------------------------------------------------------

class YearError(ValueError):
    pass


def _year(v, what):
    if isinstance(v, bool) or not isinstance(v, int):
        raise YearError(f'{what}: {v!r} is not a year')
    return v


def parse_year(value, what, allow_ongoing=False):
    """G9 form -> (earliest, latest, circa, ongoing); None -> all empty."""
    if value is None:
        return None, None, False, False
    if value == 'ongoing':
        if not allow_ongoing:
            raise YearError(f'{what}: ongoing only in "to"')
        return None, None, False, True
    if isinstance(value, dict):
        extra = set(value) - {'earliest', 'latest', 'circa'}
        if extra:
            raise YearError(f'{what}: unknown keys {sorted(extra)}')
        e = _year(value.get('earliest'), what) if value.get('earliest') is not None else None
        l_ = _year(value.get('latest'), what) if value.get('latest') is not None else None
        if e is not None and l_ is not None and e > l_:
            raise YearError(f'{what}: earliest {e} after latest {l_}')
        circa = value.get('circa', False)
        if not isinstance(circa, bool):
            raise YearError(f'{what}: circa {circa!r} is not true/false')
        return e, l_, circa, False
    y = _year(value, what)
    return y, y, False, False


def parse_dating(rec, from_field='from', to_field='to'):
    """The eight dating fields of MDT (L18.12) from a record, checked by the
    photracs save rules: earliest <= latest, the earliest from year <= the
    latest to year, ongoing only without to years. Raises YearError."""
    fe, fl, fc, _ = parse_year(rec.get(from_field), from_field)
    te, tl, tc, ongoing = parse_year(rec.get(to_field), to_field, allow_ongoing=True)
    if tc:
        raise YearError(f'{to_field}: circa is only stored for "from"')
    if fe is not None and tl is not None and fe > tl:
        raise YearError(f'from {fe} after to {tl}')
    cert = rec.get('dating_certainty', 'UNKNOWN')
    if cert not in CERTAINTY:
        raise YearError(f'dating_certainty {cert!r} not in the certainty list')
    reason = rec.get('dating_reason')
    if reason is not None and len(reason) > 255:
        raise YearError(f'dating_reason longer than 255 characters ({len(reason)})')
    return {'from_earliest': fe, 'from_latest': fl, 'from_circa': fc,
            'to_earliest': te, 'to_latest': tl, 'to_ongoing': ongoing,
            'dating_certainty': cert, 'dating_reason': reason}


def name_years(n):
    """(from_year, to_year, note) of a name-list entry (B7, ND). A name's
    years are plain years; a `from` given as a range or circa (G9; 6 names of
    the full export) keeps its earliest year and says the rest in the note,
    e.g. "from c. 1976" or "from 1987–1989"."""
    fe, fl, fc, _ = parse_year(n.get('from'), 'name from')
    te, tl, tc, ongoing = parse_year(n.get('to'), 'name to')
    if te != tl or tc:
        raise YearError(f'name to {n.get("to")!r}: only a plain year is stored')
    note = None
    if fe is not None and (fe != fl or fc):
        span = str(fe) if fl in (None, fe) else f'{fe}–{fl}'
        note = f'from {"c. " if fc else ""}{span}'
    if fe is not None and te is not None and fe > te:
        raise YearError(f'from {fe} after to {te}')
    return fe, te, note


def relation_years(rel):
    """Years of a company relation (companies.yaml). The pilot wrote the
    start year as `from` (and `to` is the target maker); from the full run
    on the years are `from_year` / `to_year`. Both forms are accepted; a
    `to` that is not a maker key is a year (old form)."""
    start = rel.get('from_year', rel.get('from'))
    end = rel.get('to_year')
    if end is None and rel.get('to') is not None and not str(rel.get('to')).startswith('maker:'):
        end = rel.get('to')
    return start, end


def relation_target(rel):
    t = rel.get('to')
    return t if isinstance(t, str) and t.startswith('maker:') else rel.get('to_maker')
