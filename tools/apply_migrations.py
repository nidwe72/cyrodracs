#!/usr/bin/env python3
# side: framework
"""Runner behind tools/apply-migrations.sh (separation phase S1, decision L3;
how-to: cyrodracs_docs dev/howtos.md, "Write and apply a database migration").

  apply_migrations.py [--app-folder DIR] <db>           apply every pending script
  apply_migrations.py [--app-folder DIR] <db> --check   list applied/pending, change no migration
  apply_migrations.py --print-last-legacy               print LAST_LEGACY (for the test)

Scripts: framework/src/main/resources/db/migrations/V<nnnn>__<name>.sql|.py
of this repo (the framework module) and the application's A<nnnn>__<name>.sql|.py in the folder
given by --app-folder (separation phase S4c0). Without --app-folder only the
framework scripts count (S4c1: the framework names no application folder;
the application runs its wrapper, e.g. photracs/tools/apply-migrations.sh in
the photracs repo, which passes its own).
One number sequence across both folders, applied in number order. A number
found twice or a letter that does not match its folder stops everything.

Ledger db_migration(version, name, sha256, applied_at), created if missing.
Same rule as MigrationLedger.problems() (R5-Q1, CQ, L1):
- rows that count for a file: its own name; for an A file with a number up to
  LAST_LEGACY also V<nnnn>. Two such rows: stop. A row whose sha256 differs
  from the file: stop (exit 3; scripts are never edited after they were
  applied). A row that matches no file: stop before running anything.
- the row written for a legacy number is always V<nnnn>: a .sql script's row
  is written as V<nnnn>; a .py script writes its own row, and when it wrote
  A<nnnn> (old V0009 takes its VERSION from its file name) the runner renames
  it to V<nnnn> right after. Every other script is recorded under its own name.

.sql: run with `sqlite3 -bail` inside one transaction together with its ledger
      row (the script itself must not contain BEGIN/COMMIT).
.py:  run as `python3 <script> <db>`; the script writes its own ledger row.
      One named exception, rule V0067 (bug fix FB5, 0.4.0): V0067__entity_type_kinds_text.py
      checks "number 0066 in the ledger" as its predecessor, but 0066 is an
      application's script (photracs' A0066), so on any other application's
      database it stops with "needs 0066". The file can never change (sha256),
      so for exactly this file the runner loads it as a module, calls its
      migrate(conn, report) in one transaction (it accepts the old and the new
      java_type and checks its own result) and writes the ledger row itself
      (V0067, the file's sha256). Every other .py runs as above. New .py
      scripts check the previous script of their own side (how-to, "Rules for
      a new script").

Before the first pending script the database is backed up (sqlite3 .backup)
into $BACKUPS (default <workspace>/cyrodracs_db/backups; workspace locator:
$CYRODRACS_WORKSPACE, else the first folder above this script holding
cyrodracs_db/)/<file>_<timestamp>_pre_<V|A><nnnn>.db.

Exit: 0 ok (also with --check when scripts are pending: read the last line,
"<n> pending"), 1 usage, 2 a script failed, 3 an applied script was changed,
4 scripts and ledger do not fit together (refused before running anything).
"""
import hashlib
import os
import re
import sqlite3
import subprocess
import sys
import time

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RESOURCES = os.path.join(REPO, 'framework', 'src', 'main', 'resources', 'db')  # module framework/ (playground D2a)
APP_FOLDER_LABEL = 'db/migrations-app'
LEDGER_JAVA = os.path.join(REPO, 'framework', 'src', 'main', 'java', 'sciens', 'cyrodracs', 'migration', 'MigrationLedger.java')
FILE = re.compile(r'^([VA])(\d{4})__([A-Za-z0-9_]+)\.(sql|py)$')


class Stop(Exception):
    def __init__(self, message, code=4):
        super().__init__(message)
        self.code = code


def last_legacy():
    """LAST_LEGACY from MigrationLedger.java: one source for Java and the runner."""
    with open(LEDGER_JAVA, encoding='utf-8') as fh:
        m = re.search(r'\bLAST_LEGACY\s*=\s*(\d+)\s*;', fh.read())
    if not m:
        raise Stop(f'LAST_LEGACY not found in {LEDGER_JAVA}', 1)
    return int(m.group(1))


