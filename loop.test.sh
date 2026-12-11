#!/usr/bin/env bash
# Harness tests for loop.sh's CI wait.
#
# The wait is a seam of its own: it reads the pull request's rollup and, when a
# check is red, re-runs the failed GitHub Actions checks before calling the red a
# regression. These tests drive watch_ci with gh and sleep stubbed, so they
# exercise the polling, the re-run and the abort without a forge or a real wait.
#
# No -e: the assertions capture commands that are expected to fail, and check
# their status.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=loop.sh
source "$ROOT/loop.sh"
# loop.sh arms errexit for a Run; the harness asserts exit statuses itself.
set +e

# sleep advances the wait's clock instead of making the harness wait for it, so
# a test can spend a whole CI timeout in a millisecond.
sleep() {
  SECONDS=$((SECONDS + ${1:-0}))
}

SCRATCH="$ROOT/build/test-loop-ci"
FAILURES=0
STUB_BIN="$SCRATCH/bin"

ISSUE_NUMBER=25
BRANCH="issue-25-loop-re-run-a-failed-ci-check-once-before-aborting-the-run"
PR_URL="https://github.com/owner/repo/pull/42"
CHECK="Lint, chess-core tests and debug APK"

# A forge stub: gh answers from the state directory. sleep is stubbed above, so
# the harness spends the wait's clock without waiting for it.
write_stub() {
  cat >"$STUB_BIN/gh" <<'STUB'
#!/usr/bin/env bash
set -uo pipefail
state=${GH_STUB_STATE:?}
printf '%s\n' "$*" >>"$state/invocations.log"

case "${1:-} ${2:-}" in
  "pr view")
    poll=0
    if [[ -f "$state/polls" ]]; then
      poll="$(cat "$state/polls")"
    fi
    poll=$(( poll + 1 ))
    printf '%s\n' "$poll" >"$state/polls"
    cat "$state/rollup.$poll" 2>/dev/null
    ;;
  "run list")
    cat "$state/runs.tsv" 2>/dev/null
    ;;
  "run rerun")
    id="${3:-}"
    if [[ -f "$state/rerun-refusal" || -f "$state/refuse.$id" ]]; then
      printf 'HTTP 403: Resource not accessible by integration\n' >&2
      exit 1
    fi
    ;;
  "pr comment")
    shift 2
    while (($#)); do
      case "$1" in
        --body) printf '%s' "$2" >"$state/pr-comment.txt"; shift 2 ;;
        *) shift ;;
      esac
    done
    ;;
  "issue comment")
    shift 2
    while (($#)); do
      case "$1" in
        --body) printf '%s' "$2" >"$state/issue-comment.txt"; shift 2 ;;
        *) shift ;;
      esac
    done
    ;;
esac
STUB
  chmod +x "$STUB_BIN/gh"
}

setup() {
  rm -rf "$SCRATCH"
  mkdir -p "$STUB_BIN"
  write_stub

  RUN_LOG="$SCRATCH/run.log"
  LOG_ROOT="$SCRATCH/logs"
  ISSUE_PR_URL="$PR_URL"
  SESSION_FILE="$SCRATCH/session.jsonl"
  SESSION_RAW="$SCRATCH/raw.jsonl"
  LOOP_CI_RERUNS=1
  LOOP_CI_TIMEOUT=1800
}

# new_state <name>: a fresh stub state with no re-runnable Actions runs.
new_state() {
  local state="$SCRATCH/state-$1"
  rm -rf "$state"
  mkdir -p "$state"
  : >"$state/runs.tsv"
  printf '%s\n' "$state"
}

# run_watch_ci <state>: the wait, under stubs, with its output captured.
run_watch_ci() {
  local state="$1"
  (
    export GH_STUB_STATE="$state"
    export PATH="$STUB_BIN:$PATH"
    watch_ci "$ISSUE_NUMBER" "$BRANCH" "$PR_URL" 2>&1
  )
}

fail() {
  printf 'FAIL: %s\n' "$1" >&2
  FAILURES=$((FAILURES + 1))
}

pass() {
  printf 'ok: %s\n' "$1"
}

assert_status() {
  if [[ "$1" -eq "$2" ]]; then pass "$3"; else fail "$3 (expected status $1, got $2)"; fi
}

assert_contains() {
  if grep -qF -- "$2" <<<"$1"; then pass "$3"; else fail "$3 (missing '$2')"; fi
}

