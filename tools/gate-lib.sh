# shellcheck shell=bash
# side: framework
# Shared job runner of both gates (cyrodracs/tools/gate.sh and
# photracs/tools/gate.sh; impl-speed S2 = C, phase GS1; plan
# parley impl-speed/gate-plan.md 4.1 and 6). Sourced, never run.
#
#   gl_init <run folder>            results/, lanes/, timings.tsv in the run
#   gl_lock <lock file> <what>      the gate lock (flock -n): a second gate
#                                   refuses with exit 2 and names the holder;
#                                   a gate started by the lock holder (the
#                                   full gate runs the framework gate) passes
#   job <lane> <log> <command…>     run a step as a lane: a background
#                                   process in its own process group; its
#                                   PASS/FAIL/SKIP lines go to
#                                   results/<lane>.txt, its output to
#                                   lanes/<lane>.out (printed when it ends),
#                                   its times to timings.tsv
#   wait_jobs                       wait for every running lane
#   ok / bad / note <text>          a PASS / FAIL / SKIP line of the current lane
#   gl_results                      every result line in canonical order (the
#                                   order the lanes were started in, not the
#                                   order they ended in)
#   gl_failed                       true when any result line is a FAIL
#   gl_timings                      the timing table (lane, seconds, result, log)
#   gl_fail_report                  the last 15 lines of each failed lane's log
#
# Lanes run one after another unless the caller sets GL_PARALLEL=1 (since
# GS1 both gates are serial: same results, same order as before). With
# GL_PARALLEL=1, GATE_JOBS=<n> caps the lanes running at once; GL_SERIAL=1
# (the gates' --serial) forces one after another. GL_FAIL_FAST=1 (--fail-fast):
# the first FAIL stops the running lanes and starts no new one.
# INT/TERM: TERM to every lane's process group, KILL after 10 s, then a
# look for listeners left on GL_PORTS. GIT_OPTIONAL_LOCKS=0 is exported, so
# read-only git commands of parallel lanes never take a repo's index.lock.
#
# Check point report to parley: with PARLEY_CHECKPOINT=<id> set and
# parley.sh present (${PARLEY_HOME:-~/development/parley}), the top-level
# gate calls "parley.sh gate-report <id> start <what>" (gl_parley_start) and,
# from its EXIT trap, "gate-report <id> end <exit code> <summary>" (also when
# it fails, is interrupted or refused). A gate started by another gate
# (GATE_PARLEY_OUTER set) reports nothing; the report never changes a result.

export GIT_OPTIONAL_LOCKS=0

GL_RUN=""
GL_CUR_LANE="gate"
GL_LANES=()              # canonical order
GL_NOTRUN=()             # lanes not started (--fail-fast)
GL_STOP=0
GL_PORTS="${GL_PORTS:-}"
GL_PARALLEL="${GL_PARALLEL:-0}"
GL_SERIAL="${GL_SERIAL:-0}"
GL_FAIL_FAST="${GL_FAIL_FAST:-0}"
GL_LOCKFD=""
GL_T0=""
declare -A GL_LOG=() GL_PID=() GL_START=() GL_SECS=() GL_STATE=()

gl_now() { printf '%(%H:%M:%S)T' -1; }
gl_dur() {  # seconds -> "1m05s" / "42s"
  local s="${1%.*}"; s="${s:-0}"
  if [ "$s" -ge 60 ]; then printf '%dm%02ds' $((s / 60)) $((s % 60)); else printf '%ds' "$s"; fi
}

GL_PARLEY=0; GL_PARLEY_WHAT=""
gl_parley_bin() {
  local b="${PARLEY_HOME:-$HOME/development/parley}/parley.sh"
  [ -n "${PARLEY_CHECKPOINT:-}" ] && [ -z "${GATE_PARLEY_OUTER:-}" ] && [ -x "$b" ] && echo "$b"
}
gl_parley_start() {  # what (e.g. "fast", "full --strict")
  local b; b="$(gl_parley_bin)" || return 0
  GL_PARLEY=1; GL_PARLEY_WHAT="$1"
  export GATE_PARLEY_OUTER=$$
  "$b" gate-report "$PARLEY_CHECKPOINT" start "$1" > /dev/null 2>&1 || true
}
gl_parley_end() {  # rc summary
  local b
  [ "$GL_PARLEY" = 1 ] || return 0
  GL_PARLEY=0
  b="${PARLEY_HOME:-$HOME/development/parley}/parley.sh"
  "$b" gate-report "$PARLEY_CHECKPOINT" end "$1" "$2" > /dev/null 2>&1 || true
}
gl_parley_summary() {  # rc -> "fast: 9 green, 2 skipped, 1 failed" (lanes)
  local l g=0 sk=0 fl=0 nr=0
  for l in "${GL_LANES[@]}"; do
    [ "$l" = gate ] && continue
    case "${GL_STATE[$l]:-}" in PASS) g=$((g + 1)) ;; SKIP) sk=$((sk + 1)) ;; FAIL) fl=$((fl + 1)) ;; *) nr=$((nr + 1)) ;; esac
  done
  [ -f "$GL_RUN/results/gate.txt" ] && grep -q '^FAIL  ' "$GL_RUN/results/gate.txt" && fl=$((fl + 1))
  printf '%s: %s, %d lane(s) green, %d skipped, %d failed%s' "$GL_PARLEY_WHAT" \
    "$(case "$1" in 0) echo GREEN ;; 1) echo RED ;; 130) echo interrupted ;; *) echo "exit $1" ;; esac)" \
    "$g" "$sk" "$fl" "$([ $nr != 0 ] && echo ", $nr not run")"
}