def workspace():
    """The workspace folder (cyrodracs_docs dev/howtos.md, "Find the workspace
    from a script or test"): $CYRODRACS_WORKSPACE, else the first folder above
    this script that holds cyrodracs_db/."""
    env = os.environ.get('CYRODRACS_WORKSPACE')
    if env:
        return os.path.abspath(env)
    d = os.path.dirname(os.path.abspath(__file__))
    while True:
        if os.path.isdir(os.path.join(d, 'cyrodracs_db')):
            return d
        parent = os.path.dirname(d)
        if parent == d:
            raise Stop('workspace not found (no cyrodracs_db/ above the runner; set CYRODRACS_WORKSPACE)', 1)
        d = parent


def folders(app_folder):
    """(folder, label, letter) of the V and (with an app folder) the A scripts."""
    out = [(os.path.join(RESOURCES, 'migrations'), 'db/migrations', 'V')]
    if app_folder is not None:
        app = os.path.abspath(app_folder)
        # an application's resources folder db/migrations-app shows under that name
        label = APP_FOLDER_LABEL if app.replace(os.sep, '/').endswith('/' + APP_FOLDER_LABEL) \
            else app_folder.rstrip('/')
        out.append((app, label, 'A'))
    return out


def scripts(app_folder=None):
    out = {}
    for d, label, letter in folders(app_folder):
        if not os.path.isdir(d):
            if letter == 'A':
                raise Stop(f'--app-folder {app_folder}: no such folder', 1)
            continue
        for f in sorted(os.listdir(d)):
            m = FILE.match(f)
            if not m:
                continue
            if m.group(1) != letter:
                raise Stop(f'{label}/{f}: only {letter} scripts belong in this folder')
            n = int(m.group(2))
            if n in out:
                raise Stop(f'migration number {n:04d} found twice: {out[n]["folder"]}/{out[n]["file"]} and {label}/{f}')
            path = os.path.join(d, f)
            with open(path, 'rb') as fh:
                sha = hashlib.sha256(fh.read()).hexdigest()
            out[n] = dict(file=f, folder=label, path=path, letter=letter, n=n,
                          id=f'{letter}{n:04d}', name=m.group(3), kind=m.group(4), sha=sha)
    return dict(sorted(out.items()))


def ledger_names(s, legacy):
    """The ledger rows that count for script s (own name; V<n> too for a legacy A number)."""
    names = [s['id']]
    if s['letter'] == 'A' and s['n'] <= legacy:
        names.append(f'V{s["n"]:04d}')
    return names


def row_name(s, legacy):
    """The name a script's row gets: V<n> for a legacy number (L1), else its own."""
    return f'V{s["n"]:04d}' if s['n'] <= legacy else s['id']


def read_ledger(conn):
    return {r[0]: (r[1], r[2]) for r in conn.execute('SELECT version, name, sha256 FROM db_migration')}


def resolve(scr, led, legacy):
    """-> {number: row name or None}. Stops on two rows for one file, a changed
    script, or rows that match no file."""
    state, claimed = {}, set()
    for n, s in scr.items():
        hits = [c for c in ledger_names(s, legacy) if c in led]
        if len(hits) > 1:
            raise Stop(f'{s["file"]} has two ledger rows {hits}')
        if hits:
            if led[hits[0]][1] != s['sha']:
                raise Stop(f'{s["file"]} was changed after it was applied (ledger {led[hits[0]][1]}, '
                           f'file {s["sha"]}). Never edit an applied script; write a new one.', 3)
            claimed.add(hits[0])
        state[n] = hits[0] if hits else None
    orphans = sorted(set(led) - claimed)
    if orphans:
        raise Stop('ledger rows that match no file: ' + ', '.join(f'{v}__{led[v][0]}' for v in orphans)
                   + ' (refused before running anything)')
    return state


def backup(db, s):
    folder = os.environ.get('BACKUPS') or os.path.join(workspace(), 'cyrodracs_db', 'backups')
    os.makedirs(folder, exist_ok=True)
    stem = os.path.splitext(os.path.basename(db))[0]
    target = os.path.join(folder, f'{stem}_{time.strftime("%Y%m%d_%H%M%S")}_pre_{s["id"]}.db')
    r = subprocess.run(['sqlite3', db, f".backup '{target}'"], capture_output=True, text=True)
    if r.returncode:
        raise Stop(f'backup to {target} failed: {r.stderr.strip()}', 2)
    print(f'backup   {target}')
    return target


# Rule V0067 (header): this script runs in-process, without its predecessor check
IN_PROCESS = {'V0067__entity_type_kinds_text.py'}