assert_absent() {
  if grep -qF -- "$2" <<<"$1"; then fail "$3 (found '$2')"; else pass "$3"; fi
}

# assert_count <expected> <needle> <file> <name>
assert_count() {
  local actual
  actual="$(grep -cF -- "$2" "$3" 2>/dev/null)"
  if [[ "$actual" -eq "$1" ]]; then pass "$4"; else fail "$4 (expected $1, found $actual)"; fi
}

# --- Tests ------------------------------------------------------------------------------------

test_red_then_green_re_runs_the_failed_checks_once_and_passes() {
  local state output status comment
  state="$(new_state red-green)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '%s\tSUCCESS\n' "$CHECK" >"$state/rollup.2"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 0 "$status" "red then green passes the wait"
  assert_count 1 "run rerun 12345 --failed" "$state/invocations.log" "the failed run is re-run exactly once"
  assert_count 1 "run list --branch $BRANCH" "$state/invocations.log" "the branch's runs are listed once"
  assert_contains "$output" "ci:" "the re-run is logged as a ci line"
  assert_contains "$output" "is red ($CHECK (FAILURE))" "the Run log carries the first red"
  assert_contains "$output" "re-ran the failed checks" "the log line says the checks were re-run"
  assert_contains "$output" "passed all 1 check(s)" "the Run log carries the green second look"
  comment="$(cat "$state/pr-comment.txt" 2>/dev/null)"
  assert_contains "$comment" "$CHECK" "the pull request comment names the failing check"
  assert_contains "$comment" "attempt 1 of 1" "the pull request comment names the attempt"
  [[ -f "$state/issue-comment.txt" ]] && fail "a green second look does not comment a failure on the Issue" \
    || pass "a green second look does not comment a failure on the Issue"
}

test_red_then_red_aborts_after_the_re_run_naming_both_statuses() {
  local state output status reason
  state="$(new_state red-red)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '%s\tTIMED_OUT\n' "$CHECK" >"$state/rollup.2"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "a red second look aborts the Run"
  assert_count 1 "run rerun 12345 --failed" "$state/invocations.log" "the failed run is re-run once, not twice"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "FAILURE" "the abort reason names the first red"
  assert_contains "$reason" "TIMED_OUT" "the abort reason names the second red"
  assert_contains "$reason" "re-run" "the abort reason says the checks were re-run"
}

test_zero_re_runs_restores_fail_fast() {
  local state output status reason
  LOOP_CI_RERUNS=0
  state="$(new_state fail-fast)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "LOOP_CI_RERUNS=0 aborts on the first red"
  assert_absent "$(cat "$state/invocations.log" 2>/dev/null)" "run list" "LOOP_CI_RERUNS=0 lists no runs"
  assert_absent "$(cat "$state/invocations.log" 2>/dev/null)" "run rerun" "LOOP_CI_RERUNS=0 re-runs nothing"
  [[ -f "$state/pr-comment.txt" ]] && fail "LOOP_CI_RERUNS=0 makes no re-run comment on the pull request" \
    || pass "LOOP_CI_RERUNS=0 makes no re-run comment on the pull request"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "CI failed on $PR_URL: $CHECK (FAILURE)" "the abort reason is today's fail-fast one"
  assert_absent "$reason" "re-run" "the fail-fast reason claims no re-run"
  assert_absent "$reason" "attempt" "the fail-fast reason claims no attempt"
}

test_nothing_re_runnable_aborts_on_the_first_red_with_the_reason() {
  local state output status reason
  state="$(new_state nothing-rerunnable)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  # No Actions runs at all: the red check cannot be re-run from here.

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "a check with no Actions run aborts on the first red"
  assert_absent "$(cat "$state/invocations.log" 2>/dev/null)" "run rerun" "nothing is re-run when no run can be"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "$CHECK (FAILURE)" "the abort reason names the red check"
  assert_contains "$reason" "could not re-run" "the abort reason says it could not re-run"
  assert_contains "$reason" "no completed, failed GitHub Actions run at the head of $BRANCH" \
    "the abort reason says why it could not re-run"
}

test_an_api_refusal_to_re_run_aborts_on_the_first_red_when_the_bound_is_spent() {
  local state output status reason
  state="$(new_state api-refusal)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"
  touch "$state/rerun-refusal"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "an API refusal aborts rather than waiting for a re-run"
  assert_count 1 "run list --branch" "$state/invocations.log" \
    "the refusal is not re-run through a second list"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "GitHub refused to re-run the failed checks" \
    "the abort reason says the API refused the re-run"
  assert_contains "$reason" "HTTP 403" "the abort reason carries the API's own words"
}