gl_init() {
  GL_RUN="$1"
  mkdir -p "$GL_RUN/results" "$GL_RUN/lanes"
  printf 'lane\tstart\tend\tseconds\trc\tresult\n' > "$GL_RUN/timings.tsv"
  GL_T0="${EPOCHREALTIME/,/.}"
  GL_LANES=("gate")       # results of the gate's own (main shell) checks
  : > "$GL_RUN/results/gate.txt"
  set -m                  # every background lane gets its own process group
  trap 'gl_on_signal INT' INT
  trap 'gl_on_signal TERM' TERM
  trap 'gl_on_exit' EXIT
}

# --- result lines ---------------------------------------------------------------
gl_line() {  # state text
  echo "$1  $2" >> "$GL_RUN/results/$GL_CUR_LANE.txt"
  echo "$1  $2"
}
ok()   { gl_line PASS "$1"; }
bad()  { gl_line FAIL "$1"; }
note() { gl_line SKIP "$1"; }

gl_results() {
  local l
  for l in "${GL_LANES[@]}"; do
    [ -f "$GL_RUN/results/$l.txt" ] && cat "$GL_RUN/results/$l.txt"
  done
  return 0
}
gl_failed() { gl_results | grep -q '^FAIL  '; }

# --- the gate lock ----------------------------------------------------------------
gl_lock() {  # lockfile what
  local file="$1" what="$2" holder pid
  mkdir -p "$(dirname "$file")"
  if [ -n "${GATE_LOCK_OWNER:-}" ]; then
    read -r _ pid _ < "$file" 2>/dev/null
    if [ "$pid" = "$GATE_LOCK_OWNER" ] && kill -0 "$pid" 2>/dev/null \
       && ! flock -n "$file" true; then
      return 0           # started by the gate that holds the lock
    fi
  fi
  exec {GL_LOCKFD}<>"$file"
  if ! flock -n "$GL_LOCKFD"; then
    holder="$(cat "$file" 2>/dev/null)"
    echo "REFUSED  another gate holds the gate lock $file: ${holder:-unknown holder}"
    echo "         wait for it to finish (one gate at a time)"
    exec {GL_LOCKFD}>&-; GL_LOCKFD=""
    if gl_parley_start "$what"; [ "$GL_PARLEY" = 1 ]; then
      gl_parley_end 2 "$what: refused, the gate lock is held (${holder:-unknown holder})"
    fi
    exit 2
  fi
  echo "pid $$ since $(date '+%Y-%m-%d %H:%M:%S') $what" > "$file"
  export GATE_LOCK_OWNER=$$
}

# --- lanes ----------------------------------------------------------------------------
gl_running() { local n=0 l; for l in "${!GL_PID[@]}"; do n=$((n + 1)); done; echo $n; }

job() {  # lane log command…
  local name="$1" log="$2"; shift 2
  GL_LANES+=("$name"); GL_LOG[$name]="$log"
  : > "$GL_RUN/results/$name.txt"
  if [ "$GL_STOP" = 1 ]; then GL_NOTRUN+=("$name"); return 0; fi
  if [ "$GL_PARALLEL" != 1 ] || [ "$GL_SERIAL" = 1 ]; then
    wait_jobs
  elif [ -n "${GATE_JOBS:-}" ]; then
    while [ "$(gl_running)" -ge "$GATE_JOBS" ]; do gl_wait_one; done
  fi
  if [ "$GL_STOP" = 1 ]; then GL_NOTRUN+=("$name"); return 0; fi
  echo "[$(gl_now)] start $name"
  GL_START[$name]="${EPOCHREALTIME/,/.}"
  rm -f "$GL_RUN/lanes/$name.rc"
  (
    set +m
    trap - INT TERM EXIT
    [ -n "$GL_LOCKFD" ] && exec {GL_LOCKFD}>&-
    (
      GL_CUR_LANE="$name"
      "$@"
      exit 0
    ) < /dev/null > "$GL_RUN/lanes/$name.out" 2>&1
    echo $? > "$GL_RUN/lanes/$name.rc"
  ) &
  GL_PID[$name]=$!
  if [ "$GL_PARALLEL" != 1 ] || [ "$GL_SERIAL" = 1 ]; then wait_jobs; fi
  return 0
}

