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
#   gl_after <lane> <dep…>          parallel: the lane starts after its deps
#   gl_first <lane…>                parallel: start order (heavy lanes first)
#
# Lanes run one after another unless the caller sets GL_PARALLEL=1 (GS1:
# both gates serial; since GS5/GS6 the gates set it for their run stage).
# With GL_PARALLEL=1, job only queues the lane and wait_jobs starts the
# queued lanes: gl_first's lanes first, then in queue order, each when its
# gl_after deps have ended (also when they failed), at most GATE_JOBS=<n> at
# once (default: no cap). The canonical order of the result lines stays the
# order of the job calls. GL_SERIAL=1 (the gates' --serial) forces one after
# another in that order. GL_FAIL_FAST=1 (--fail-fast): the first FAIL stops
# the running lanes and starts no new one; a gate may also set GL_STOP=1
# itself (GL_STOP_WHY names the reason in the timing table, e.g. a red
# prepare stage). The timing table shows each lane's start (seconds after
# the gate's start), so parallel lanes are visible.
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
GL_QUEUE=()              # parallel: lanes queued, not started yet
GL_FIRST=()              # parallel: start these first (gl_first)
GL_STOP_WHY="--fail-fast"
GL_NOTRUN=()             # lanes not started (--fail-fast)
GL_STOP=0
GL_PORTS="${GL_PORTS:-}"
GL_PARALLEL="${GL_PARALLEL:-0}"
GL_SERIAL="${GL_SERIAL:-0}"
GL_FAIL_FAST="${GL_FAIL_FAST:-0}"
GL_LOCKFD=""
GL_T0=""
declare -A GL_LOG=() GL_PID=() GL_START=() GL_SECS=() GL_STATE=() GL_CMD=() GL_AFTER=()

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
    case "${GL_STATE[$l]:-}" in PASS|DONE) g=$((g + 1)) ;; SKIP) sk=$((sk + 1)) ;; FAIL) fl=$((fl + 1)) ;; *) nr=$((nr + 1)) ;; esac
  done
  [ -f "$GL_RUN/results/gate.txt" ] && grep -q '^FAIL  ' "$GL_RUN/results/gate.txt" && fl=$((fl + 1))
  printf '%s: %s, %d lane(s) green, %d skipped, %d failed%s' "$GL_PARLEY_WHAT" \
    "$(case "$1" in 0) echo GREEN ;; 1) echo RED ;; 130) echo interrupted ;; *) echo "exit $1" ;; esac)" \
    "$g" "$sk" "$fl" "$([ $nr != 0 ] && echo ", $nr not run")"
}

# Keeps the newest GATE_KEEP_RUNS run folders (default 10, this one included)
# next to the new run and deletes the older ones: every run keeps its logs,
# built apps and test artifacts, which filled the disk (29.12.: 411 runs, 35 GB).
# GATE_KEEP_RUNS=0 keeps all.
gl_prune_runs() {  # the new run's folder
  local root keep old
  root="$(dirname -- "$1")"; keep="${GATE_KEEP_RUNS:-10}"
  [ "$keep" -gt 0 ] 2>/dev/null || return 0
  ls -1 -- "$root" | grep -E '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}-[0-9]{2}-[0-9]{2}' | sort | head -n "-$keep" |
    while read -r old; do rm -rf -- "${root:?}/${old:?}"; done
}

gl_init() {
  GL_RUN="$1"
  mkdir -p "$GL_RUN/results" "$GL_RUN/lanes"
  gl_prune_runs "$GL_RUN"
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
  local name="$1" log="$2" _gl_q; shift 2
  GL_LANES+=("$name"); GL_LOG[$name]="$log"
  : > "$GL_RUN/results/$name.txt"
  if [ "$GL_STOP" = 1 ]; then GL_NOTRUN+=("$name"); return 0; fi
  if [ "$GL_PARALLEL" = 1 ] && [ "$GL_SERIAL" != 1 ]; then
    # parallel: queued; wait_jobs starts it (gl_first order, gl_after, GATE_JOBS)
    printf -v _gl_q '%q ' "$@"
    GL_CMD[$name]="$_gl_q"
    GL_QUEUE+=("$name")
    return 0
  fi
  wait_jobs
  if [ "$GL_STOP" = 1 ]; then GL_NOTRUN+=("$name"); return 0; fi
  gl_launch "$name" "$@"
  wait_jobs
  return 0
}