test_the_ci_timeout_still_bounds_the_wait_after_a_re_run() {
  local state output status reason
  LOOP_CI_TIMEOUT=10
  state="$(new_state timeout-after-re-run)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '%s\tPENDING\n' "$CHECK" >"$state/rollup.2"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "the wait aborts once its timeout is spent, re-run included"
  assert_count 1 "run rerun 12345 --failed" "$state/invocations.log" "the re-run happened before the timeout"
  assert_count 2 "pr view" "$state/invocations.log" "the timeout ended the wait after two looks, so the re-run did not reset its clock"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "did not conclude within 10s" "the abort reason is the timeout's, not a red's"
}

test_an_unfinished_head_run_is_not_confused_with_an_older_failure() {
  local state output status reason
  state="$(new_state unfinished-head)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  # The workflow's newest run is still going, so it has nothing to re-run; the
  # older failure is a superseded attempt, not the head's.
  printf '200\ttests\tin_progress\t\n100\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "an unfinished head run aborts rather than re-running an older failure"
  assert_absent "$(cat "$state/invocations.log" 2>/dev/null)" "run rerun" "no superseded run is re-run"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "no completed, failed GitHub Actions run at the head of $BRANCH" \
    "the abort reason says the head run had not concluded"
}

test_a_partial_refusal_still_reports_the_run_it_could_not_re_run() {
  local state output status
  state="$(new_state partial-refusal)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '%s\tSUCCESS\n' "$CHECK" >"$state/rollup.2"
  printf '200\tfirst\tcompleted\tfailure\n100\tsecond\tcompleted\tfailure\n' >"$state/runs.tsv"
  touch "$state/refuse.100"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 0 "$status" "one re-runnable run is enough to look again"
  assert_count 2 "run rerun" "$state/invocations.log" "both failed runs were asked to re-run"
  assert_contains "$output" "re-ran the failed checks of run(s) 200" "the log names the run it re-ran"
  assert_contains "$output" "could not re-run the failed checks of run 100" \
    "the log does not swallow the run the API refused"
}

test_the_re_run_bound_can_be_more_than_one() {
  local state output status reason
  LOOP_CI_RERUNS=2
  state="$(new_state two-re-runs)"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.1"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.2"
  printf '%s\tFAILURE\n' "$CHECK" >"$state/rollup.3"
  printf '12345\ttests\tcompleted\tfailure\n' >"$state/runs.tsv"

  output="$(run_watch_ci "$state")"
  status=$?

  assert_status 1 "$status" "a third red aborts after two re-runs"
  assert_count 2 "run rerun 12345 --failed" "$state/invocations.log" "the failed run is re-run twice"
  assert_count 2 "pr comment" "$state/invocations.log" "each re-run is recorded on the pull request"
  reason="$(grep -F -- '- reason:' "$state/issue-comment.txt")"
  assert_contains "$reason" "2 re-run(s)" "the abort reason counts both re-runs"
  assert_contains "$reason" "the first red was: $CHECK (FAILURE)" "the abort reason still names the first red"
}

# --- Runner -----------------------------------------------------------------------------------

run_test() {
  local name=$1
  printf '\n# %s\n' "$name"
  LOOP_CI_RERUNS=1
  LOOP_CI_TIMEOUT=1800
  "$name"
}

setup
run_test test_red_then_green_re_runs_the_failed_checks_once_and_passes
run_test test_red_then_red_aborts_after_the_re_run_naming_both_statuses
run_test test_zero_re_runs_restores_fail_fast
run_test test_nothing_re_runnable_aborts_on_the_first_red_with_the_reason
run_test test_an_api_refusal_to_re_run_aborts_on_the_first_red_when_the_bound_is_spent
run_test test_a_partial_refusal_still_reports_the_run_it_could_not_re_run
run_test test_an_unfinished_head_run_is_not_confused_with_an_older_failure
run_test test_the_re_run_bound_can_be_more_than_one
run_test test_the_ci_timeout_still_bounds_the_wait_after_a_re_run

printf '\n'
if [[ "$FAILURES" -ne 0 ]]; then
  printf '%d failure(s)\n' "$FAILURES" >&2
  exit 1
fi
printf 'all loop CI wait tests passed\n'