gl_wait_one() {  # wait for one lane to end and report it
  local l pid
  [ "$(gl_running)" = 0 ] && return 0
  while :; do
    for l in "${!GL_PID[@]}"; do
      pid="${GL_PID[$l]}"
      if [ -f "$GL_RUN/lanes/$l.rc" ]; then
        wait "$pid" 2>/dev/null; gl_reap "$l" "$(cat "$GL_RUN/lanes/$l.rc")"; return 0
      elif ! kill -0 "$pid" 2>/dev/null; then
        wait "$pid" 2>/dev/null; gl_reap "$l" 143; return 0
      fi
    done
    wait -n 2>/dev/null || sleep 0.1
  done
}

gl_reap() {  # lane rc
  local name="$1" rc="$2" end secs state
  end="${EPOCHREALTIME/,/.}"
  unset "GL_PID[$name]"
  secs="$(awk -v a="${GL_START[$name]}" -v b="$end" 'BEGIN { printf "%.1f", b - a }')"
  if [ "$rc" != 0 ] && ! grep -q '^FAIL  ' "$GL_RUN/results/$name.txt"; then
    echo "FAIL  $name: the lane ended with rc $rc before its result (see lanes/$name.out)" \
      | tee -a "$GL_RUN/results/$name.txt" >> "$GL_RUN/lanes/$name.out"
  fi
  if grep -q '^FAIL  ' "$GL_RUN/results/$name.txt"; then state=FAIL
  elif grep -q '^PASS  ' "$GL_RUN/results/$name.txt"; then state=PASS
  else state=SKIP; fi
  GL_SECS[$name]="$secs"; GL_STATE[$name]="$state"
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' "$name" "${GL_START[$name]}" "$end" "$secs" "$rc" "$state" >> "$GL_RUN/timings.tsv"
  echo "[$(gl_now)] done  $name  $state  $(gl_dur "$secs")"
  cat "$GL_RUN/lanes/$name.out"
  if [ "$state" = FAIL ] && [ "$GL_FAIL_FAST" = 1 ] && [ "$GL_STOP" = 0 ]; then
    GL_STOP=1
    echo "[$(gl_now)] --fail-fast: stopping the other lanes"
    gl_kill_lanes
  fi
}

wait_jobs() { while [ "$(gl_running)" != 0 ]; do gl_wait_one; done; }

gl_kill_lanes() {  # TERM to every running lane's group, KILL after 10 s (any process of the group left)
  local l pid i alive
  for l in "${!GL_PID[@]}"; do kill -TERM -- "-${GL_PID[$l]}" 2>/dev/null; done
  for i in $(seq 1 20); do
    alive=0
    for l in "${!GL_PID[@]}"; do kill -0 -- "-${GL_PID[$l]}" 2>/dev/null && alive=1; done
    [ $alive = 0 ] && break
    sleep 0.5
  done
  for l in "${!GL_PID[@]}"; do
    pid="${GL_PID[$l]}"
    kill -0 -- "-$pid" 2>/dev/null && { echo "gate: lane $l still runs after 10 s: KILL"; kill -KILL -- "-$pid" 2>/dev/null; }
  done
  for l in "${!GL_PID[@]}"; do
    wait "${GL_PID[$l]}" 2>/dev/null; gl_reap "$l" 143 > /dev/null
  done
  for pid in $GL_PORTS; do
    ss -ltn "sport = :$pid" 2>/dev/null | grep -q LISTEN && echo "gate: WARNING a listener is left on port $pid"
  done
  return 0
}

gl_on_signal() {
  trap - INT TERM
  echo
  echo "gate: interrupted ($1): stopping $(gl_running) running lane(s)"
  gl_kill_lanes
  exit 130
}
gl_on_exit() {
  local rc=$?
  [ -n "$GL_RUN" ] && [ "$(gl_running)" != 0 ] && gl_kill_lanes
  [ "$GL_PARLEY" = 1 ] && gl_parley_end "$rc" "$(gl_parley_summary "$rc")"
  return 0
}

# --- summary parts ---------------------------------------------------------------
gl_timings() {
  local l total
  total="$(awk -v a="$GL_T0" -v b="${EPOCHREALTIME/,/.}" 'BEGIN { printf "%.0f", b - a }')"
  echo "timings (seconds; $GL_RUN/timings.tsv):"
  for l in "${GL_LANES[@]}"; do
    [ "$l" = gate ] && continue
    if [ -n "${GL_SECS[$l]:-}" ]; then
      printf '  %-22s %7s  %-4s  %s\n' "$l" "${GL_SECS[$l]}" "${GL_STATE[$l]}" "${GL_LOG[$l]#"$GL_RUN"/}"
    else
      printf '  %-22s %7s  %-4s\n' "$l" "-" "not run"
    fi
  done
  printf '  %-22s %7s\n' "wall time" "$total"
  [ ${#GL_NOTRUN[@]} != 0 ] && echo "  not run (--fail-fast): ${GL_NOTRUN[*]}"
  return 0
}

gl_fail_report() {
  local l log
  for l in "${GL_LANES[@]}"; do
    [ "${GL_STATE[$l]:-}" = FAIL ] || continue
    log="${GL_LOG[$l]}"
    [ -f "$log" ] || log="$GL_RUN/lanes/$l.out"
    echo "--- $l failed: last 15 lines of $log"
    tail -n 15 "$log" | sed 's/^/    /'
  done
  return 0
}