gl_launch() {  # lane command… : start the lane in the background
  local name="$1"; shift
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
}

gl_after() {  # lane dep… : the queued lane starts only when every dep has ended
  local name="$1"; shift
  GL_AFTER[$name]="$*"
}
gl_first() {  # lane… : start order of the queued lanes (heavy lanes first); the
  GL_FIRST=("$@")   # others follow in the order they were queued
}
gl_pending() {  # lane -> true while it is queued or running
  local q
  [ -n "${GL_PID[$1]:-}" ] && return 0
  for q in "${GL_QUEUE[@]}"; do [ "$q" = "$1" ] && return 0; done
  return 1
}
gl_start_ready() {  # start every queued lane whose deps have ended, up to GATE_JOBS
  local cand=() l q d ready started=0 rest=()
  [ ${#GL_QUEUE[@]} = 0 ] && return 0
  if [ "$GL_STOP" = 1 ]; then GL_NOTRUN+=("${GL_QUEUE[@]}"); GL_QUEUE=(); return 0; fi
  for l in "${GL_FIRST[@]}"; do
    for q in "${GL_QUEUE[@]}"; do [ "$q" = "$l" ] && cand+=("$l"); done
  done
  for q in "${GL_QUEUE[@]}"; do
    case " ${cand[*]} " in *" $q "*) ;; *) cand+=("$q") ;; esac
  done
  for l in "${cand[@]}"; do
    [ -n "${GATE_JOBS:-}" ] && [ "$(gl_running)" -ge "$GATE_JOBS" ] && break
    ready=1
    for d in ${GL_AFTER[$l]:-}; do gl_pending "$d" && ready=0; done
    [ $ready = 1 ] || continue
    rest=(); for q in "${GL_QUEUE[@]}"; do [ "$q" = "$l" ] || rest+=("$q"); done
    GL_QUEUE=("${rest[@]}")
    # shellcheck disable=SC2086
    gl_launch "$l" eval "${GL_CMD[$l]}"
    started=1
  done
  # nothing runs and nothing is ready (a dependency cycle): start the first
  if [ $started = 0 ] && [ "$(gl_running)" = 0 ] && [ ${#GL_QUEUE[@]} != 0 ]; then
    l="${GL_QUEUE[0]}"; GL_QUEUE=("${GL_QUEUE[@]:1}")
    gl_launch "$l" eval "${GL_CMD[$l]}"
  fi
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
  elif grep -q '^SKIP  ' "$GL_RUN/results/$name.txt"; then state=SKIP
  else state=DONE; fi   # a lane without result lines (a build step) that ended well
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

wait_jobs() {  # start the queued lanes as they become ready; wait for all
  while :; do
    gl_start_ready
    [ "$(gl_running)" = 0 ] && [ ${#GL_QUEUE[@]} = 0 ] && return 0
    gl_wait_one
  done
}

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
  echo "timings (seconds; start = seconds after the gate's start; $GL_RUN/timings.tsv):"
  for l in "${GL_LANES[@]}"; do
    [ "$l" = gate ] && continue
    if [ -n "${GL_SECS[$l]:-}" ]; then
      printf '  %-22s %7s  %-4s  start %5s  %s\n' "$l" "${GL_SECS[$l]}" "${GL_STATE[$l]}" \
        "$(awk -v a="$GL_T0" -v b="${GL_START[$l]}" 'BEGIN { printf "+%.0f", b - a }')" "${GL_LOG[$l]#"$GL_RUN"/}"
    else
      printf '  %-22s %7s  %-4s\n' "$l" "-" "not run"
    fi
  done
  printf '  %-22s %7s\n' "wall time" "$total"
  [ ${#GL_NOTRUN[@]} != 0 ] && echo "  not run ($GL_STOP_WHY): ${GL_NOTRUN[*]}"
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

# === suite records and the skip rule (impl-speed GS2; plan 5) ====================
#
#   gl_keys_snapshot <workspace> <flutter>   the key of every repo, once at the
#                                   start (before any lane can change a tree)
#   gl_decide <records> <suite> <mode>       sets GL_DO (RUN | SKIP) and GL_WHY
#   gl_suite <records> <suite> <mode> <label> <lane> <log> <command…>
#                                   the suite's lane: when unchanged, a SKIP
#                                   line "<label>: skipped: unchanged since …";
#                                   else the command, and when the lane ends
#                                   without a FAIL, the suite's record
#   gl_counts <suite> <pass> <fail> <skip>   counts for the suite's record
#   gl_plan_line <records> <suite> <mode>    one line of --plan
#
# Key of a suite = sha256 over GATE_RULE_VERSION, the tool fingerprint (java,
# flutter SDK commit, Playwright browsers, Maven wrappers, python), the key of
# each input repo (HEAD + uncommitted diff + untracked files, the rule of
# run.sh) and the suite's extras (private switches and overrides, which git
# ignores; the framework repos' tags). Records: one line per suite,
#   suite key mode heads repokeys pass fail skip date run
# written when the suite is green in a run, even if the gate is red (G2 = A).
# A full record counts for fast, not the other way. No age limit (G3 = A);
# GATE_SKIP_MAX_AGE=<days> sets one. GL_NO_SKIP=<reason> (--strict,
# --no-skip) never skips; neither does a missing or unreadable record.
GATE_RULE_VERSION=1
declare -A GL_SUITE_INPUTS=(   # own repo first (plan 3)
  [framework]="cyrodracs cyrodracs_docs"
  [flutter]="cyrodracs_frontend"
  [demo]="cyrodracs_demo cyrodracs cyrodracs_frontend cyrodracs_demo_frontend"
  [demo-release]="cyrodracs_demo cyrodracs cyrodracs_frontend cyrodracs_demo_frontend"
  [demo-ui]="cyrodracs_demo cyrodracs cyrodracs_frontend cyrodracs_demo_frontend"
  [backend]="photracs cyrodracs cyrodracs_frontend photracs_frontend photracs_tests_ui"
  [webapp]="photracs_frontend cyrodracs_frontend"
  [release]="photracs cyrodracs cyrodracs_frontend photracs_frontend photracs_tests_ui"
  [importer]="photracs"
  [ui]="photracs_tests_ui cyrodracs cyrodracs_frontend photracs photracs_frontend"
)
declare -A GL_SUITE_EXTRAS=(   # files outside git and tags (see gl_extra)
  [framework]="" [flutter]="" [importer]=""
  [demo]="demo-switch demo-override"
  [demo-release]="demo-switch demo-override tags"
  [demo-ui]="demo-switch demo-override"
  [backend]="photracs-switch"
  [webapp]="photracs-override tags"
  [release]="photracs-switch photracs-override tags"
  [ui]="photracs-switch photracs-override"
)
GL_ALL_REPOS="cyrodracs cyrodracs_frontend cyrodracs_docs cyrodracs_demo cyrodracs_demo_frontend cyrodracs_demo_docs photracs photracs_frontend photracs_tests_ui photracs_docs"
GL_NO_SKIP="${GL_NO_SKIP:-}"
GL_WS=""; GL_FP=""
declare -A GL_RKEY=() GL_RHEAD=()

gl_code_key() {  # repo folder -> the key of run.sh: HEAD + diff + untracked files
  { git -C "$1" rev-parse HEAD
    git -C "$1" diff HEAD
    git -C "$1" ls-files --others --exclude-standard -z | (cd "$1" && xargs -0 -r sha256sum)
  } 2>/dev/null | sha256sum | cut -c1-16
}

gl_extra() {  # name -> its content for a key
  case "$1" in
    demo-switch)       cat "$GL_WS/cyrodracs_demo/.mvn/maven.config" "$GL_WS/cyrodracs_demo/ui-tests/.mvn/maven.config" ;;
    demo-override)     cat "$GL_WS/cyrodracs_demo_frontend/pubspec_overrides.yaml" ;;
    photracs-switch)   cat "$GL_WS/photracs/.mvn/maven.config" "$GL_WS/photracs_tests_ui/.mvn/maven.config" ;;
    photracs-override) cat "$GL_WS/photracs_frontend/pubspec_overrides.yaml" ;;
    tags)              git -C "$GL_WS/cyrodracs" show-ref --tags; git -C "$GL_WS/cyrodracs_frontend" show-ref --tags ;;
  esac 2>/dev/null
  return 0
}

gl_keys_snapshot() {  # workspace flutter
  local r d fl
  GL_WS="$1"; fl="${2:-}"
  for r in $GL_ALL_REPOS; do
    d="$GL_WS/$r"
    if [ -d "$d/.git" ]; then
      GL_RKEY[$r]="$(gl_code_key "$d")"
      GL_RHEAD[$r]="$(git -C "$d" rev-parse --short HEAD 2>/dev/null)$([ -n "$(git -C "$d" status --porcelain 2>/dev/null)" ] && echo +)"
    else
      GL_RKEY[$r]="missing"; GL_RHEAD[$r]="missing"
    fi
  done
  GL_FP="$( { echo "rule $GATE_RULE_VERSION"
              java -version 2>&1
              [ -n "$fl" ] && git -C "$(dirname "$fl")/.." rev-parse HEAD 2>/dev/null
              ls -1 "${PLAYWRIGHT_BROWSERS_PATH:-$HOME/.cache/ms-playwright}" 2>/dev/null
              cat "$GL_WS"/*/.mvn/wrapper/maven-wrapper.properties 2>/dev/null
              python3 --version 2>&1
            } | sha256sum | cut -c1-16)"
}

gl_suite_key() {  # suite
  local r e
  { echo "$GATE_RULE_VERSION $GL_FP"
    for r in ${GL_SUITE_INPUTS[$1]}; do echo "$r ${GL_RKEY[$r]}"; done
    for e in ${GL_SUITE_EXTRAS[$1]}; do echo "== $e"; gl_extra "$e"; done
  } | sha256sum | cut -c1-16
}
gl_suite_heads() {  # suite -> "cyrodracs=1edc2ac,photracs=48bd8e3+"
  local r out=""
  for r in ${GL_SUITE_INPUTS[$1]}; do out="$out,$r=${GL_RHEAD[$r]}"; done
  echo "${out#,}"
}
gl_suite_repokeys() {
  local r out=""
  for r in ${GL_SUITE_INPUTS[$1]}; do out="$out,$r=${GL_RKEY[$r]}"; done
  echo "${out#,}"
}

gl_record_get() { awk -v s="$2" '$1 == s && NF >= 10 { line = $0 } END { print line }' "$1" 2>/dev/null; }

gl_record_put() {  # records suite mode pass fail skip run
  local f="$1" s="$2" line
  line="$s $(gl_suite_key "$s") $3 $(gl_suite_heads "$s") $(gl_suite_repokeys "$s") ${4:--} ${5:--} ${6:--} $(date '+%Y-%m-%dT%H:%M') ${7:--}"
  (
    flock 9
    { grep -v "^$s " "$f" 2>/dev/null; echo "$line"; } > "$f.tmp.$$" && mv "$f.tmp.$$" "$f"
  ) 9> "$f.lock"
}

gl_decide() {  # records suite mode -> GL_DO, GL_WHY
  local f="$1" s="$2" mode="$3" rec key rmode rheads rkeys rp rf rsk rdate own r h changed="" age
  GL_DO=RUN
  if [ -n "$GL_NO_SKIP" ]; then GL_WHY="$GL_NO_SKIP: never skips"; return; fi
  rec="$(gl_record_get "$f" "$s")"
  if [ -z "$rec" ]; then GL_WHY="no record of a green run"; return; fi
  read -r _ key rmode rheads rkeys rp rf rsk rdate _ <<< "$rec"
  if [ "$key" != "$(gl_suite_key "$s")" ]; then
    for r in ${GL_SUITE_INPUTS[$s]}; do
      case ",$rkeys," in *",$r=${GL_RKEY[$r]},"*) ;; *) changed="$changed, $r" ;; esac
    done
    if [ -n "$changed" ]; then GL_WHY="changed: ${changed#, }"
    else GL_WHY="changed: tools, private switch, override or tags"; fi
    return
  fi
  if [ "$mode" = full ] && [ "$rmode" != full ]; then
    GL_WHY="unchanged, but the last green run was $rmode (full needs a full one)"; return
  fi
  if [ -n "${GATE_SKIP_MAX_AGE:-}" ]; then
    age=$(( ( $(date +%s) - $(date -d "${rdate/T/ }" +%s 2>/dev/null || echo 0) ) / 86400 ))
    if [ "$age" -ge "$GATE_SKIP_MAX_AGE" ]; then GL_WHY="the record is $age day(s) old (GATE_SKIP_MAX_AGE=$GATE_SKIP_MAX_AGE)"; return; fi
  fi
  own="${GL_SUITE_INPUTS[$s]%% *}"
  h=""; for r in ${rheads//,/ }; do [ "${r%%=*}" = "$own" ] || h="$h, ${r%%=*} ${r#*=}"; done
  GL_DO=SKIP
  GL_WHY="unchanged since ${GL_RHEAD[$own]} ($own${h:+;${h#,}}; green $(date -d "${rdate/T/ }" '+%d.%m. %H:%M' 2>/dev/null || echo "$rdate")$([ "$rp" != - ] && echo ", $rp/$rf/$rsk"))"
}

gl_suite_lane() {  # records suite mode command… (inside the lane)
  # (names with _gl_: the steps set globals like f and s, which bash's
  # dynamic scope would let them overwrite in here)
  local _gl_rec="$1" _gl_suite="$2" _gl_mode="$3" _gl_c=""; shift 3
  "$@"
  if ! grep -q '^FAIL  ' "$GL_RUN/results/$GL_CUR_LANE.txt"; then
    [ -f "$GL_RUN/results/$_gl_suite.counts" ] && _gl_c="$(cat "$GL_RUN/results/$_gl_suite.counts")"
    # shellcheck disable=SC2086
    gl_record_put "$_gl_rec" "$_gl_suite" "$_gl_mode" ${_gl_c:-- - -} "$(basename "$GL_RUN")"
  fi
}
gl_skip_lane() { note "$1: skipped: $2"; }

gl_suite() {  # records suite mode label lane log command…
  local f="$1" s="$2" mode="$3" label="$4" lane="$5" log="$6"; shift 6
  gl_decide "$f" "$s" "$mode"
  if [ "$GL_DO" = SKIP ]; then
    job "$lane" - gl_skip_lane "$label" "$GL_WHY"
  else
    job "$lane" "$log" gl_suite_lane "$f" "$s" "$mode" "$@"
  fi
}
gl_counts() {  # suite pass fail skip: noted for the suite's record
  [ -n "$GL_RUN" ] && echo "$2 $3 $4" > "$GL_RUN/results/$1.counts"
  return 0
}

gl_plan_line() {  # records suite mode
  gl_decide "$1" "$2" "$3"
  printf 'PLAN  %-4s  %-13s %s\n' "$GL_DO" "$2" "$GL_WHY"
}
