#!/usr/bin/env bash
# side: framework
# Tests of the gates' shared job runner tools/gate-lib.sh (impl-speed GS1)
# with fake lanes (sleep, echo, exit codes): result order, timings, failure
# report, --fail-fast, GATE_JOBS, a crashed lane, TERM/INT stopping every
# lane's processes, the gate lock. No real suite runs; about 30 s.
#
#   tools/test-gate-lib.sh        exit 0 = all green, 1 = a test failed
set -uo pipefail
HERE="$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
LIB="$HERE/gate-lib.sh"
T="$(mktemp -d "${TMPDIR:-/tmp}/test-gate-lib.XXXXXX")"
trap 'rm -rf "$T"' EXIT
FAILS=0; N=0
check() {  # name condition…
  local name="$1"; shift; N=$((N + 1))
  if "$@"; then echo "ok    $name"; else echo "FAIL  $name"; FAILS=$((FAILS + 1)); fi
}
contains() { grep -qF -- "$2" "$1"; }
lacks() { ! grep -qF -- "$2" "$1"; }

# A fake gate: sources the lib, runs the lanes named in $LANES ("name:kind"),
# prints the summary like the gates do. Kinds: pass, skip, fail, slowN (sleep
# N/10 s then PASS), crash (kill itself), hang (a child sleeping 30 s),
# stubborn (ignores TERM).
cat > "$T/fake-gate.sh" <<EOF
#!/usr/bin/env bash
set -uo pipefail
. "$LIB"
gl_lock "\$FAKE_LOCK" "fake gate \$\$"
gl_init "\$FAKE_RUN"
gl_parley_start fake
lane() {
  case "\$1" in
    pass) echo "log line of \$2" >> "\$FAKE_RUN/\$2.log"; ok "\$2 works" ;;
    skip) note "\$2 skipped" ;;
    fail) for i in \$(seq 1 20); do echo "\$2 log \$i"; done >> "\$FAKE_RUN/\$2.log"; bad "\$2 broke" ;;
    slow*) sleep "0.\${1#slow}"; ok "\$2 slow" ;;
    crash) kill -9 \$BASHPID ;;
    hang) echo started > "\$FAKE_RUN/\$2.started"; sleep 30.4242 ; ok "\$2 never" ;;
    stubborn) trap '' TERM; echo started > "\$FAKE_RUN/\$2.started"; sleep 30.4343 ; ok "\$2 never" ;;
  esac
}
for spec in \$LANES; do job "\${spec%%:*}" "\$FAKE_RUN/\${spec%%:*}.log" lane "\${spec#*:}" "\${spec%%:*}"; done
wait_jobs
echo "== results"; gl_results
gl_timings
if gl_failed; then gl_fail_report; echo RED; exit 1; fi
echo GREEN
EOF
chmod +x "$T/fake-gate.sh"
export FAKE_LOCK="$T/gate.lock"
fake() {  # run-folder env… -- runs the fake gate, output in $T/<run>.out
  local run="$1"; shift
  env FAKE_RUN="$T/$run" "$@" "$T/fake-gate.sh" > "$T/$run.out" 2>&1
  echo $? > "$T/$run.rc"
}
rc() { cat "$T/$1.rc"; }
order() {  # run -> result lines' lane names in order
  sed -n '/^== results/,/^timings/p' "$T/$1.out" | grep -E '^(PASS|FAIL|SKIP)  ' | awk '{print $2}' | tr '\n' ' '
}

# 1. serial: canonical order, states, timings, failure report
fake serial LANES="a:pass b:skip c:fail d:pass"
check "serial: exit 1 on a FAIL" [ "$(rc serial)" = 1 ]
check "serial: result order = start order" [ "$(order serial)" = "a b c d " ]
check "serial: timings.tsv has 4 lanes" [ "$(tail -n +2 "$T/serial/timings.tsv" | wc -l)" = 4 ]
check "serial: progress marks" contains "$T/serial.out" "done  c  FAIL"
check "serial: timing table" contains "$T/serial.out" "wall time"
check "serial: fail report names the log" contains "$T/serial.out" "--- c failed: last 15 lines of $T/serial/c.log"
check "serial: fail report = last 15 lines" bash -c "grep -c '^    c log' '$T/serial.out' | grep -qx 15 && grep -q '    c log 20' '$T/serial.out' && ! grep -q '    c log 5\$' '$T/serial.out'"
check "serial: lane output printed once" [ "$(grep -c '^PASS  a works' "$T/serial.out")" = 2 ]   # live + summary
fake green LANES="a:pass b:skip"
check "green: exit 0" [ "$(rc green)" = 0 ]

# 2. parallel: canonical order although b ends first; GATE_JOBS=1 serialises
fake par LANES="a:slow8 b:slow1 c:slow4" GL_PARALLEL=1
check "parallel: b ends first" bash -c "grep -n 'done  ' '$T/par.out' | head -1 | grep -q 'done  b'"
check "parallel: summary in start order" [ "$(order par)" = "a b c " ]
wall="$(awk '/wall time/ { print $3 }' "$T/par.out")"
check "parallel: wall time < sum (${wall}s)" [ "${wall:-9}" -le 1 ]
fake jobs1 LANES="a:slow5 b:slow5 c:slow5" GL_PARALLEL=1 GATE_JOBS=1
check "GATE_JOBS=1: one after another" bash -c "s=\$(awk -F'\t' 'NR>1{print \$2, \$3}' '$T/jobs1/timings.tsv' | sort -n | awk 'NR>1 && \$1 < pe {bad=1} {pe=\$2} END{print bad+0}'); [ \$s = 0 ]"
fake serial2 LANES="a:slow3 b:slow1" GL_PARALLEL=1 GL_SERIAL=1
check "--serial: start order = end order" bash -c "grep 'done  ' '$T/serial2.out' | awk '{print \$3}' | tr '\n' ' ' | grep -qx 'a b '"