def apply_in_process(conn, s, row, backed_up):
    """Loads the script as a module, runs its migrate(conn, report) in one
    transaction with the ledger row (rule V0067)."""
    import importlib.util
    spec = importlib.util.spec_from_file_location(f'migration_{s["id"]}', s['path'])
    module = importlib.util.module_from_spec(spec)
    dont_write = sys.dont_write_bytecode
    sys.dont_write_bytecode = True
    try:
        spec.loader.exec_module(module)
    finally:
        sys.dont_write_bytecode = dont_write
    report = []
    conn.execute('BEGIN')
    try:
        module.migrate(conn, report)
        conn.execute("INSERT INTO db_migration(version, name, sha256, applied_at) VALUES (?, ?, ?, datetime('now'))",
                     (row, s['name'], s['sha']))
        conn.execute('COMMIT')
    except BaseException as e:
        conn.execute('ROLLBACK')
        if isinstance(e, getattr(module, 'Stop', ())):
            raise Stop(f'{s["file"]} failed: {e}; nothing of it was applied (restore: {backed_up})', 2)
        raise
    for line in report:
        print(f'  {line}')


def apply_one(conn, db, s, legacy, backed_up):
    row = row_name(s, legacy)
    if s['file'] in IN_PROCESS:
        apply_in_process(conn, s, row, backed_up)
    elif s['kind'] == 'sql':
        with open(s['path'], encoding='utf-8') as fh:
            body = fh.read()
        sql = (f"BEGIN;\n{body}\n;\nINSERT INTO db_migration(version, name, sha256, applied_at) "
               f"VALUES ('{row}', '{s['name']}', '{s['sha']}', datetime('now'));\nCOMMIT;\n")
        r = subprocess.run(['sqlite3', '-bail', db], input=sql, text=True)
        if r.returncode:
            raise Stop(f'{s["file"]} failed; nothing of it was applied (restore: {backed_up})', 2)
    else:
        env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1')
        r = subprocess.run([sys.executable, s['path'], db], env=env)
        if r.returncode:
            raise Stop(f'{s["file"]} failed (restore: {backed_up})', 2)
        led = read_ledger(conn)
        hits = [c for c in ledger_names(s, legacy) if c in led]
        if len(hits) != 1:
            raise Stop(f'{s["file"]} did not write its ledger row (looked for {ledger_names(s, legacy)}, '
                       f'found {hits}; restore: {backed_up})', 2)
        if hits[0] != row:
            with conn:
                conn.execute('UPDATE db_migration SET version = ? WHERE version = ?', (row, hits[0]))
            print(f'renamed  ledger row {hits[0]} -> {row}')
    print(f'applied  {s["file"]}')


def main(argv):
    if argv[1:] == ['--print-last-legacy']:
        print(last_legacy())
        return 0
    args, app_folder = list(argv[1:]), None
    if '--app-folder' in args:
        i = args.index('--app-folder')
        if i + 1 >= len(args):
            print('usage: apply-migrations.sh [--app-folder DIR] <db> [--check]', file=sys.stderr)
            return 1
        app_folder = args[i + 1]
        del args[i:i + 2]
    if len(args) not in (1, 2) or (len(args) == 2 and args[1] != '--check') or args[0].startswith('--'):
        print('usage: apply-migrations.sh [--app-folder DIR] <db> [--check]', file=sys.stderr)
        return 1
    db, check = args[0], len(args) == 2
    if not os.path.isfile(db):
        print(f'apply-migrations: no database file {db}', file=sys.stderr)
        return 1
    legacy = last_legacy()
    scr = scripts(app_folder)
    conn = sqlite3.connect(db, isolation_level=None)
    try:
        conn.execute('CREATE TABLE IF NOT EXISTS db_migration (version TEXT PRIMARY KEY, name TEXT NOT NULL, '
                     'sha256 TEXT NOT NULL, applied_at TEXT NOT NULL)')
        state = resolve(scr, read_ledger(conn), legacy)
        pending = [n for n in scr if state[n] is None]
        if check:
            for n, s in scr.items():
                print(f'{"applied " if state[n] else "pending "} {s["folder"]}/{s["file"]}'
                      + (f'  (ledger row {state[n]})' if state[n] and state[n] != s['id'] else ''))
            print(f'{len(pending)} pending')
            return 0
        backed_up = None
        for n in pending:
            if backed_up is None:
                backed_up = backup(db, scr[n])
            apply_one(conn, db, scr[n], legacy, backed_up)
        if not pending:
            print(f'up to date: {db}')
        return 0
    finally:
        conn.close()


if __name__ == '__main__':
    try:
        sys.exit(main(sys.argv))
    except Stop as e:
        print(f'apply-migrations: {e}', file=sys.stderr)
        sys.exit(e.code)
