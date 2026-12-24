#!/usr/bin/env python3
# side: framework
"""Compare two gate runs: the same checks, the same counts, the same tests.

The proof tool of the gate speed work (impl-speed GS7, plan 7; spec
testing.md T11): an old (serial, one UI run) and a new (parallel, sharded)
run of photracs/tools/gate.sh or cyrodracs/tools/gate.sh on the same
commits must give the same result.

  tools/gate-compare.py OLD NEW [OLD_REPORTS NEW_REPORTS] [--quiet]

OLD / NEW: the console output of a gate run (saved with tee or >), or a
folder holding it as console.log (and, optionally, the run's surefire
reports in reports/<suite>/TEST-*.xml). OLD_REPORTS / NEW_REPORTS: report
folders given explicitly (per-suite subfolders, or TEST-*.xml directly).

Compared:
  1. the verdict line ("gate full: GREEN" / "RED"; none when interrupted);
  2. the set of check lines (state + text) of the summary, texts masked:
     paths, hashes, times and dates, "(rc N, see <log>)", "--stage <stage>",
     "(as at start)", the "(N shards)" suffix of "UI backend.log: …";
     lines that only a sharded run has ("UI shards: …", "UI tests shard
     k/n: …") are listed, not compared;
  3. the test counts per suite ("<suite> tests: P passed, F failed, S
     skipped", also behind "framework gate: ");
  4. with reports: per suite the set of test cases (class#name) and the
     outcome of each (the union of the UI shards = the unsharded report).
Not compared, only shown: the timing tables (lane, seconds, state, start;
DONE build lanes, "not run"), the wall time, and the lines of a red or
stopped run ("prepare: red", "stage A: red, stage B does not start",
"not run (stage A is red): …", "--fail-fast: …", "interrupted", "REFUSED").

Exit 0 = the same result, 1 = a difference, 2 = usage / unreadable input.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

SUMMARY = re.compile(r"^(?:small framework )?gate (?:fast|full)(?: \([a-z ]+\))? summary  \(")
VERDICT = re.compile(r"^(?:small framework )?gate (fast|full)(?: \([a-z ]+\))?: (GREEN|RED)\b")
CHECK = re.compile(r"^ {0,2}(PASS|FAIL|SKIP)  (.*)$")
TIMING_HEAD = re.compile(r"^(?:timings \(|framework gate lanes \()")
TIMING_ROW = re.compile(r"^  (\S+)\s+([0-9.]+|-)\s+(PASS|FAIL|SKIP|DONE|not run)(?:\s+start\s+\+?(\d+))?")
WALL = re.compile(r"^  wall time\s+([0-9.]+)")
NOTRUN = re.compile(r"^  not run \(([^)]*)\): (.*)$")
EVENTS = [
    re.compile(r"^prepare: red\b.*"),
    re.compile(r"^stage A: red\b.*"),
    re.compile(r"^\[[0-9:]+\] --fail-fast: .*"),
    re.compile(r"^gate: interrupted .*"),
    re.compile(r"^REFUSED  .*"),
    re.compile(r"^gate: WARNING .*"),
]
COUNTS = re.compile(r"^(?:framework gate: )?(\S+) tests: (\d+) passed, (\d+) failed, (\d+) skipped")
SHARD_ONLY = re.compile(r"^(UI shards: |UI tests shard \d+/\d+: )")

MASKS = [
    (re.compile(r" \(as at start\)"), ""),
    (re.compile(r" \(\d+ shards\)$"), ""),
    (re.compile(r" --stage \S+"), ""),
    (re.compile(r"\(rc \d+, see [^)]*\)"), "(rc *, see *)"),
    (re.compile(r"\(rc \d+\)"), "(rc *)"),
    (re.compile(r"(?<![\w.-])/[^\s)'\";,]+"), "<path>"),
    (re.compile(r"\b\d{4}-\d{2}-\d{2}[T ]\d{2}[:-]\d{2}(?:[:-]\d{2})?\b"), "<date>"),
    (re.compile(r"\b\d{2}\.\d{2}\. \d{2}:\d{2}\b"), "<date>"),
    (re.compile(r"\b[0-9a-f]{7,40}\b\+?"), "<hash>"),
    (re.compile(r"\b\d+m\d{2}s\b"), "<t>"),
    (re.compile(r"\b\d+(?:\.\d+)? ?(?:ms|s|min)\b"), "<t>"),
]


def mask(text):
    text = text.rstrip()
    for rx, rep in MASKS:
        text = rx.sub(rep, text)
    return text


def read_run(arg):
    """-> dict(verdict, checks [(state, text)], counts, timings, wall, events, reports dir, source)"""
    reports = None
    path = arg
    if os.path.isdir(arg):
        path = os.path.join(arg, "console.log")
        if os.path.isdir(os.path.join(arg, "reports")):
            reports = os.path.join(arg, "reports")
    try:
        with open(path, encoding="utf-8", errors="replace") as fh:
            lines = fh.read().splitlines()
    except OSError as e:
        sys.exit(f"gate-compare: cannot read {path}: {e}")
    start = None
    for i, line in enumerate(lines):
        if SUMMARY.match(line):
            start = i            # the last summary = the top-level gate's
    run = {"source": path, "reports": reports, "verdict": "none", "mode": "", "checks": [],
           "counts": {}, "timings": [], "wall": None, "events": [], "summary": start is not None}
    body = lines[start + 1:] if start is not None else lines
    if start is not None:   # the lines of a red or stopped run come before the summary
        run["events"] += [l.strip() for l in lines[:start] if any(rx.match(l) for rx in EVENTS)]
    in_timing = False
    for line in body:
        m = VERDICT.match(line)
        if m:
            run["mode"], run["verdict"] = m.group(1), m.group(2)
            in_timing = False
            continue
        if TIMING_HEAD.match(line):
            in_timing = True
            continue
        if in_timing:
            m = WALL.match(line)
            if m:
                run["wall"] = float(m.group(1))
                continue
            m = NOTRUN.match(line)
            if m:
                run["events"].append(f"not run ({m.group(1)}): {m.group(2)}")
                continue
            m = TIMING_ROW.match(line)
            if m:
                run["timings"].append((m.group(1), m.group(2), m.group(3), m.group(4)))
                continue
            if line.startswith("  "):
                continue
            in_timing = False
        if any(rx.match(line) for rx in EVENTS):
            run["events"].append(line.strip())
            continue
        m = CHECK.match(line)
        # in the summary the lines are indented by two; without a summary
        # (interrupted run) the live lines start at column 0
        if m and (start is None) == (not line.startswith("  ")):
            state, text = m.group(1), m.group(2)
            run["checks"].append((state, text))
            c = COUNTS.match(text)
            if c:
                run["counts"][c.group(1)] = tuple(int(x) for x in c.group(2, 3, 4))
    return run


def read_reports(folder):
    """folder -> {suite: {case: outcome}}; per-suite subfolders or TEST-*.xml directly"""
    out = {}
    if not folder:
        return out
    subs = [d for d in sorted(glob.glob(os.path.join(folder, "*"))) if os.path.isdir(d)]
    groups = [(os.path.basename(d), d) for d in subs] or [("reports", folder)]
    for suite, d in groups:
        cases = {}
        for f in sorted(glob.glob(os.path.join(d, "**", "TEST-*.xml"), recursive=True)):
            try:
                root = ET.parse(f).getroot()
            except ET.ParseError as e:
                sys.exit(f"gate-compare: unreadable report {f}: {e}")
            for tc in root.iter("testcase"):
                name = f"{tc.get('classname', '')}#{tc.get('name', '')}"
                if tc.find("failure") is not None:
                    st = "failure"
                elif tc.find("error") is not None:
                    st = "error"
                elif tc.find("skipped") is not None:
                    st = "skipped"
                else:
                    st = "pass"
                cases[name] = st
        out[suite] = cases
    return out


def main(argv):
    quiet = "--quiet" in argv
    args = [a for a in argv if a != "--quiet"]
    if len(args) not in (2, 4) or any(a in ("-h", "--help") for a in args):
        print(__doc__.split("Compared:")[0].strip(), file=sys.stderr)
        return 2
    old, new = read_run(args[0]), read_run(args[1])
    if len(args) == 4:
        old["reports"], new["reports"] = args[2], args[3]
    diffs = []
    say = (lambda *a: None) if quiet else print

    say(f"old: {old['source']}  ({old['verdict']}, {len(old['checks'])} check lines"
        f"{', wall ' + str(int(old['wall'])) + ' s' if old['wall'] else ''})")
    say(f"new: {new['source']}  ({new['verdict']}, {len(new['checks'])} check lines"
        f"{', wall ' + str(int(new['wall'])) + ' s' if new['wall'] else ''})")
    for r, n in ((old, "old"), (new, "new")):
        if not r["summary"]:
            say(f"note: {n} has no summary (interrupted or refused?): its live lines are compared")

    # 1. verdict
    if old["verdict"] != new["verdict"]:
        diffs.append(f"verdict: old {old['verdict']}, new {new['verdict']}")

    # 2. check lines
    def keyed(run):
        keep, shard = set(), []
        for st, text in run["checks"]:
            if SHARD_ONLY.match(text):
                shard.append(f"{st}  {text}")
            else:
                keep.add((st, mask(text)))
        return keep, shard
    ok_, oshard = keyed(old)
    nk, nshard = keyed(new)
    for st, t in sorted(ok_ - nk, key=lambda x: x[1]):
        diffs.append(f"check only in old: {st}  {t}")
    for st, t in sorted(nk - ok_, key=lambda x: x[1]):
        diffs.append(f"check only in new: {st}  {t}")
    for n, lines in (("old", oshard), ("new", nshard)):
        for l in lines:
            say(f"shard line ({n}, not compared): {l}")

    # 3. counts per suite
    for s in sorted(set(old["counts"]) | set(new["counts"])):
        a, b = old["counts"].get(s), new["counts"].get(s)
        if a != b:
            fmt = lambda c: "/".join(map(str, c)) if c else "none"
            diffs.append(f"counts {s}: old {fmt(a)}, new {fmt(b)}")
    if old["counts"] == new["counts"] and old["counts"]:
        say("counts: " + ", ".join(f"{s} {'/'.join(map(str, c))}" for s, c in sorted(old["counts"].items())))

    # 4. test cases from the reports
    if old["reports"] and new["reports"]:
        orep, nrep = read_reports(old["reports"]), read_reports(new["reports"])
        for s in sorted(set(orep) | set(nrep)):
            a, b = orep.get(s, {}), nrep.get(s, {})
            only_o, only_n = sorted(set(a) - set(b)), sorted(set(b) - set(a))
            changed = sorted(c for c in set(a) & set(b) if a[c] != b[c])
            for c in only_o:
                diffs.append(f"test only in old ({s}): {c}")
            for c in only_n:
                diffs.append(f"test only in new ({s}): {c}")
            for c in changed:
                diffs.append(f"test outcome ({s}): {c}: old {a[c]}, new {b[c]}")
            if not (only_o or only_n or changed):
                say(f"tests {s}: the same {len(a)} test cases with the same outcomes")
    elif old["reports"] or new["reports"]:
        diffs.append("reports: given for only one run")

    # shown, not compared
    for r, n in ((old, "old"), (new, "new")):
        done = [t[0] for t in r["timings"] if t[2] == "DONE"]
        notrun = [t[0] for t in r["timings"] if t[2] == "not run"]
        if done:
            say(f"{n}: build lanes DONE: {' '.join(done)}")
        if notrun:
            say(f"{n}: lanes not run: {' '.join(notrun)}")
        for e in r["events"]:
            say(f"{n}: {e}")

    if diffs:
        for d in diffs:
            print(d)
        print(f"gate-compare: DIFFERENT ({len(diffs)} difference(s))")
        return 1
    print(f"gate-compare: SAME (verdict {new['verdict']}, {len(nk)} checks, "
          f"{len(new['counts'])} suites with counts"
          f"{', test cases compared' if old['reports'] and new['reports'] else ''})")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