# 3. crashed lane, --fail-fast
fake crash LANES="a:crash b:pass"
check "crash: FAIL line with rc" contains "$T/crash.out" "FAIL  a: the lane ended with rc 137"
check "crash: the gate goes on" contains "$T/crash.out" "PASS  b works"
fake ff LANES="a:pass b:fail c:pass d:pass" GL_FAIL_FAST=1
check "--fail-fast: c, d not run" contains "$T/ff.out" "not run (--fail-fast): c d"
check "--fail-fast: no PASS of c" lacks "$T/ff.out" "c works"
check "--fail-fast: exit 1" [ "$(rc ff)" = 1 ]

# 4. TERM and INT stop every lane's processes
gone() { ! pgrep -f "sleep $1" > /dev/null; }
for sig in TERM INT; do
  (
    set -m   # so the fake gate does not start with INT ignored
    FAKE_RUN="$T/sig$sig" LANES="a:pass h:hang" GL_PORTS="" "$T/fake-gate.sh" > "$T/sig$sig.out" 2>&1 &
    pid=$!
    for i in $(seq 1 50); do [ -f "$T/sig$sig/h.started" ] && break; sleep 0.1; done
    t0=$SECONDS; kill -"$sig" $pid; wait $pid; echo $? > "$T/sig$sig.rc"; echo $((SECONDS - t0)) > "$T/sig$sig.t"
  )
  check "$sig: gate exits 130" [ "$(rc sig$sig)" = 130 ]
  check "$sig: within 3 s" [ "$(cat "$T/sig$sig.t")" -le 3 ]
  check "$sig: the lane's sleep is gone" gone 30.4242
done
(
  set -m
  FAKE_RUN="$T/stub" LANES="s:stubborn" "$T/fake-gate.sh" > "$T/stub.out" 2>&1 &
  pid=$!
  for i in $(seq 1 50); do [ -f "$T/stub/s.started" ] && break; sleep 0.1; done
  kill -TERM $pid; wait $pid; echo $? > "$T/stub.rc"
)
check "stubborn lane: KILL after 10 s" contains "$T/stub.out" "still runs after 10 s: KILL"
check "stubborn lane: its sleep is gone" gone 30.4343

# 5. the gate lock
FAKE_RUN="$T/holder" LANES="h:hang" "$T/fake-gate.sh" > "$T/holder.out" 2>&1 &
hp=$!
for i in $(seq 1 50); do [ -f "$T/holder/h.started" ] && break; sleep 0.1; done
fake second LANES="a:pass"
check "lock: a second gate refuses with exit 2" [ "$(rc second)" = 2 ]
check "lock: it names the holder" contains "$T/second.out" "pid $hp since"
check "lock: the second gate ran nothing" lacks "$T/second.out" "a works"
fake nested LANES="a:pass" GATE_LOCK_OWNER=$hp
check "lock: a gate started by the holder passes" [ "$(rc nested)" = 0 ]
fake stale LANES="a:pass" GATE_LOCK_OWNER=999999
check "lock: a wrong owner still refuses" [ "$(rc stale)" = 2 ]
kill -TERM $hp; wait $hp 2>/dev/null
fake after LANES="a:pass"
check "lock: free again after the holder ended" [ "$(rc after)" = 0 ]

# 6. the check point report to parley (PARLEY_CHECKPOINT, a fake parley.sh)
mkdir -p "$T/parley"
printf '#!/usr/bin/env bash\necho "$*" >> "%s/parley/calls"\n' "$T" > "$T/parley/parley.sh"; chmod +x "$T/parley/parley.sh"
fake pnone LANES="a:pass"
check "parley: no variable, no call" [ ! -f "$T/parley/calls" ]
fake pgreen LANES="a:pass b:skip" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: start reported" grep -qx 'gate-report CPX start fake' "$T/parley/calls"
check "parley: end with exit 0 and summary" grep -qx 'gate-report CPX end 0 fake: GREEN, 1 lane(s) green, 1 skipped, 0 failed' "$T/parley/calls"
: > "$T/parley/calls"
fake pred LANES="a:fail" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: a red gate reports exit 1" grep -q '^gate-report CPX end 1 fake: RED' "$T/parley/calls"
check "parley: the result is unchanged" [ "$(rc pred)" = 1 ]
: > "$T/parley/calls"
fake pinner LANES="a:pass" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX GATE_PARLEY_OUTER=1
check "parley: an inner gate reports nothing" [ ! -s "$T/parley/calls" ]
printf '#!/usr/bin/env bash\nexit 7\n' > "$T/parley/parley.sh"
fake pbroken LANES="a:pass" PARLEY_HOME="$T/parley" PARLEY_CHECKPOINT=CPX
check "parley: a failing parley.sh changes nothing" [ "$(rc pbroken)" = 0 ]

echo
if [ $FAILS = 0 ]; then echo "test-gate-lib: $N checks, all green"; exit 0; fi
echo "test-gate-lib: $FAILS of $N checks FAILED (outputs in $T, kept)"; trap - EXIT; exit 1
