#!/usr/bin/env bash
#
# loop.sh - the Agentic Pi Loop.
#
# The Loop works a batch of GitHub Issues: one headless pi Session per Issue,
# from a branch through to a merged and closed Issue, with the Session's
# workings Archived into the Target repo afterwards.
#
# A Run parses the batch, creates its per-Run log area, and runs Preflight,
# which refuses the Run - naming every offending Issue or check and what to do
# instead - before any repository state is touched. It then works each accepted
# Issue, one at a time and in the order Preflight decided: branch from the base
# branch, run exactly one headless pi Session against it, assert from the
# repository that the Session produced committed work, push, report what
# actually changed - the commits the Session made and the files they touched,
# read from the branch rather than from the Session's own account of itself -
# on the Issue and in the pull request that closes it, watch CI to conclusion,
# giving a red check one bounded re-run before it counts as a regression,
# squash-merge what is green with the branch deleted on both sides, and read the
# Issue's state back so that "merged and closed" is a checked fact rather than
# an assumption. A Run ends when the last Issue is done: there is no daemon, no
# scheduler and nothing left watching.
#
# The batch is the Loop's to order. Issues are worked in the order given, except
# where that would work an Issue before an open Blocker it names - then the
# batch is reordered so the Blocker runs first. Issues already closed are
# skipped, so re-running a batch is idempotent and safe - except a closed Issue
# whose resume record accounts for the merge, which is finished rather than
# skipped so that a Run which died between the merge and the Archive is not a
# dead end. Failure is all-or-nothing by design: the first failing Issue aborts
# the Run immediately and leaves exactly that branch and working tree behind, so
# the developer inspects one failure instead of finding several half-finished
# branches. That abort is deliberate, which is why the Preflight clean-tree and
# base-branch checks are what stop the *next* Run from compounding it: the two
# behaviours are a pair and neither is weakened alone. A failure no check anticipated -
# a command that is not there, a line with a typo in it - is reported the same
# way rather than left to end the Run on set -e's own terms: it names the
# Issue, the branch and the Run log too, because a Run that stops without
# saying what it left behind is the one failure a developer cannot act on.
#
# An abort is not a dead end. Every stage of an Issue cycle is written to that
# Issue's resume record in the log area before it acts and confirmed after it, so
# a Run that dies anywhere leaves a record naming the stage it stopped at. A
# re-run of the same command line carries the interrupted Issue on from that
# Resume point instead of starting its cycle again: the branch the previous
# attempt left is reused, the stages the record confirms are skipped - spending
# no Session where the work is already committed - and the remaining stages are
# finished. A Resume that lands in the session stage continues the conversation
# the interrupted attempt was having, by pointing pi at the Session file the
# record names, so the agent keeps what it had already worked out; when that file
# is gone - or the record names none, because the Run was killed before the
# Session wrote one - the Session starts fresh with a handover note naming the
# branch, the transcript that is not there and the work already committed, so a
# missing transcript strands no committed work. The authority stays where it
# always was: the record proposes, and git and the forge confirm, which is why
# every stage's action is written to be safe to perform again. Preflight yields
# its branch-exists and open-pull-request refusals for exactly that case, and for
# nothing else: a Blocked Issue, an ordering cycle and a dirty working tree
# refuse a resumed Issue as they refuse a fresh one.
#
# A closed Issue is skipped like any other, with one exception: a record that got
# at least as far as verify accounts for the merge, so the re-run finishes only
# what is left - the Issue's state read back, the base branch fast-forwarded to
# the merge, and the Archive committed and pushed - with no branch, no pull
# request and no Session. A stale record whose Issue is closed and already
# Archived is cleared rather than worked, so an old record cannot resurrect
# finished work.
#
# The Archive follows the merge, never travels inside the pull request: the
# Session's file is exported to HTML into the area the Target repo keeps out of
# an agent's reading list, one statistics entry is appended to a single
# session-info document in the documentation area, and both are committed on
# the base branch as one documentation commit labelled for the Issue. A
# maintainer reading a month later can see what the agent tried, not only what
# the diff says.
#
# Depends on: bash, git, the GitHub CLI (gh) authenticated for the Target repo,
# pi, the Node runtime pi itself requires (for the Session's statistics), and
# timeout(1) from coreutils. Preflight refuses the Run if one is missing, so a
# missing tool is a clear refusal and not a mangled first Issue.
#
# Usage:
#   ./loop.sh <issue-number|range> [<issue-number|range>...]
#
# An argument is a number, an ascending range, or a comma-separated list of
# both: './loop.sh 3-7,9, 12' names the same Batch as './loop.sh 3 4 5 6 7 9 12'.
# Ranges are expanded while the command line is parsed, so a range behaves
# exactly like the numbers typed out.
#
# Environment overrides (all optional; the common case needs none):
#   LOOP_BASE_BRANCH      branch a Run starts from        (default: main)
#   LOOP_REQUIRED_SKILLS  pi skills Preflight insists on  (default: implement tdd code-review)
#   LOOP_SESSION_TIMEOUT  seconds a Session may run for   (default: 7200)
#   LOOP_CI_TIMEOUT       seconds CI may take to conclude (default: 1800; the CI
#                         wait is bounded on its own, never by the Session timeout)
#   LOOP_CI_RERUNS        re-runs of the failed checks before their red counts
#                         (default: 1; 0 fails fast on the first red)
#   LOOP_MODEL            pi model for every Session      (default: pi's own choice)
#   LOOP_THINKING         pi thinking level per Session   (default: pi's own choice)
#   LOOP_LOG_DIR          parent of the per-Run log area  (default: <git-dir>/loop-logs;
#                         an override must be a path version control ignores)
#
# Exit codes:
#   0  success - every Issue was worked or legitimately skipped
#   1  the Run failed and aborted - an Issue cycle failed, or the Run stopped
#      on a failure no check anticipated
#   2  Preflight refused the Run; nothing was attempted
#
set -euo pipefail

readonly EXIT_OK=0
readonly EXIT_FAILED=1
readonly EXIT_REFUSED=2

readonly USAGE="usage: ./loop.sh <issue-number|range> [<issue-number|range>...] - each argument may be a comma-separated list"

# How many Issues one range may name. A range is a cheap way to name a milestone
# - or a milestone whose numbering has gaps - not a way to name an unbounded
# batch by accident, so a wider range is refused with the width it asked for and
# this cap. A range's bounds are added up, and bash arithmetic wraps silently at
# 2^64, so a bound longer than the digits of any Issue number is refused too: a
# bound that wrapped could make a huge range look narrow and work Issues nobody
# named. GitHub numbers an Issue within its repository, so ten digits (int32) is
# already more room than any repository has used.
readonly RANGE_WIDTH_MAX=100
readonly RANGE_BOUND_MAX_DIGITS=10

# Optional configuration. Anything not set here falls back to a working default,
# so a fresh Target repo needs no preparation and no configuration file.
LOOP_BASE_BRANCH="${LOOP_BASE_BRANCH:-main}"
LOOP_REQUIRED_SKILLS="${LOOP_REQUIRED_SKILLS:-implement tdd code-review}"
LOOP_SESSION_TIMEOUT="${LOOP_SESSION_TIMEOUT:-7200}"
LOOP_CI_TIMEOUT="${LOOP_CI_TIMEOUT:-1800}"
LOOP_CI_RERUNS="${LOOP_CI_RERUNS:-1}"
LOOP_MODEL="${LOOP_MODEL:-}"
LOOP_THINKING="${LOOP_THINKING:-}"

# How the merge's closing reference is confirmed after it: the Issue's state is
# read back, more than once, because GitHub closes it alongside the merge and
# can trail the merge command by a moment.
readonly CLOSE_VERIFY_TRIES=5
readonly CLOSE_VERIFY_DELAY=3

# How the CI wait is polled: often enough to move on as soon as a check fails,
# and rarely enough not to hammer the API. The grace period is what separates
# "this Target repo has no checks configured" from "the check has not registered
# yet", so a repo without CI is usable without a check having to appear.
readonly CI_POLL_SECONDS=10
readonly CI_NO_CHECKS_GRACE=60

# How many of the branch's most recent runs a re-run looks at. A pull request's
# branch is short-lived, so the failed checks of its head are among the newest
# runs; the cap keeps one re-run from turning into a sweep of a long branch's
# stale runs.
readonly CI_RERUN_LOOKBACK=20

# How much of a change the report publishes. Both the Issue's closing comment
# and the pull request body carry it, and a GitHub comment has a size limit, so
# the two lists are capped: a comment that summarised a large change is better
# than one that failed to post at all. The counts are always the whole change,
# so a capped report is still exact about its size.
readonly CHANGE_REPORT_MAX_COMMITS=20
readonly CHANGE_REPORT_MAX_FILES=40

# Where the Archive lands in the Target repo, relative to its root: the exported
# transcript as one HTML file per Session, in the area the repo keeps out of an
# agent's reading list, and one session-info document that every Session's
# statistics entry is appended to, in the documentation area. A transcript is a
# Session's record rather than documentation, and it is large enough that a
# later Session reading it as documentation would spend its context on it,
# which is what the archive area is for. Both areas are created if missing and
# both are committed, so a fresh Target repo needs no preparation - and
# Preflight refuses a Run whose archive or documentation area is ignored.
readonly ARCHIVE_DIR="ignore_files"
readonly DOCS_DIR="docs"
readonly SESSION_INFO_FILE="$DOCS_DIR/session_info.md"

# The resume records: one per Issue, in the log area, at a path named for the
# Issue number - `<log area>/issues/<number>/resume-record`. The log area is
# inside the git directory by default, so the records are machine-local and
# ignored by version control by construction. That is deliberate: a Resume
# continues work on the machine that did it, and a record is not part of the
# repository's history.
readonly RESUME_RECORD_DIR="issues"
readonly RESUME_RECORD_NAME="resume-record"

# The stages of the Issue cycle, in the order one cycle performs them. These are
# the Resume points: a record names the stage whose action was about to happen or
# had just happened, and a Resume continues from there. `done` is the whole cycle
# finished, and is left in the record rather than deleted so that "has this Issue
# been run before?" stays answerable.
readonly STAGES=(branch session report push pull-request ci merge verify sync archive done)

# Run identity and the log area it writes into.
RUN_ID="$(date -u +%Y%m%dT%H%M%SZ)-$$"
RUN_DIR=""
RUN_LOG=""
TEE_PID=""

# The Session working the current Issue: its stable identifier, the files it
# owns inside the Run's log area, and how its pi process ended.
SESSION_ID=""
SESSION_DIR=""
SESSION_FILE=""
SESSION_RAW=""
SESSION_STATUS=0

# The pull request the current Issue cycle opened, once it got that far. A
# failure after this point leaves that pull request behind too, so it is named
# in the failure report as state the developer has to deal with.
ISSUE_PR_URL=""

# The Issue cycle in flight. Its work happens in functions that have no reason
# to know which Issue they are serving, so the cycle publishes itself here: a
# failure that ends the Run names the Issue and the branch it was working, and
# the cycle clears both when it is done. CYCLE_START_STAGE is the stage this
# attempt starts at - the branch stage for a fresh cycle, and the Resume point
# the record names for a resumed one, so the stages before it are skipped rather
# than repeated.
CYCLE_ISSUE=""
CYCLE_BRANCH=""
CYCLE_START_STAGE=""

# The resume records read for this Run, one entry per field of the record, keyed
# by Issue number. The fields are held here between stages because every write
# carries the ones earlier stages set: the branch, the base commit, the Session
# file and the pull request have to survive from the stage that learned them to
# the stage that needs them. RESUMED_ISSUES is the Batch's Issues whose record
# says the previous attempt was interrupted, in the order given.
RESUMED_ISSUES=()
declare -A RESUME_RUN=() RESUME_BRANCH=() RESUME_BASE_BRANCH=()
declare -A RESUME_BASE_COMMIT=() RESUME_STAGE=() RESUME_STATE=()
declare -A RESUME_ATTEMPTS=() RESUME_SESSION=() RESUME_PR=()
declare -A RESUME_UPDATED=() RESUME_PATH=() RESUME_POINT=()
declare -A RESUME_INTERRUPTED=()

# The Batch's Issues whose previous attempt got past the merge, so their Issue is
# already closed and only the last stages are left. Preflight accepts one even
# though a closed Issue is normally skipped, and its cycle finishes what the
# merge left without a branch, a pull request or a Session.
declare -A FINISHING_ISSUES=()

# Set once a failure report is being written, so a failure inside the reporting
# is not reported again on top of it.
FAILURE_REPORTED=0

# The Target repo, resolved from the working directory the Loop is invoked in,
# and the log area the Run writes into - which is also where the resume records
# live, so it is known before any record is read.
TARGET_REPO=""
GIT_DIR_PATH=""
LOG_ROOT=""

# The batch: as given with every range expanded, minus duplicates; the listed
# Issues that are still open; and those that Preflight accepted, in the order
# they will be worked. WILL_RUN is reordered by Preflight when a Blocker is
# listed after the Issue it blocks, so it - never INPUT_ISSUES - is the order the
# Run works.
#
# Expansion happens while the command line is parsed, before the Preflight checks
# that read the Batch, so the Batch a range names is the Batch a typed list names:
# the same duplicate rule, the same order, the same Issues checked. It happens in
# collect_batch rather than in validate_args so that the duplicate note lands
# after the Run's startup banner, which is the order the log reads in.
INPUT_ISSUES=()
# The numbers the Batch already holds, for the duplicate rule.
declare -A IN_BATCH=()
# Numbers only a range named, mapped to that range. A range that reaches past the
# end of a milestone's numbering is a gap, not a typo, so such a number is the
# one number a Run may skip; a number an argument gave explicitly is never in
# here, because a typo in it must refuse rather than work nothing.
declare -A FROM_RANGE=()
# The ranges the command line named, in the order given, each with the numbers it
# expanded to - and the numbers only a range named that no Issue answered. The
# Run's plan prints both before the first Issue cycle starts.
RANGES=()
declare -A RANGE_EXPANSION=()
SKIPPED_RANGE_NUMBERS=()
OPEN_LISTED=()
WILL_RUN=()
declare -A TITLES=()
declare -A BODIES=()
declare -A BRANCHES=()
# The ordering: whether Preflight changed the order, so the plan it prints never
# calls a reordered batch "the order given"; and BLOCKERS[$number], the open
# Blockers of an Issue that are themselves being worked - space separated, and
# the ordering edges, nothing else.
REORDERED=0
declare -A BLOCKERS=()

# Accumulated refusals: WHY[i] and FIX[i] describe the same problem. Preflight
# collects every problem it can see rather than stopping at the first, so a
# developer fixes one command line instead of playing whack-a-mole.
REFUSAL_WHY=()
REFUSAL_FIX=()

# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------

# Everything the Loop prints goes through log, and everything on stdout/stderr
# is teed into the Run's log once the log area exists.
log() { printf '%s\n' "$*"; }

# Diagnostics about things the Loop is ignoring, or about output it is about to
# capture. These go to stderr so they never pollute a value captured from stdout.
note() { printf '%s\n' "$*" >&2; }

refuse() {
  REFUSAL_WHY+=("$1")
  REFUSAL_FIX+=("${2:-}")
}

# Print every accumulated refusal and stop. Called only before repository state
# is touched, so a refused Run leaves nothing behind to clean up.
flush_refusals() {
  local i
  log ""
  log "refusing the Run:"
  for i in "${!REFUSAL_WHY[@]}"; do
    log "  - ${REFUSAL_WHY[$i]}"
    if [[ -n "${REFUSAL_FIX[$i]}" ]]; then
      log "    fix: ${REFUSAL_FIX[$i]}"
    fi
  done
  log ""
  log "nothing was attempted; the Target repo is unchanged (exit $EXIT_REFUSED)."
  exit "$EXIT_REFUSED"
}

# ---------------------------------------------------------------------------
# Naming
# ---------------------------------------------------------------------------

slugify() {
  local slug
  slug="$(printf '%s' "$1" \
    | tr '[:upper:]' '[:lower:]' \
    | sed -E 's/[^a-z0-9]+/-/g; s/^-+//; s/-+$//')"
  slug="${slug:0:60}"
  slug="${slug%-}"
  printf '%s' "$slug"
}

# A branch is named from the Issue number and a slug of its title, so branch,
# pull request and Archive are all traceable back to the Issue by name.
branch_name_for() {
  local number="$1" slug
  slug="$(slugify "$2")"
  if [[ -n "$slug" ]]; then
    printf 'issue-%s-%s' "$number" "$slug"
  else
    printf 'issue-%s' "$number"
  fi
}

# ---------------------------------------------------------------------------
# Argument parsing
# ---------------------------------------------------------------------------

# The items of the argument being split, kept here rather than returned, because
# a function cannot hand an array back to its caller.
ARG_ITEMS=()

# One argument's items, split on commas, into ARG_ITEMS. A trailing comma is a
# redundant separator rather than an empty item, so '3,7,' and '3,7' are the same
# command; an empty item anywhere else is kept, so it can be named and refused
# rather than silently dropped. Space around an item is the separator's, not the
# number's, so '1, 2' and '1,2' name the same Batch - and so does a quoted list,
# which is the same command line with the same spaces in a different place.
split_arg_items() {
  local rest="$1" item
  ARG_ITEMS=()
  while [[ -n "$rest" ]]; do
    if [[ "$rest" == *,* ]]; then
      item="${rest%%,*}"
      rest="${rest#*,}"
    else
      item="$rest"
      rest=""
    fi
    item="${item#"${item%%[![:space:]]*}"}"
    item="${item%"${item##*[![:space:]]}"}"
    # An empty item the trailing comma left behind is the separator's again, not
    # the developer's: '3,7,' and '3,7, ' name the same command as '3,7'.
    if [[ -z "$item" && -z "$rest" ]]; then
      break
    fi
    ARG_ITEMS+=("$item")
  done
}

# What an item is, and what a range's bounds are. One classifier for both
# passes, so the grammar is written once: what validate_args accepts and what
# collect_batch expands cannot drift apart. ARG_ITEMS is how an argument's items
# reach a caller; these are how one item's parts do.
ITEM_IS_RANGE=0
ITEM_START=""
ITEM_END=""

classify_arg_item() {
  ITEM_IS_RANGE=0
  ITEM_START=""
  ITEM_END=""
  if [[ "$1" =~ ^([1-9][0-9]*)-([1-9][0-9]*)$ ]]; then
    ITEM_IS_RANGE=1
    ITEM_START="${BASH_REMATCH[1]}"
    ITEM_END="${BASH_REMATCH[2]}"
  fi
}

# One item of an argument, already split out and trimmed: a positive Issue
# number, or an ascending range of them. Anything else is refused rather than
# guessed at, and so is a range that descends or is wider than the cap - the
# whole point of naming a range is that writing it is cheaper than listing it,
# so what it stands for has to be what the developer meant, and a Batch of the
# wrong Issues is the one outcome a mistyped range must not produce.
validate_arg_item() {
  local item="$1" arg="$2" width
  if [[ -z "$item" ]]; then
    refuse "unrecognised argument '$arg' - it has an empty item where a number should be" \
      "give a number, or an ascending range like '3-7', between every pair of commas: $USAGE"
    return 0
  fi
  if [[ "$item" =~ ^[1-9][0-9]*$ ]]; then
    return 0
  fi
  classify_arg_item "$item"
  if (( ! ITEM_IS_RANGE )); then
    refuse "unrecognised argument '$arg' - '$item' is neither an Issue number nor a range" \
      "pass positive Issue numbers, or ascending ranges like '3-7': $USAGE"
    return 0
  fi
  if ((${#ITEM_START} > RANGE_BOUND_MAX_DIGITS)) || ((${#ITEM_END} > RANGE_BOUND_MAX_DIGITS)); then
    refuse "the range '$item' names a number of more than $RANGE_BOUND_MAX_DIGITS digits, which no Issue number is" \
      "pass the Issue numbers the Target repo actually has: $USAGE"
    return 0
  fi
  if ((ITEM_END < ITEM_START)); then
    refuse "the range '$item' descends from $ITEM_START to $ITEM_END" \
      "name it ascending, as '$ITEM_END-$ITEM_START'"
    return 0
  fi
  width=$((ITEM_END - ITEM_START + 1))
  if ((width > RANGE_WIDTH_MAX)); then
    refuse "the range '$item' covers $width Issues, more than the $RANGE_WIDTH_MAX a single range may name" \
      "split it into ranges of at most $RANGE_WIDTH_MAX Issues: $USAGE"
    return 0
  fi
}

# The argument form the Loop accepts is one or more Issue numbers, ranges or
# comma-separated lists of them. Every argument is validated before any of them
# is expanded, so a refusal names the problem in the command line rather than
# half a Batch.
validate_args() {
  local arg item
  if (( $# == 0 )); then
    refuse "no Issues were given on the command line" \
      "give one or more Issue numbers, ranges or comma-separated lists of them: $USAGE"
    return
  fi
  for arg in "$@"; do
    split_arg_items "$arg"
    if ((${#ARG_ITEMS[@]} == 0)); then
      refuse "unrecognised argument '$arg' - the Loop takes Issue numbers, ranges and comma-separated lists of them, nothing else" \
        "pass positive Issue numbers or ascending ranges only: $USAGE"
      continue
    fi
    for item in "${ARG_ITEMS[@]}"; do
      validate_arg_item "$item" "$arg"
    done
  done
}

# One number into the Batch, once. Duplicates are a redundant command line, not
# an ambiguous one: work the Issue once and say so - and a number a range reached
# and an argument also named is the same duplicate, because expansion is what
# makes a range behave like the numbers typed out.
add_to_batch() {
  local number="$1" range="$2"
  if [[ -z "$range" ]]; then
    # A number an argument gave explicitly is never skippable, whichever order
    # the argument and the range reached it in - including the order that made
    # its range a duplicate. Cleared rather than unset: bash 4.0's unset reads a
    # subscript literally, and every read below treats an empty entry as absent.
    FROM_RANGE[$number]=""
  fi
  if [[ -n "${IN_BATCH[$number]:-}" ]]; then
    log "note: #$number was listed more than once - it will be worked once"
    return 0
  fi
  IN_BATCH[$number]=1
  INPUT_ISSUES+=("$number")
  if [[ -n "$range" ]]; then
    FROM_RANGE[$number]="$range"
  fi
}

# The Batch is the command line with every range expanded, in the order given.
# Every item here was already accepted by validate_args, so a range has ascending
# bounds within the cap and anything else is a positive number.
collect_batch() {
  local arg item number expansion
  for arg in "$@"; do
    split_arg_items "$arg"
    for item in "${ARG_ITEMS[@]}"; do
      classify_arg_item "$item"
      if (( ! ITEM_IS_RANGE )); then
        add_to_batch "$item" ""
        continue
      fi
      expansion=""
      for ((number = ITEM_START; number <= ITEM_END; number++)); do
        expansion+="$number "
        add_to_batch "$number" "$item"
      done
      # A range named twice expands once, so the plan prints its numbers once.
      if [[ -z "${RANGE_EXPANSION[$item]:-}" ]]; then
        RANGES+=("$item")
        RANGE_EXPANSION[$item]="$expansion"
      fi
    done
  done
}

# ---------------------------------------------------------------------------
# The Run's log area
# ---------------------------------------------------------------------------

# The current directory must belong to a git work tree: the Loop infers its
# Target repo from that, and never takes a repository name on the command line.
# This runs before the log area exists, so it refuses on its own.
establish_repo_context() {
  if ! TARGET_REPO="$(git rev-parse --show-toplevel 2>/dev/null)"; then
    refuse "the current directory is not inside a git work tree" \
      "run the Loop from inside the Target repo whose Issues you want worked"
    flush_refusals
  fi
  GIT_DIR_PATH="$(git rev-parse --absolute-git-dir)"
}

# The log area lives inside the git directory, which version control ignores by
# construction - so the Run's own log never shows up as a modification a refusal
# has to leave behind, and never bloats the Target repo. The resume records live
# in the same area, at a path stable across Runs rather than inside this Run's
# own directory.
setup_log_area() {
  local log_root="${LOOP_LOG_DIR:-$GIT_DIR_PATH/loop-logs}"
  local created_root=0 status_out=""

  [[ -d "$log_root" ]] || created_root=1
  if ! mkdir -p "$log_root" "$log_root/$RUN_ID"; then
    refuse "cannot create the Run's log area at '$log_root'" \
      "choose a writable path, or unset LOOP_LOG_DIR to use its default inside the git directory"
    flush_refusals
  fi
  LOG_ROOT="$log_root"
  RUN_DIR="$log_root/$RUN_ID"
  RUN_LOG="$RUN_DIR/run.log"
  : >"$RUN_LOG"

  # An overridden log area is only usable if version control already ignores it.
  # Anything else would make creating the log dirty the Target repo, which the
  # clean-tree check below would then refuse as un-fixable.
  if status_out="$(git status --porcelain -- "$log_root" 2>/dev/null)" && [[ -n "$status_out" ]]; then
    rm -rf "$RUN_DIR"
    if (( created_root )); then
      rmdir "$log_root" 2>/dev/null || true
    fi
    refuse "the log area '$log_root' is not ignored by version control" \
      "unset LOOP_LOG_DIR - its default lives inside the git directory - or ignore that path in the Target repo"
    flush_refusals
  fi

  # From here on, everything the Loop prints - including git's and gh's own
  # output - lands in the Run's log as well as on the terminal.
  exec > >(tee -a "$RUN_LOG") 2>&1
  TEE_PID=$!
  # bash does not wait for the tee, so flush it before the Loop exits: a
  # refusal's last lines are exactly the ones worth keeping.
  trap 'exec 1>&- 2>&-; wait "$TEE_PID" 2>/dev/null || true' EXIT
}

# ---------------------------------------------------------------------------
# The resume record
# ---------------------------------------------------------------------------

# Where one Issue's record lives. The path is stable across Runs and named for
# the Issue number, so the record is readable, editable and deletable with
# ordinary tools - which is what makes "start this Issue over" deleting a file.
resume_record_path() {
  printf '%s/%s/%s/%s' "$LOG_ROOT" "$RESUME_RECORD_DIR" "$1" "$RESUME_RECORD_NAME"
}

# A stage's position in the Issue cycle, or non-zero when it is not one of them -
# the one way a record can be unreadable.
stage_index() {
  local stage="$1" index
  for index in "${!STAGES[@]}"; do
    if [[ "${STAGES[$index]}" == "$stage" ]]; then
      printf '%s' "$index"
      return 0
    fi
  done
  return 1
}

# A stage's name as it is written for a person.
resume_point_label() {
  if [[ "$1" == "pull-request" ]]; then
    printf 'pull request'
  else
    printf '%s' "$1"
  fi
}

# Where a Resume continues from. The record names the stage whose action was
# about to happen; when that action is confirmed done, the Resume continues from
# the stage after it, and otherwise the stage is performed again - which is safe
# to do, and is exactly why every stage's action is written to be repeatable.
resume_point_for() {
  local number="$1" stage="${RESUME_STAGE[$1]:-}" state="${RESUME_STATE[$1]:-}" index
  [[ -n "$stage" ]] || return 1
  if [[ "$stage" == "done" ]]; then
    printf 'done'
    return 0
  fi
  index="$(stage_index "$stage")" || return 1
  if [[ "$state" == "done" ]]; then
    printf '%s' "${STAGES[$((index + 1))]}"
  else
    printf '%s' "$stage"
  fi
}

# The Resume points whose stage still works on the Issue's branch. Up to the pull
# request the interrupted attempt's branch is there to be continued on; from the
# merge on it has been deleted, so a Resume there must not expect it.
resume_needs_branch() {
  case "$1" in
    branch|session|report|push|pull-request|ci) return 0 ;;
  esac
  return 1
}

# The Resume points whose stage expects the branch to carry committed work:
# everything from the report, which reads those commits, up to the merge, which
# is what puts them on the trunk. The Session's success is asserted from the
# branch when it runs, and a Resume past that stage confirms it from git again
# rather than taking the record's word for it.
resume_needs_commits() {
  case "$1" in
    report|push|pull-request|ci) return 0 ;;
  esac
  return 1
}

# The Session file a Resume at the session stage continues: the one the record
# names, when it is still there to continue. A file that is gone - or a record
# that names none, because the Run died before the Session wrote one - is a fresh
# Session's, which is why this prints nothing rather than refusing.
session_to_continue() {
  local previous_session="${1:-}"
  if [[ -n "$previous_session" && -s "$previous_session" ]]; then
    printf '%s' "$previous_session"
  fi
}

# The Resume points a closed Issue can still be finished from: the merge is
# already accounted for, so what is left is to read the Issue's state back,
# fast-forward the base branch to the merge and commit the Archive - no branch,
# no pull request and no Session. A record that stops before verify is not this
# case: the merge stage was not confirmed, so whether the Issue was closed by a
# merge - or by a person - is not something the record accounts for, and such a
# closed Issue is skipped exactly as before.
resume_finishes_closed_issue() {
  case "$1" in
    verify|sync|archive|done) return 0 ;;
  esac
  return 1
}

# Whether the record's whole cycle is confirmed, so an Issue that is open again is
# fresh work rather than a Resume. `stage=done` is the cycle's own word for it,
# and the last stage confirmed is the same thing one write earlier: a Run killed
# between confirming the Archive and marking the cycle done leaves that, and a
# Resume from there would perform no stage at all and report success.
resume_cycle_finished() {
  [[ "${RESUME_STAGE[$1]:-}" == "done" ]] || [[ "$(resume_point_for "$1" || true)" == "done" ]]
}

# Whether the branch has committed work the base branch does not - the same fact
# the Session's own success assertion reads.
branch_is_ahead() {
  local branch="$1" ahead
  ahead="$(git rev-list --count "$LOOP_BASE_BRANCH..$branch" 2>/dev/null)" || return 1
  [[ "$ahead" -gt 0 ]]
}

# One record read into the per-Issue fields. Non-zero when the file is missing or
# is not a record this Loop wrote: a record the Loop cannot read must not be
# trusted to propose a branch to push or a pull request to merge, so it is
# refused rather than guessed at.
load_resume_record() {
  local number="$1" path="$2" line key value
  local -A fields=()

  [[ -f "$path" ]] || return 1
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -n "$line" ]] || continue
    [[ "$line" == *=* ]] || return 2
    key="${line%%=*}"
    value="${line#*=}"
    case "$key" in
      issue|run|branch|base_branch|base_commit|stage|state|attempts|session_file|pr_url|updated)
        fields[$key]="$value" ;;
      *) return 2 ;;
    esac
  done <"$path"

  [[ "${fields[issue]:-}" == "$number" ]] || return 2
  [[ -n "${fields[branch]:-}" ]] || return 2
  [[ "${fields[attempts]:-0}" =~ ^[0-9]+$ ]] || return 2
  if [[ "${fields[stage]:-}" != "done" ]]; then
    stage_index "${fields[stage]:-}" >/dev/null || return 2
    case "${fields[state]:-}" in
      in-progress|done) ;;
      *) return 2 ;;
    esac
  fi

  RESUME_RUN[$number]="${fields[run]:-}"
  RESUME_BRANCH[$number]="${fields[branch]:-}"
  RESUME_BASE_BRANCH[$number]="${fields[base_branch]:-}"
  RESUME_BASE_COMMIT[$number]="${fields[base_commit]:-}"
  RESUME_STAGE[$number]="${fields[stage]:-}"
  RESUME_STATE[$number]="${fields[state]:-}"
  RESUME_ATTEMPTS[$number]="${fields[attempts]:-0}"
  RESUME_SESSION[$number]="${fields[session_file]:-}"
  RESUME_PR[$number]="${fields[pr_url]:-}"
  RESUME_UPDATED[$number]="${fields[updated]:-}"
  RESUME_PATH[$number]="$path"
  return 0
}

# Write the record for one Issue. It is written to a temporary file and moved
# into place, so a Run killed inside the write leaves the previous record or the
# new one, never half of one - the record is the only thing a later Run trusts to
# know where an interrupted cycle stopped.
resume_record_write() {
  local number="$1" path dir tmp
  path="$(resume_record_path "$number")"
  dir="${path%/*}"
  tmp="$dir/.$RESUME_RECORD_NAME.$$"

  mkdir -p "$dir" 2>/dev/null || return 1
  if ! {
    printf 'issue=%s\n' "$number"
    printf 'run=%s\n' "${RESUME_RUN[$number]:-}"
    printf 'branch=%s\n' "${RESUME_BRANCH[$number]:-}"
    printf 'base_branch=%s\n' "${RESUME_BASE_BRANCH[$number]:-}"
    printf 'base_commit=%s\n' "${RESUME_BASE_COMMIT[$number]:-}"
    printf 'stage=%s\n' "${RESUME_STAGE[$number]:-}"
    printf 'state=%s\n' "${RESUME_STATE[$number]:-}"
    printf 'attempts=%s\n' "${RESUME_ATTEMPTS[$number]:-0}"
    printf 'session_file=%s\n' "${RESUME_SESSION[$number]:-}"
    printf 'pr_url=%s\n' "${RESUME_PR[$number]:-}"
    printf 'updated=%s\n' "${RESUME_UPDATED[$number]:-}"
  } >"$tmp" 2>/dev/null; then
    rm -f "$tmp" 2>/dev/null || true
    return 1
  fi
  if ! mv -f "$tmp" "$path" 2>/dev/null; then
    rm -f "$tmp" 2>/dev/null || true
    return 1
  fi
  return 0
}

# A record that cannot be written aborts the Run naming the path: a Run that
# silently cannot Resume is a broken promise, and a stage that acted without the
# record naming it is a stage no later Run can find.
resume_record_write_or_abort() {
  local number="$1" branch="$2"
  if ! resume_record_write "$number"; then
    abort_run "$number" "$branch" \
      "the resume record at '$(resume_record_path "$number")' could not be written - a Run that cannot record where it got to cannot Resume"
  fi
}

# Write-ahead: the record names the stage about to act before it acts, so a Run
# killed in the middle of that stage leaves it in progress and a Resume knows to
# re-verify it rather than skip it.
resume_record_begin_stage() {
  local number="$1" branch="$2" stage="$3"
  RESUME_RUN[$number]="$RUN_ID"
  RESUME_BRANCH[$number]="$branch"
  RESUME_BASE_BRANCH[$number]="$LOOP_BASE_BRANCH"
  if [[ -z "${RESUME_BASE_COMMIT[$number]:-}" ]]; then
    RESUME_BASE_COMMIT[$number]="$(git rev-parse "$LOOP_BASE_BRANCH")"
  fi
  RESUME_STAGE[$number]="$stage"
  if [[ "$stage" == "done" ]]; then
    RESUME_STATE[$number]="done"
  else
    RESUME_STATE[$number]="in-progress"
  fi
  RESUME_UPDATED[$number]="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  resume_record_write_or_abort "$number" "$branch"
}

# ... and confirms it afterwards, so a later Run continues from the stage after
# this one instead of performing it again.
resume_record_done_stage() {
  local number="$1" branch="$2" stage="$3"
  RESUME_STAGE[$number]="$stage"
  RESUME_STATE[$number]="done"
  RESUME_UPDATED[$number]="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  resume_record_write_or_abort "$number" "$branch"
}

# The attempt this cycle is: counted in the record so a repeated failure is
# visible, and written write-ahead like every stage, so a Run killed before its
# first stage still leaves a record naming what it was about to do.
resume_record_start_attempt() {
  local number="$1" branch="$2" stage="${RESUME_POINT[$1]:-branch}"
  RESUME_ATTEMPTS[$number]=$(( ${RESUME_ATTEMPTS[$number]:-0} + 1 ))
  resume_record_begin_stage "$number" "$branch" "$stage"
}

# The Session's file, recorded before the session stage is confirmed: it is what
# the Archive is produced from, so a Resume past that stage has to find it.
resume_record_set_session() {
  RESUME_SESSION[$1]="$2"
}

# The pull request's URL, recorded before the pull-request stage is confirmed:
# every stage after it names the pull request, so a Resume past it must find the
# one this cycle opened rather than open another.
resume_record_set_pr() {
  RESUME_PR[$1]="$2"
}

# A cycle that finished leaves its record marked done rather than deleting it, so
# "has this Issue been run before?" stays answerable from the log area.
resume_record_finish_cycle() {
  local number="$1" branch="$2"
  RESUME_STAGE[$number]="done"
  RESUME_STATE[$number]="done"
  RESUME_UPDATED[$number]="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  resume_record_write_or_abort "$number" "$branch"
}

# A stale interrupted record whose Issue is closed and already Archived is
# cleared rather than worked: the cycle it describes is finished, and a record
# still saying "interrupted" would let an old record resurrect finished work on
# the next Run. It is marked done rather than deleted, exactly as a cycle that
# finished leaves it, so "has this Issue been run before?" stays answerable. A
# record that cannot be cleared refuses the Run rather than being worked, for the
# same reason a record that cannot be written aborts it.
clear_resume_record() {
  local number="$1"
  RESUME_STAGE[$number]="done"
  RESUME_STATE[$number]="done"
  RESUME_UPDATED[$number]="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  if ! resume_record_write "$number"; then
    refuse "the stale resume record at '$(resume_record_path "$number")' could not be cleared" \
      "make the log area writable, or delete the record by hand: rm '$(resume_record_path "$number")'"
    return 1
  fi
  return 0
}

# A record whose cycle is done is no record when its Issue is open again: a
# finished cycle leaves its record behind, but a reopened Issue is a fresh cycle,
# and this attempt overwrites the record when it starts. Every field goes, not
# just the Resume point, so the fresh cycle's record carries nothing of the
# finished one - an old attempt count, Session file or pull request URL would
# otherwise be read out of the log as if it were this attempt's. Cleared rather
# than unset, because bash 4.0's unset reads a subscript literally and every read
# here treats an empty entry as absent.
forget_resume_record() {
  local number="$1"
  RESUME_RUN[$number]=""
  RESUME_BRANCH[$number]=""
  RESUME_BASE_BRANCH[$number]=""
  RESUME_BASE_COMMIT[$number]=""
  RESUME_STAGE[$number]=""
  RESUME_STATE[$number]=""
  RESUME_ATTEMPTS[$number]=""
  RESUME_SESSION[$number]=""
  RESUME_PR[$number]=""
  RESUME_UPDATED[$number]=""
  RESUME_PATH[$number]=""
  RESUME_POINT[$number]=""
  RESUME_INTERRUPTED[$number]=0
}

# Read the Batch's resume records, before Preflight's repository checks, so the
# checks that have to name an interrupted Issue can. A record the Loop cannot
# read refuses the Run rather than being guessed at: the record proposes a branch,
# a push and a merge, and guessing at one would be guessing about repository
# state.
sweep_resume_records() {
  local number path
  for number in "${INPUT_ISSUES[@]}"; do
    path="$(resume_record_path "$number")"
    [[ -f "$path" ]] || continue
    if ! load_resume_record "$number" "$path"; then
      refuse "the resume record at '$path' is not a record this Loop wrote" \
        "read it, then either fix its key=value lines or delete it to start #$number over: rm '$path'"
      continue
    fi
    # A record marked done is a finished cycle, not an interrupted one: it stays
    # in place so "has this Issue been run before?" stays answerable, and it is
    # handled once the Issue's own state has been read.
    if [[ "${RESUME_STAGE[$number]}" != "done" ]]; then
      RESUME_INTERRUPTED[$number]=1
      RESUMED_ISSUES+=("$number")
    fi
  done
}

# The Run header names every Issue whose record says the previous attempt was
# interrupted, and the Resume point that record proposes. Whether git and gh
# agree is Preflight's to confirm, and the Run log carries both sides.
announce_resumes() {
  local number point
  ((${#RESUMED_ISSUES[@]})) || return 0
  log "Resuming interrupted Issue cycle(s), from the resume records in the log area:"
  for number in "${RESUMED_ISSUES[@]}"; do
    if resume_cycle_finished "$number"; then
      # Not a Resume to announce: the record accounts for a whole cycle, so an
      # Issue that is open again starts a fresh cycle and a closed one is cleared
      # as a stale record rather than worked. Both say so below - the plan names
      # no Resume point for it, and Preflight logs which of the two it is.
      continue
    fi
    point="$(resume_point_for "$number" || true)"
    [[ -n "$point" ]] || point="${RESUME_STAGE[$number]}"
    log "  #$number from '$(resume_point_label "$point")'"
    log "    record says: run=${RESUME_RUN[$number]:-unknown}, branch=${RESUME_BRANCH[$number]}, base=${RESUME_BASE_BRANCH[$number]}@${RESUME_BASE_COMMIT[$number]:-unknown}, stage=${RESUME_STAGE[$number]}/${RESUME_STATE[$number]}, attempt ${RESUME_ATTEMPTS[$number]}, session=${RESUME_SESSION[$number]:-none}, pull request=${RESUME_PR[$number]:-none}"
    log "    record:      ${RESUME_PATH[$number]}"
  done
  log ""
}

# What an interrupted record claims, on one line. The first of the three parts
# every "the record and the repository disagree" refusal prints: the claim, what
# git and gh show for it, and the commands that reconcile them.
resume_claim_line() {
  local number="$1"
  printf 'the record claims branch=%s, base=%s@%s, stage=%s/%s, session=%s, pull request=%s' \
    "${RESUME_BRANCH[$number]:-none}" \
    "${RESUME_BASE_BRANCH[$number]:-none}" "${RESUME_BASE_COMMIT[$number]:-none}" \
    "${RESUME_STAGE[$number]:-none}" "${RESUME_STATE[$number]:-none}" \
    "${RESUME_SESSION[$number]:-none}" "${RESUME_PR[$number]:-none}"
}

# The second part: what git and gh actually show for a branch. Read rather than
# believed, because the record proposes and the repository confirms - a branch
# that is only in the record, or a pull request that has been closed, is exactly
# what a Resume must not walk into. A remote that cannot be read is reported as
# unknown rather than as an absent branch: "origin could not be asked" and "origin
# does not have it" are different answers, and only one of them means the
# interrupted attempt's branch has been deleted.
resume_observed_line() {
  local number="$1" branch="$2" open_prs="$3" origin_state="${4:-}" local_state=no pr
  if branch_exists_locally "$branch"; then
    local_state=yes
  fi
  # A caller that has already asked origin passes the answer it got, so the line
  # cannot report a different one than the refusal it sits in.
  [[ -n "$origin_state" ]] || origin_state="$(origin_branch_state "$branch")"
  printf 'git shows branch %s local=%s origin=%s' "$branch" "$local_state" "$origin_state"
  if pr="$(open_pr_for "$number" "$branch" "$open_prs")"; then
    printf ', gh shows the open pull request %s' "$pr"
  else
    printf ', gh shows no open pull request on it'
  fi
}

# Both sides of the disagreement, logged next to each other, so every Resume -
# and every refusal about one - is auditable from the Run log.
resume_evidence() {
  local number="$1" branch="$2" open_prs="$3"
  log "resume: #$number $(resume_claim_line "$number")"
  log "resume: #$number $(resume_observed_line "$number" "$branch" "$open_prs")"
}

# The default log area, which is where the resume records live unless
# LOOP_LOG_DIR moved them. A record that is not where this Run reads is the one
# "no record" a developer can be told apart from "no error": the override
# changed the path, and the record is still there under the default.
default_log_root() {
  printf '%s/loop-logs' "$GIT_DIR_PATH"
}

# A half-finished attempt that no resume record accounts for. Preflight refuses it
# exactly as it always did, but the refusal carries the three things every
# disagreement refusal carries: the record's absence, what git and gh show, and
# the commands that reconcile them. The one absence that is not really an absence
# is named as exactly that - a changed LOOP_LOG_DIR means the record exists, just
# not where this Run reads it - so "no record" is never mistaken for "no error".
no_record_refusal() {
  local number="$1" branch="$2" open_prs="$3" found="$4" fix="$5"
  local default_root default_record
  default_root="$(default_log_root)"
  default_record="$default_root/$RESUME_RECORD_DIR/$number/$RESUME_RECORD_NAME"
  if [[ "$LOG_ROOT" != "$default_root" && -f "$default_record" ]]; then
    refuse "Issue #$number has no resume record where this Run reads them ('$(resume_record_path "$number")'), yet $found - $(resume_observed_line "$number" "$branch" "$open_prs"); the default log area holds a record for #$number at '$default_record', so the log area override changed where the records live" \
      "re-run with the log area that holds the record (unset LOOP_LOG_DIR), or delete it to start #$number over: rm '$default_record'"
    return 0
  fi
  refuse "Issue #$number has no resume record at '$(resume_record_path "$number")', yet $found - $(resume_observed_line "$number" "$branch" "$open_prs")" \
    "$fix"
}

# Whether the recorded base commit is still a foundation the interrupted attempt's
# committed work can be continued on: still in the repository, and still reachable
# from the branch the Resume will continue against. A rebase, a force-push or a
# garbage collection that removed it has rewritten the foundation, which is a
# refusal; a base branch that has merely moved ahead still contains it, which is a
# note. Non-zero means it is not reachable, and the caller says which case it was.
base_commit_reachable() {
  local commit="$1" branch="$2" tip
  [[ -n "$commit" ]] || return 1
  git cat-file -e "$commit^{commit}" 2>/dev/null || return 1
  tip="$(git rev-parse "$branch" 2>/dev/null)" || return 1
  git merge-base --is-ancestor "$commit" "$tip" 2>/dev/null
}

# The fix every refusal that means "this record cannot be Resumed" ends with: the
# record deleted, which is the executable form of "start this Issue over".
start_over_fix() {
  printf "start #%s over from scratch by deleting its resume record: rm '%s'" \
    "$1" "$(resume_record_path "$1")"
}

# Whether the base branch has merely moved ahead of the recorded base commit: a
# fast-forward on top of the foundation the interrupted attempt built on. That is
# logged rather than refused, because the committed work still sits on the commit
# it was built from and the remaining stages merge onto the branch as it is now.
base_branch_moved_ahead() {
  local commit="$1" branch="$2" tip
  [[ -n "$commit" ]] || return 1
  tip="$(git rev-parse "$branch" 2>/dev/null)" || return 1
  [[ "$tip" != "$commit" ]]
}

# The state of the pull request the record names, as the forge reports it: open,
# merged, or closed without merging. A pull request the record names is the one
# the interrupted attempt opened, so a Resume has to continue on it rather than
# open a second one. Non-zero means the forge could not be asked, which must never
# be read as "no pull request".
pr_state_of() {
  local url="$1" out status=0
  out="$(gh pr view "$url" --json state,mergedAt --jq '"\(.state)\t\(.mergedAt // "")"' 2>&1)" || status=1
  printf '%s' "${out##*$'\n'}"
  return "$status"
}

# ---------------------------------------------------------------------------
# Preflight
# ---------------------------------------------------------------------------

# The tools the Run cannot start without: the GitHub CLI, authenticated, and the
# pi skills the Session will be told to follow.
preflight_environment() {
  local skill root found home="${HOME:-}"
  local skills=() missing=()

  if ! command -v gh >/dev/null 2>&1; then
    refuse "the GitHub CLI (gh) is not installed" \
      "install the GitHub CLI (https://cli.github.com), then run 'gh auth login'"
  elif ! gh auth status >/dev/null 2>&1; then
    refuse "the GitHub CLI is not authenticated" \
      "run 'gh auth login' (or export a working GH_TOKEN) and try again"
  fi

  # Without pi there is no Session at all, and without timeout(1) a Session
  # could not be bounded: both are refused here rather than halfway through the
  # first Issue, which would leave a branch behind for a missing tool.
  if ! command -v pi >/dev/null 2>&1; then
    refuse "pi is not on PATH" \
      "install pi so that 'pi --version' works from this shell"
  fi

  if ! command -v timeout >/dev/null 2>&1; then
    refuse "timeout(1) is not on PATH, so a Session could not be bounded" \
      "install GNU coreutils, which provides the timeout that stops a stalled Session"
  fi

  # The Session's statistics are read from its own JSONL file with the Node
  # runtime pi itself runs on. Refusing here keeps a missing runtime from
  # surfacing only after an Issue has already been merged.
  if ! command -v node >/dev/null 2>&1; then
    refuse "node is not on PATH, so a Session's statistics could not be read" \
      "install the Node runtime that pi itself runs on"
  fi

  # Both waits are counted in seconds, and the CI wait is added up by the Loop
  # itself; the re-run bound is a count. A non-numeric override for any of them
  # would otherwise surface mid-Run.
  if [[ ! "$LOOP_SESSION_TIMEOUT" =~ ^[1-9][0-9]*$ ]]; then
    refuse "LOOP_SESSION_TIMEOUT is not a whole number of seconds: '$LOOP_SESSION_TIMEOUT'" \
      "set it to a positive number of seconds, or unset it for the default of 7200"
  fi

  if [[ ! "$LOOP_CI_TIMEOUT" =~ ^[1-9][0-9]*$ ]]; then
    refuse "LOOP_CI_TIMEOUT is not a whole number of seconds: '$LOOP_CI_TIMEOUT'" \
      "set it to a positive number of seconds, or unset it for the default of 1800"
  fi

  if [[ ! "$LOOP_CI_RERUNS" =~ ^[0-9]+$ ]]; then
    refuse "LOOP_CI_RERUNS is not a whole number: '$LOOP_CI_RERUNS'" \
      "set it to a whole number of re-runs (0 fails fast), or unset it for the default of 1"
  fi

  read -r -a skills <<<"$LOOP_REQUIRED_SKILLS"
  for skill in "${skills[@]}"; do
    found=0
    for root in "$home/.agents/skills" "$home/.pi/skills" "$TARGET_REPO/.pi/skills"; do
      if [[ -f "$root/$skill/SKILL.md" ]]; then
        found=1
        break
      fi
    done
    (( found )) || missing+=("$skill")
  done
  if (( ${#missing[@]} )); then
    refuse "required pi skill(s) are missing: ${missing[*]}" \
      "install them under $home/.agents/skills (or $home/.pi/skills), or set LOOP_REQUIRED_SKILLS to the skills you have"
  fi
}

# The first few changed paths of a porcelain listing, for a line a person reads.
# Three is enough to recognise the leftovers by; the commands the dirty-tree
# refusal prints act on the whole tree rather than on these, so a fourth path is
# not hidden behind them.
first_paths() {
  printf '%s\n' "$1" | awk 'NR <= 3 { sub(/^..[[:space:]]*/, ""); printf "%s%s", (NR > 1 ? ", " : ""), $0 }'
}

# One line describing what is uncommitted, in the words both callers use:
# Preflight, which refuses a Run that starts dirty, and the success assertion,
# which requires the Session to have left the tree clean.
dirty_summary() {
  printf '%s changed path(s): %s' \
    "$(printf '%s\n' "$1" | wc -l | tr -d ' ')" "$(first_paths "$1")"
}

# A Run starts from the base branch's committed state. If a previous abort left
# a dirty tree or a working branch behind, these checks stop the next Run from
# compounding it.
preflight_repository() {
  local dirty branch interrupted

  # Read from the repository root, not from wherever the Loop was invoked: the
  # Run starts from the base branch's committed state and commits the Archive
  # into the tree, so a leftover path anywhere in it is the Run's business - and
  # the keep and discard commands the refusal prints then name the same tree this
  # read did.
  dirty="$(git -C "$TARGET_REPO" status --porcelain)"
  if [[ -n "$dirty" ]]; then
    if ((${#RESUMED_ISSUES[@]})); then
      # The leftovers may be an interrupted attempt's, so the refusal names the
      # Issue and the commands that keep or discard them - and both act on the
      # whole tree, because the Loop knows which paths are uncommitted but not
      # which of them the interrupted attempt touched. The uncommitted paths are
      # work nobody has reviewed yet, so neither committing them nor throwing
      # them away is the Loop's judgement to make.
      interrupted="$(issue_list "${RESUMED_ISSUES[@]}")"
      refuse "the working tree is dirty ($(dirty_summary "$dirty")), and the interrupted Issue(s) $interrupted may have left these paths behind" \
        "inspect them and then keep or discard them by hand - git -C '$TARGET_REPO' status; keep: git -C '$TARGET_REPO' stash push -u -m 'loop leftovers'; discard: git -C '$TARGET_REPO' restore --source=HEAD --worktree --staged -- . && git -C '$TARGET_REPO' clean -fd"
    else
      refuse "the working tree is dirty ($(dirty_summary "$dirty"))" \
        "commit or stash the changes, so the Run starts from $LOOP_BASE_BRANCH's committed state"
    fi
  fi

  branch="$(git symbolic-ref --short -q HEAD || true)"
  if [[ -z "$branch" ]]; then
    refuse "HEAD is detached, not on a branch" \
      "check out the base branch first: git checkout $LOOP_BASE_BRANCH"
  elif [[ "$branch" != "$LOOP_BASE_BRANCH" ]]; then
    refuse "the current branch is '$branch', not the base branch '$LOOP_BASE_BRANCH'" \
      "switch to the base branch first: git checkout $LOOP_BASE_BRANCH"
  fi

  if ! git show-ref --verify --quiet "refs/heads/$LOOP_BASE_BRANCH"; then
    refuse "the base branch '$LOOP_BASE_BRANCH' does not exist in this repo" \
      "create it, or point the Loop at the branch you mean: LOOP_BASE_BRANCH=<branch> $USAGE"
  fi

  # The Archive is committed after the merge: the transcript into the archive
  # area, the statistics entry into the documentation area. If version control
  # ignores either, that commit could never be made, and the Run would only
  # discover it once the Issue had already been merged. The probe uses the
  # Archive's real naming convention, since an ignore rule can target those
  # files without covering the whole directory.
  local archive_probe
  archive_probe="$(archive_name_for 0 "session archive" "1970-01-01T00-00-00Z")"
  if git -C "$TARGET_REPO" check-ignore -- "$ARCHIVE_DIR/$archive_probe" "$ARCHIVE_DIR" >/dev/null 2>&1; then
    refuse "the archive area '$ARCHIVE_DIR' is ignored by version control" \
      "unignore '$ARCHIVE_DIR' in the Target repo, so the Loop can commit each Session's transcript"
  fi
  if git -C "$TARGET_REPO" check-ignore -- "$SESSION_INFO_FILE" "$DOCS_DIR" >/dev/null 2>&1; then
    refuse "the documentation area '$DOCS_DIR' is ignored by version control" \
      "unignore '$DOCS_DIR' in the Target repo, so the Loop can commit each Session's statistics entry"
  fi
}

# The Blocking numbers an Issue body carries: a 'Blocked by:' line anywhere, or
# the Issue references in a '## Blocked by' section. Prose inside the section is
# not a Blocker - "None yet, see #7 for context" must not gate anything.
body_blocker_refs() {
  printf '%s\n' "$1" | awk '
    # A level-2 heading "Blocked by" opens a section; the next heading closes it.
    /^[[:space:]]*#+[[:space:]]*[Bb]locked([[:space:]]|-)*by[[:space:]]*:/ { print; section = 1; next }
    /^[[:space:]]*#+[[:space:]]*[Bb]locked([[:space:]]|-)*by[[:space:]]*$/ { section = 1; next }
    # A Blocked-by line anywhere, with or without a list or bold marker.
    /^[[:space:]]*[-*]*[[:space:]]*[Bb]locked([[:space:]]|-)*by[[:space:]]*:/ { print; next }
    /^[[:space:]]*#+[[:space:]]/ { section = 0 }
    # Inside the section only lines that are nothing but Issue references count
    # (with or without a list marker): prose such as "None yet, see #7" is not
    # a Blocker. The explicit "Blocked by: #n" form carries prose safely.
    section && /^[[:space:]]*[-*][[:space:]]*#[0-9]+([[:space:]]*[, ]+[[:space:]]*#[0-9]+)*[[:space:]]*$/ { print }
    section && /^[[:space:]]*#[0-9]+([[:space:]]*[, ]+[[:space:]]*#[0-9]+)*[[:space:]]*$/ { print }
  ' | grep -oE '#[0-9]+' | tr -d '#' | sort -n -u
}

# Native issue dependencies first, because they are the canonical edge and the
# only one GitHub's own UI shows. A repo that has never used them has no native
# edges, and then - and only then - the 'Blocked by:' line in the Issue body is
# the fallback. Only open Blockers gate. Prints the open Blocker numbers, one per
# line; a non-zero return means the Blocking could not be read at all, which must
# never be mistaken for "not Blocked".
open_blockers_for() {
  local number="$1" body="$2" native ref blocker state
  local native_open=() parsed

  if native="$(gh api "repos/{owner}/{repo}/issues/$number/dependencies/blocked_by" \
                 --jq '.[] | "\(.number)\t\(.state)"' 2>&1)"; then
    if [[ -n "$native" ]]; then
      while IFS=$'\t' read -r blocker state; do
        [[ "$blocker" =~ ^[0-9]+$ ]] || continue
        parsed=1
        if [[ "$state" == "open" ]]; then
          native_open+=("$blocker")
        fi
      done <<<"$native"
      if (( parsed )); then
        if ((${#native_open[@]})); then
          printf '%s\n' "${native_open[@]}"
        fi
        return 0
      fi
      # Output that is not native edge data (a warning on stderr, say) is not an
      # answer: fall through to the Issue body rather than read it as unblocked.
    fi
  elif [[ "$native" == *"HTTP 404"* || "$native" == *"Not Found"* ]]; then
    note "note: native dependencies are unavailable for #$number - reading its 'Blocked by' line instead"
  else
    note "error: could not read #$number's native dependencies: $native"
    return 1
  fi

  while read -r ref; do
    [[ -n "$ref" ]] || continue
    if state="$(gh issue view "$ref" --json state --jq .state 2>&1)"; then
      state="${state##*$'\n'}"
      if [[ "$state" == "OPEN" ]]; then
        printf '%s\n' "$ref"
      fi
    elif [[ "$state" == *"Could not resolve"* || "$state" == *"HTTP 404"* || "$state" == *"Not Found"* ]]; then
      note "note: Issue #$number names Blocker #$ref, which does not exist - ignoring it"
    else
      note "error: could not read the state of #$ref: $state"
      return 1
    fi
  done < <(body_blocker_refs "$body")
  return 0
}

# The branch check catches a previous attempt at the same Issue. The branch may
# have been pushed but never given a pull request, or never pushed at all.
branch_exists_locally() {
  git show-ref --verify --quiet "refs/heads/$1"
}

# Whether a branch is on origin: 'yes', 'no', or 'unknown' when origin could not
# be asked. The three answers are kept apart because a remote that cannot be read
# must never be mistaken for a branch that is gone - that is the difference
# between telling a developer to start an Issue over and telling them to fix their
# remote.
origin_branch_state() {
  local branch="$1" remote_head
  if git show-ref --verify --quiet "refs/remotes/origin/$branch"; then
    printf 'yes'
    return 0
  fi
  if ! remote_head="$(git ls-remote --heads origin "$branch" 2>/dev/null)"; then
    printf 'unknown'
    return 0
  fi
  if [[ -n "$remote_head" ]]; then
    printf 'yes'
  else
    printf 'no'
  fi
}

# The open pull request on a branch, if there is one. A pull request is looked
# for before it is opened, because a creation whose reply was lost - a killed
# Run, a network fault, a proxy - leaves a pull request that exists on the forge
# and nowhere else, and a re-run must find it rather than open a second one.
find_open_pr_for_branch() {
  local branch="$1" url
  url="$(gh pr list --state open --head "$branch" --limit 1 --json url --jq '.[0].url // ""' 2>/dev/null)" || return 1
  [[ -n "$url" ]] || return 1
  printf '%s' "$url"
}

# An open pull request for the Issue is matched by the Loop's own naming, plus
# any branch that carries the Issue number, so a half-finished attempt is caught
# even if the Issue's title - and therefore the slug - has since changed.
open_pr_for() {
  local number="$1" branch="$2" open_prs="$3" num ref url
  while IFS=$'\t' read -r num ref url; do
    [[ -n "$num" ]] || continue
    if [[ "$ref" == "$branch" || "$ref" == "issue-$number" || "$ref" == "issue-$number-"* || "$ref" == *"/issue-$number-"* ]]; then
      printf '#%s %s' "$num" "$url"
      return 0
    fi
  done <<<"$open_prs"
  return 1
}

in_batch() {
  local candidate="$1" number
  for number in "${OPEN_LISTED[@]}"; do
    [[ "$number" == "$candidate" ]] && return 0
  done
  return 1
}

# Issue numbers as "#5, #6", for the one line that reports the batch's order.
issue_list() {
  local number text=""
  for number in "$@"; do
    text+="#$number, "
  done
  printf '%s' "${text%, }"
}

# Each range the command line named with the numbers it stands for, so the plan
# prints what a range asked for rather than only the Batch it produced.
range_summary() {
  local range text="" numbers
  for range in "${RANGES[@]}"; do
    read -r -a numbers <<<"${RANGE_EXPANSION[$range]}"
    text+="$range -> $(issue_list "${numbers[@]}"); "
  done
  printf '%s' "${text%; }"
}

# The numbers only a range named that no Issue answered. The plan names them so
# that a Batch one shorter than the range that asked for it is a fact the
# developer reads there, not one to work out from a missing line.
skipped_range_summary() {
  local number text=""
  for number in "${SKIPPED_RANGE_NUMBERS[@]}"; do
    text+="#$number (from the range ${FROM_RANGE[$number]}), "
  done
  printf '%s' "${text%, }"
}

# Whatever an ordering pass could not place, and what each is waiting for. These
# are exactly the Issues caught in a cycle, or queued behind one, and each one's
# Blockers are the next thing to look at.
unorderable_summary() {
  local number blocker text=""
  for number in "$@"; do
    text+="#$number (Blocked by"
    for blocker in ${BLOCKERS[$number]:-}; do
      text+=" #$blocker"
    done
    text+="); "
  done
  printf '%s' "${text%; }"
}

# Ordering is the Loop's problem, not the developer's: the batch is worked in the
# order given, except where that would work an Issue before a Blocker of it that
# is also being worked - then the Blocker runs first. Each pass takes every Issue
# whose Blockers have all been placed, in the order given, so an Issue runs in
# the first pass its Blockers allow - it is never held back for anything but a
# Blocker of its own - and among the Issues that could run next, the one given
# earliest goes first.
#
# The edges are the open Blockers inside the batch; an open Blocker outside it
# was refused above, so it is not an ordering problem. This runs only once every
# refusal has been reported, so the batch being ordered is exactly the batch that
# will be worked: every edge target is an Issue in WILL_RUN.
order_batch() {
  local number blocker placed progressed
  local -a given=("${WILL_RUN[@]}") pending=("${WILL_RUN[@]}") ordered=() waiting=()
  declare -A placed_set=()

  log "Ordering: Reordered so every Blocker runs before the Issue it blocks"

  while ((${#pending[@]})); do
    waiting=()
    progressed=0
    for number in "${pending[@]}"; do
      placed=1
      for blocker in ${BLOCKERS[$number]:-}; do
        if [[ -z "${placed_set[$blocker]:-}" ]]; then
          placed=0
          break
        fi
      done
      if (( placed )); then
        ordered+=("$number")
        placed_set[$number]=1
        progressed=1
      else
        waiting+=("$number")
      fi
    done
    pending=("${waiting[@]}")
    # A whole pass that placed nothing means every Issue left is waiting on
    # another of them: no order can work the batch, so it is refused rather than
    # worked in an order that breaks a Blocker.
    if (( progressed == 0 )); then
      refuse "the batch cannot be ordered: the Blockers of the listed Issues form a cycle - $(unorderable_summary "${waiting[@]}")" \
        "break the cycle by hand: close one of them, or remove the 'Blocked by' line or dependency edge that puts it there"
      return
    fi
  done

  WILL_RUN=("${ordered[@]}")
  if [[ "${given[*]}" != "${ordered[*]}" ]]; then
    REORDERED=1
    
    log "  Given issues:    $(issue_list "${given[@]}")"
    log "  Ordered issues:  $(issue_list "${ordered[@]}")"
  fi
  
}

# gh's own answer for a number no Issue answers, told apart from a read that
# failed for another reason. A Range must be able to skip a number no Issue
# answers, because a milestone's numbering has gaps - but a network fault, a
# token without access and a rate limit all fail the same call, and skipping one
# of those would drop an Issue the developer asked for and still report success.
# Only the answer that names the Issue counts. A generic 404 or "Not Found" is
# what an unreadable answer looks like too - a proxy's error page, a token that
# bought no access - so it is left to the refusal, as open_blockers_for does for
# the Blocker it reads through the REST API.
not_found_answer() {
  case "$1" in
    *"Could not resolve to an issue"*) return 0 ;;
  esac
  return 1
}

# The Resume decision for one open Issue whose record says the previous attempt
# was interrupted. The record proposes a Resume point and git and the forge
# confirm it: every disagreement refuses the Run, naming what the record claims,
# what the repository and the forge actually show, and the commands that
# reconcile them by hand. A Resume that agrees is accepted here, with the point
# it continues from left in RESUME_POINT for the plan and the Issue cycle to
# read. Non-zero means the Issue was refused, and the caller skips it rather than
# working it - Preflight reports every refusal it collected once it is done.
preflight_resume() {
  local number="$1" branch="$2" open_prs="$3"
  local base_branch recorded_base pr_state pr_state_name pr_merged_at

  RESUME_POINT[$number]="$(resume_point_for "$number" || true)"
  if [[ -z "${RESUME_POINT[$number]}" ]]; then
    refuse "Issue #$number's resume record names the unrecognised Resume point '${RESUME_STAGE[$number]}' - $(resume_claim_line "$number")" \
      "correct its 'stage=' line, or $(start_over_fix "$number")"
    return 1
  fi
  resume_evidence "$number" "$branch" "$open_prs"

  # The foundation the interrupted attempt's work was built on has to still be
  # there: a base commit that is gone - rebased, force-pushed, collected - means
  # the committed work cannot be continued from it. A base branch that has merely
  # moved ahead still contains that commit, so it is a note rather than a
  # refusal. The branch checked is this Run's base branch, not the one the record
  # names: it is the branch the remaining stages measure against and merge into,
  # so a Resume whose foundation is not in it is continuing onto a foundation the
  # work was not built on.
  base_branch="$LOOP_BASE_BRANCH"
  recorded_base="${RESUME_BASE_COMMIT[$number]:-}"
  if [[ -z "$recorded_base" ]]; then
    refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage but names no base commit, so the foundation the interrupted attempt's work was built on cannot be confirmed - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
      "$(start_over_fix "$number")"
    return 1
  fi
  if ! base_commit_reachable "$recorded_base" "$base_branch"; then
    refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage, but the base commit it was built on ('$recorded_base') is no longer reachable from '$base_branch' - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
      "$(start_over_fix "$number")"
    return 1
  fi
  if base_branch_moved_ahead "$recorded_base" "$base_branch"; then
    log "resume: #$number the base branch '$base_branch' has moved ahead of the recorded base commit $recorded_base to $(git rev-parse "$base_branch") - the recorded base commit is still reachable, so the Resume continues"
  fi

  # A pull request the record names is the one the interrupted attempt opened, so
  # a Resume has to continue on it rather than open a second one. One closed
  # without merging is a refusal: abandoning an attempt is the developer's
  # decision, not one the Loop makes for them.
  if [[ -n "${RESUME_PR[$number]:-}" ]]; then
    if ! pr_state="$(pr_state_of "${RESUME_PR[$number]}")"; then
      refuse "Issue #$number's resume record names the pull request ${RESUME_PR[$number]}, but GitHub could not be asked its state: ${pr_state:-the read failed} - $(resume_claim_line "$number")" \
        "check your network connection and 'gh auth status', then re-run - or $(start_over_fix "$number")"
      return 1
    fi
    IFS=$'\t' read -r pr_state_name pr_merged_at <<<"$pr_state"
    if [[ "$pr_state_name" == "CLOSED" && -z "$pr_merged_at" ]]; then
      refuse "Issue #$number's resume record names the pull request ${RESUME_PR[$number]}, which was closed without merging - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
        "reopen it if the attempt should continue (gh pr reopen ${RESUME_PR[$number]}), or $(start_over_fix "$number")"
      return 1
    fi
    if [[ "$pr_state_name" == "MERGED" ]]; then
      log "resume: #$number gh shows the pull request ${RESUME_PR[$number]} is merged"
    fi
  fi

  # The branch the Resume continues on has to be here: up to the pull request the
  # interrupted attempt's branch is the work, and from the merge on it has been
  # deleted and the Resume does not expect it. The one point that does not expect
  # it is 'branch' itself, whose stage creates the branch - a Run killed before
  # the branch was made leaves a record naming a branch that is not there yet.
  if [[ "${RESUME_POINT[$number]}" != "branch" ]] && resume_needs_branch "${RESUME_POINT[$number]}" \
     && ! branch_exists_locally "$branch"; then
    case "$(origin_branch_state "$branch")" in
      yes)
        refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage on branch '$branch', which is not in this repo, though it is still on origin - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
          "restore it and re-run: git fetch origin $branch && git branch --track $branch origin/$branch" ;;
      no)
        refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage on branch '$branch', which has been deleted - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
          "$(start_over_fix "$number")" ;;
      *)
        refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage on branch '$branch', which is not in this repo, and origin could not be asked whether it is still there - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
          "check your network connection and 'git remote -v', then re-run - or $(start_over_fix "$number")" ;;
    esac
    return 1
  fi
  if resume_needs_commits "${RESUME_POINT[$number]}" && ! branch_is_ahead "$branch"; then
    refuse "Issue #$number's resume record continues from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage, but git sees no commit on '$branch' ahead of $LOOP_BASE_BRANCH - $(resume_claim_line "$number"); $(resume_observed_line "$number" "$branch" "$open_prs")" \
      "restore the branch's commits, or $(start_over_fix "$number")"
    return 1
  fi

  log "resume: #$number will continue from the '$(resume_point_label "${RESUME_POINT[$number]}")' stage"
  return 0
}

# Issues already closed are skipped, not refused, so re-running a batch is safe
# and idempotent. Everything else about a listed Issue is a refusal, because a
# Run must never silently mix with a half-finished one - and every such problem
# is reported, not just the first.
preflight_issues() {
  local open_prs number view state title url body branch blocker blockers_out pr
  local read_error point origin_state
  local blockers=() unlisted=() blist

  log "Preflight: Checking preflight issues"

  if ! gh repo view --json nameWithOwner --jq .nameWithOwner >/dev/null 2>&1; then
    refuse "cannot tell which GitHub repository this working tree belongs to" \
      "make sure 'origin' is a github.com remote and that gh is authenticated for it"
    return
  fi

  if ! open_prs="$(gh pr list --state open --limit 1000 --json number,headRefName,url \
                     --jq '.[] | "\(.number)\t\(.headRefName)\t\(.url)"' 2>/dev/null)"; then
    refuse "could not ask GitHub for this repository's open pull requests" \
      "check your network connection and 'gh auth status'"
    return
  fi

  for number in "${INPUT_ISSUES[@]}"; do
    if ! view="$(gh issue view "$number" --json number,title,state,url,body \
                   --jq '"\(.state)\t\(.title)\t\(.url)\n\(.body)"' 2>/dev/null)"; then
      # A failed read means one of two very different things, and the plan must
      # not confuse them: no Issue answers this number - a gap in a milestone's
      # numbering - or the read itself failed. The second read asks gh for its
      # stderr, which is the only place it says which one it was; an answer this
      # time means the first read failed for a reason that came and went.
      read_error="$(gh issue view "$number" --json number 2>&1 >/dev/null || true)"
      read_error="${read_error##*$'\n'}"
      if ! not_found_answer "$read_error"; then
        refuse "could not read Issue #$number: ${read_error:-the read failed once and answered the next time}" \
          "check your network connection and 'gh auth status', then run the Loop again"
        continue
      fi
      # A number only a range named is a gap in a milestone's numbering rather
      # than a typo: noted and skipped, and the Run carries on. A number an
      # argument gave explicitly is still refused, because that protection is
      # what stops a typo working a different Issue.
      if [[ -n "${FROM_RANGE[$number]:-}" ]]; then
        log "skipping #$number (no such Issue): named only by the range ${FROM_RANGE[$number]}"
        SKIPPED_RANGE_NUMBERS+=("$number")
        continue
      fi
      refuse "Issue #$number does not exist, or is not visible to gh" \
        "check the number with 'gh issue view $number --json number,title'"
      continue
    fi
    {
      IFS=$'\t' read -r state title url
      body="$(cat)"
    } <<<"$view"

    if [[ "$state" == "CLOSED" ]]; then
      # A closed Issue is normally skipped, and stays skipped: re-running a
      # finished batch must change nothing. The one exception is the failure the
      # Loop's own promise cannot survive - a Run that died after the merge but
      # before the Archive leaves an Issue that is merged and closed with no
      # Archive, and a closed Issue is skipped by every later Run. A record that
      # got at least as far as verify accounts for that merge, so what is left is
      # finished here without a branch, a pull request or a Session.
      if (( ${RESUME_INTERRUPTED[$number]:-0} )); then
        point="$(resume_point_for "$number" || true)"
        if resume_finishes_closed_issue "$point"; then
          if closed_issue_has_nothing_left "$number" "$point"; then
            # Nothing left to finish: the Session is already Archived, so the
            # record is cleared rather than worked and the Issue is skipped, so
            # an old record cannot resurrect finished work.
            clear_resume_record "$number" || continue
            log "skipping #$number (already closed, and its Session is already archived): $title"
            continue
          fi
          TITLES[$number]="$title"
          BODIES[$number]="$body"
          BRANCHES[$number]="${RESUME_BRANCH[$number]}"
          RESUME_POINT[$number]="$point"
          FINISHING_ISSUES[$number]=1
          log "finishing #$number (closed, merged): continuing from the '$(resume_point_label "$point")' stage"
          WILL_RUN+=("$number")
          continue
        fi
      fi
      log "skipping #$number (already closed): $title"
      if [[ -n "${RESUME_STAGE[$number]:-}" && "${RESUME_STAGE[$number]}" != "done" ]]; then
        log "note: #$number still has a resume record (stage ${RESUME_STAGE[$number]}/${RESUME_STATE[$number]}) - a closed Issue is skipped as before"
      fi
      continue
    fi

    OPEN_LISTED+=("$number")
    TITLES[$number]="$title"
    BODIES[$number]="$body"
    branch="$(branch_name_for "$number" "$title")"

    # A record whose cycle is finished is no record again: a finished cycle
    # leaves its record behind, but an Issue that is open again is a fresh cycle,
    # and this attempt overwrites the record when it starts. The cycle's own
    # `stage=done` says the cycle finished, and so does a record whose last stage
    # was confirmed - a Run killed between confirming the Archive and marking the
    # cycle done leaves that, and a Resume from there would perform no stage at
    # all and report success without doing anything. Forgetting every field, not
    # just the Resume point, is what keeps the finished cycle's Session file and
    # pull request out of this cycle's record.
    if resume_cycle_finished "$number"; then
      log "note: #$number was run to completion before and its Issue is open again - starting a fresh cycle"
      forget_resume_record "$number"
    fi

    # An interrupted record proposes the branch to continue on, and git has to
    # confirm it. The branch-exists and open-pull-request refusals below are for
    # a half-finished attempt that no record accounts for, so a Resume yields
    # them - and only when it is the record that names the branch it continues
    # on. Every other refusal stands: a Blocked Issue, an ordering cycle and a
    # dirty working tree refuse a resumed Issue as much as a fresh one.
    if (( ${RESUME_INTERRUPTED[$number]:-0} )); then
      branch="${RESUME_BRANCH[$number]}"
      if ! preflight_resume "$number" "$branch" "$open_prs"; then
        continue
      fi
      WILL_RUN+=("$number")
      BRANCHES[$number]="$branch"
      continue
    fi

    # No record, but debris the record would have explained: the Run refuses,
    # naming the record's absence, what git and gh show, and the commands that
    # reconcile them - and naming a changed log area override when that is why
    # the record cannot be found.
    if branch_exists_locally "$branch"; then
      no_record_refusal "$number" "$branch" "$open_prs" \
        "its branch '$branch' is already in this repo" \
        "inspect the leftover work and then keep or discard it: git log $branch; git branch -D $branch"
      continue
    fi

    if pr="$(open_pr_for "$number" "$branch" "$open_prs")"; then
      no_record_refusal "$number" "$branch" "$open_prs" \
        "it already has an open pull request ($pr)" \
        "merge or close that pull request before re-running the Loop: gh pr close ${pr##* }"
      continue
    fi

    # A branch on origin is the same debris as a local one, and an origin that
    # cannot be asked is refused rather than read as "no branch there": the two
    # answers mean different things, and only one of them lets a fresh cycle
    # start over an interrupted attempt's branch. This is the last of the three
    # checks because it is the only one that has to reach the network, and the
    # answers already in hand are the more specific ones to report.
    origin_state="$(origin_branch_state "$branch")"
    if [[ "$origin_state" == "unknown" ]]; then
      refuse "Issue #$number has no resume record, and origin could not be asked whether the branch '$branch' is already there - $(resume_observed_line "$number" "$branch" "$open_prs" "$origin_state")" \
        "check your network connection and 'git remote -v', then re-run"
      continue
    fi
    if [[ "$origin_state" == "yes" ]]; then
      no_record_refusal "$number" "$branch" "$open_prs" \
        "its branch '$branch' is already on origin" \
        "inspect the leftover work and then keep or discard it: git log origin/$branch; git push origin --delete $branch"
      continue
    fi

    WILL_RUN+=("$number")
    BRANCHES[$number]="$branch"
  done

  # A Blocked Issue is never worked before its Blocker. Each open Blocker falls
  # into one of two cases: it is not in the batch, and the Run is refused naming
  # it, so the developer fixes the command line rather than the code; or it is in
  # the batch, which makes it an ordering edge for order_batch below. Every such
  # problem is reported, not just the first.
  for number in "${OPEN_LISTED[@]}"; do
    blockers=()
    unlisted=()
    if ! blockers_out="$(open_blockers_for "$number" "${BODIES[$number]}")"; then
      refuse "could not read Issue #$number's Blockers from GitHub" \
        "check your network connection and 'gh auth status', then re-run"
      continue
    fi
    while read -r blocker; do
      if [[ -n "$blocker" ]]; then
        blockers+=("$blocker")
      fi
    done <<<"$blockers_out"
    for blocker in "${blockers[@]}"; do
      if in_batch "$blocker"; then
        BLOCKERS[$number]+="$blocker "
      else
        unlisted+=("$blocker")
      fi
    done
    if ((${#unlisted[@]})); then
      blist="$(issue_list "${unlisted[@]}")"
      refuse "Issue #$number \"${TITLES[$number]}\" is Blocked by open Issue(s) not listed: $blist" \
        "add $blist to the batch - it must be closed before this Issue is worked - or wait for it to close"
    fi
  done

  # Ordering is the last Preflight check and the only one that changes the Run's
  # plan rather than refusing it: the batch is worked only once every refusal is
  # reported, so a refused Run is never reordered and the edges above are the
  # ones that matter.
  if ((${#REFUSAL_WHY[@]})); then
    return
  fi
  order_batch
}

# ---------------------------------------------------------------------------
# The Issue cycle: branch -> Session -> pull request
# ---------------------------------------------------------------------------

# The commits already on the branch, as the prompt lines a continued or
# handed-over Session reads. What the interrupted attempt already committed is
# the difference between carrying the work on and doing it again, so it is
# listed rather than described - and a branch that carries nothing says so,
# rather than leaving a blank the agent has to interpret. Like the change
# report, a line that is not a commit - a warning git folded in from standard
# error - is skipped rather than published as one.
commits_on_branch() {
  local branch="$1" commits sha subject count=0
  if ! commits="$(git log --pretty=tformat:'%h%x09%s' "$LOOP_BASE_BRANCH..$branch" 2>&1)"; then
    note "error: could not read $branch's commits for the Session prompt: $commits"
    printf '  (the commits on the branch could not be read)\n'
    return 0
  fi
  while IFS=$'\t' read -r sha subject; do
    [[ "$sha" =~ ^[0-9a-f]{4,}$ ]] || continue
    printf '  - %s %s\n' "$sha" "$subject"
    count=$(( count + 1 ))
  done <<<"$commits"
  if (( count == 0 )); then
    printf '  (none yet - the interrupted attempt committed nothing)\n'
  fi
}

# How every Session prompt ends: commit to the branch and leave the tree clean,
# then leave the git and forge flow to the Loop. Written once and shared by the
# fresh, continued and handed-over prompts, so the standing rule the agent works
# under cannot drift between them.
session_closing() {
  local branch="$1"
  cat <<CLOSING

Commit your work to the current branch ($branch) with a clear commit message,
and leave the working tree clean: everything you changed must be committed.

Do not push, do not comment on the Issue, do not open a pull request, and do
not merge anything. The Loop that invoked you owns the git and GitHub flow.
CLOSING
}

# The implementation discipline every Session prompt carries: the agent's own
# discipline rather than "make it work" flattened, with the agreement named - the
# Issue and the repository's own instructions - because a headless Run has nobody
# to ask. Shared by the fresh, continued and handed-over prompts for the same
# reason the closing is: a change here has to reach every Session the Loop starts.
session_discipline() {
  cat <<DISCIPLINE
Understand the intent before you change anything, and work test-first at the
seams already agreed for this work, where the Issue and the repository's own
instructions are the agreement, since a headless Run has nobody to ask. Run the
full test suite once at the end, and review your own diff before you finish. Use
the skills this Run expects: $LOOP_REQUIRED_SKILLS.
DISCIPLINE
}

# The prompt preserves the agent's own implementation discipline rather than
# flattening it into "make it work": read the Issue and its comments, work
# test-first at the seams already agreed for the work, run the full suite at the
# end, review the diff - and leave the git and forge flow to the Loop, which
# owns it. This is the prompt for a fresh cycle: an Issue no previous Session
# was working.
#
# Every Session prompt names the same read command, and it asks for --json for the
# reason every read the Loop makes itself does: a bare 'gh issue view' asks GitHub
# for the Issue's classic Projects alongside the Issue, and GitHub has retired
# that field, so the read fails and the agent never sees the Issue it was told to
# start from.
session_prompt() {
  local number="$1" title="$2" branch="$3"
  cat <<PROMPT
You are working one GitHub Issue headlessly: #$number "$title".

Start by reading the Issue and its comments:
    gh issue view $number --comments --json title,body,comments

Then implement what the Issue asks for in this repository, following your own
implementation discipline rather than flattening it into "make it work".
PROMPT
  session_discipline
  session_closing "$branch"
}

# The prompt a continued Session is given. The conversation itself is already
# loaded - pi is pointed at the Session file the record names - so the prompt's
# job is to say where the continuation starts: the Issue, the branch, the
# commits already on it and the Resume point the previous attempt reached, so the
# agent carries on from what it had worked out instead of starting the Issue
# over. The standing rule is repeated because a continued Session is still a
# headless one, and the Loop still owns the git and forge flow.
continuation_prompt() {
  local number="$1" title="$2" branch="$3" point="$4"
  cat <<PROMPT
This Session continues one GitHub Issue worked headlessly: #$number "$title".

A previous Session on this Issue was interrupted, and this Session continues
that same conversation: what it had already worked out is in your context
above. Carry on from where it left off rather than starting the Issue over, and
do not redo work that is already committed on the branch.

- branch: $branch
- Resume point reached: $(resume_point_label "$point")
- commits already on the branch:
$(commits_on_branch "$branch")

Re-read the Issue and its comments if you need them:
    gh issue view $number --comments --json title,body,comments

Carry on with your own implementation discipline rather than flattening it into
"make it work".
PROMPT
  session_discipline
  session_closing "$branch"
}

# The prompt a Session is given when the interrupted attempt's transcript is
# gone. The conversation cannot be continued, so this is a fresh Session - but
# the Issue is not untouched, and the handover note says so: it names the branch,
# the transcript that is no longer there and the work already committed, so the
# committed work is not stranded by a missing file and the agent does not read
# an interrupted Issue as an untouched one.
handover_prompt() {
  local number="$1" title="$2" branch="$3" transcript="$4" handover
  if [[ -n "$transcript" ]]; then
    handover="The previous Session's transcript is gone: $transcript"
  else
    handover="The previous Session's transcript was not recorded"
  fi
  cat <<PROMPT
You are working one GitHub Issue headlessly: #$number "$title".

A previous Session on this Issue was interrupted before it finished. $handover
This is therefore a fresh conversation rather than a continuation, but the work
that attempt committed is still on the branch:

- branch: $branch
- commits already on the branch:
$(commits_on_branch "$branch")

Start by reading the Issue and its comments:
    gh issue view $number --comments --json title,body,comments

Then carry the work on rather than starting the Issue over, following your own
implementation discipline rather than flattening it into "make it work".
PROMPT
  session_discipline
  session_closing "$branch"
}

# Which Session a cycle at the session stage starts, as the prompt it is given.
# Three cases, decided from the record rather than from any command's output: the
# file the interrupted attempt's conversation is in is still there, so the
# conversation carries on; the record stopped inside the session stage but there
# is no such file, so a fresh Session carries a handover note naming what the
# attempt left; or the record stopped before the session stage, so no Session has
# run on this Issue yet and a plain fresh prompt is the honest one.
session_start_prompt() {
  local number="$1" title="$2" branch="$3" previous_session="${4:-}" record_stage="${5:-}" point="${6:-}"
  if [[ -n "$(session_to_continue "$previous_session")" ]]; then
    continuation_prompt "$number" "$title" "$branch" "${point:-session}"
  elif [[ "$record_stage" == "session" ]]; then
    handover_prompt "$number" "$title" "$branch" "$previous_session"
  else
    session_prompt "$number" "$title" "$branch"
  fi
}

# One Session, scoped to one Issue: one pi process, headless and
# machine-readable so the Loop gets a real exit status instead of a scraped
# terminal UI, project-local trust so the Target repo's instructions and the
# machine-level skills load without a prompt, and a session directory and
# identifier inside the Run's log area so the Session's files and raw output
# survive the Run.
#
# A Session file to continue is opened by its path, so pi appends to that same
# conversation rather than starting a new one; without one, pi is given a fresh
# session identifier inside this Run's log area. The prompt is the caller's,
# because which of the three it is - fresh, continued or handed over - is the
# Session stage's decision.
run_session() {
  local number="$1" title="$2" branch="$3" continue_file="${4:-}" prompt="${5:-}"
  local -a args=()
  local status=0 match

  SESSION_RAW="$RUN_DIR/issue-$number/session.jsonl"
  if [[ -n "$continue_file" ]]; then
    SESSION_FILE="$continue_file"
    SESSION_ID="$(basename "$continue_file" .jsonl)"
    SESSION_DIR="${continue_file%/*}"
  else
    SESSION_FILE=""
    SESSION_ID="issue-$number-$RUN_ID"
    SESSION_DIR="$RUN_DIR/issue-$number/sessions"
  fi
  if ! mkdir -p "$SESSION_DIR"; then
    abort_run "$number" "$branch" "could not create the Session's log area at '$SESSION_DIR'"
  fi
  # The raw output is always this Run's, in this Run's log area, whatever
  # Session is recorded in it. A continued Session's directory is the
  # interrupted Run's, so creating that one does not create this Run's, and the
  # redirect below would fail before pi was ever started.
  if ! mkdir -p "${SESSION_RAW%/*}"; then
    abort_run "$number" "$branch" "could not create the Session's raw output area at '${SESSION_RAW%/*}'"
  fi

  args=(--mode json --print --approve --session-dir "$SESSION_DIR")
  if [[ -n "$continue_file" ]]; then
    args+=(--session "$continue_file")
  else
    args+=(--session-id "$SESSION_ID")
  fi
  if [[ -n "$LOOP_MODEL" ]]; then
    args+=(--model "$LOOP_MODEL")
  fi
  if [[ -n "$LOOP_THINKING" ]]; then
    args+=(--thinking "$LOOP_THINKING")
  fi

  log "session:  $SESSION_ID"
  if [[ -n "$continue_file" ]]; then
    log "resume:   continuing the Session in $continue_file"
  fi
  log "settings: timeout ${LOOP_SESSION_TIMEOUT}s, model ${LOOP_MODEL:-default}, thinking ${LOOP_THINKING:-default}"
  log "raw:      $SESSION_RAW"

  # The wall clock is bounded here, so a stalled Session costs the timeout and
  # no more than that; a pi that ignores SIGTERM is killed outright.
  set +e
  timeout --kill-after=30 "$LOOP_SESSION_TIMEOUT" \
    pi "${args[@]}" "$prompt" >"$SESSION_RAW" 2>&1
  status=$?
  set -e
  SESSION_STATUS="$status"

  if [[ -n "$continue_file" ]]; then
    # pi appended to the file it was pointed at, so that file is still the one
    # the record names and the Archive is produced from.
    SESSION_FILE="$continue_file"
  else
    # pi names the session file from the identifier inside the session
    # directory, so the file the Archive slice will read is already
    # deterministic here.
    for match in "$SESSION_DIR"/*"$SESSION_ID"*.jsonl; do
      [[ -e "$match" ]] || continue
      SESSION_FILE="$match"
      break
    done
  fi

  log "session ended: exit status $status"
  if [[ -n "$SESSION_FILE" ]]; then
    log "session file: $SESSION_FILE"
  else
    note "note: no Session file named for '$SESSION_ID' in $SESSION_DIR - the raw output is still in $SESSION_RAW"
  fi
}

# A failure aborts the whole Run. The branch and the working tree are left
# exactly as they failed, so the evidence survives for diagnosis; the failure
# and the log path are commented on the Issue; the exit code separates a failed
# Run (1) from a refused one (2). Never returns.
abort_run() {
  local number="$1" branch="$2" reason="$3" comment record_path resume_point

  # The command that Resumes this Issue is the first thing the report offers, and
  # it names the record it left behind: recovery starts from the report rather
  # than from the developer working out what the Run had already done.
  record_path="$(resume_record_path "$number")"
  resume_point="$(resume_point_for "$number" || true)"
  [[ -n "$resume_point" ]] || resume_point="${RESUME_STAGE[$number]:-unknown}"

  log ""
  log "**************************"  
  log "FAILED! #$number: $reason"
  log "**************************"    
  log ""
  log "The Run is aborted. The branch and the working tree are left exactly as"
  log "they failed - nothing is cleaned up, so the evidence survives:"
  log "  branch:        $branch"
  if [[ -n "$ISSUE_PR_URL" ]]; then
    log "  pull request:  $ISSUE_PR_URL"
  fi
  log "  run log:       $RUN_LOG"
  log "  resume record: $record_path"
  log "  session:       ${SESSION_FILE:-not written}"
  log "  raw output:    ${SESSION_RAW:-not written}"
  log ""
  log "recovery:"
  log "  resume this Issue - a re-run carries it on from the resume point the"
  log "  record names, rather than working its cycle again. Preflight needs the"
  log "  base branch checked out and the working tree clean:"
  log "    git checkout $LOOP_BASE_BRANCH"
  log "    ./loop.sh $number"
  log "    # the record's resume point: $(resume_point_label "$resume_point")"
  log "  to start #$number over from scratch instead, delete its resume record:"
  log "    rm '$record_path'"
  log ""
  log "  or inspect and discard the half-finished attempt by hand:"
  log "    cd $TARGET_REPO"
  log "    git status                             # what the Session left behind"
  log "    git log --oneline $LOOP_BASE_BRANCH..$branch"
  if [[ -n "$ISSUE_PR_URL" ]]; then
    log "    gh pr view $ISSUE_PR_URL              # the pull request, and what CI said"
  fi
  log "    git checkout $LOOP_BASE_BRANCH"
  log "    git branch -D $branch                # the local branch"
  log "    git push origin --delete $branch     # if it was pushed"
  if [[ -n "$ISSUE_PR_URL" ]]; then
    log "    gh pr close $ISSUE_PR_URL --delete-branch   # if the attempt is abandoned"
  fi

  comment="$(printf 'The Agentic Pi Loop failed while working this Issue.\n\n- reason: %s\n- branch: `%s`\n- run log: `%s`\n- resume record: `%s`\n- session file: %s\n' \
    "$reason" "$branch" "$RUN_LOG" "$record_path" "${SESSION_FILE:-not written}")"
  if [[ -n "$ISSUE_PR_URL" ]]; then
    comment+="$(printf -- '- pull request: %s\n' "$ISSUE_PR_URL")"
  fi
  comment+="$(printf '\nThe branch and the working tree were left exactly as they failed, so the evidence survives for diagnosis.\n')"
  comment+="$(printf '\n**Resume this Issue** by checking the base branch out and re-running the same command line:\n\n```\ngit checkout %s\n./loop.sh %s\n```\n\nThe re-run continues from the resume point the record names (`%s`) rather than starting the cycle again. To start over from scratch instead, delete the record:\n\n```\nrm %s\n```\n' \
    "$LOOP_BASE_BRANCH" "$number" "$(resume_point_label "$resume_point")" "$record_path")"
  gh issue comment "$number" --body "$comment" >/dev/null 2>&1 \
    || note "note: could not comment the failure on #$number - the Run log has it"

  exit "$EXIT_FAILED"
}

# Every failure the Loop anticipates goes through abort_run, which names the
# Issue, the branch and the recovery. This is what carries the failures it did
# not anticipate there too, instead of letting set -e end the Run on its own
# terms. Two options make that work: an ERR trap, which is the event set -e
# itself reacts to, and -E (errtrace), without which the trap would not be
# inherited by the functions the Run's work happens in.
#
# The trap is armed for every failure and the handler decides, because the two
# things it needs are only readable at the moment of the failure: the failing
# command's status before any test of the handler's own replaces it, and the
# options in force. -o errexit reads as off from inside a trap handler - bash
# turns errexit off while it runs one - so the test for it is made against the
# options as they were, and not against the option as it reads.
arm_failure_report() {
  set -E
  trap 'unexpected_failure "$?" "$-"' ERR
}

# The failure no check anticipated - a command that is not there, a line with a
# typo in it. It is reported like every other one, because the alternative is
# what a Run that died on one used to leave: an exit status the header does not
# document, no framing around the shell's own message, and a developer reading
# the log's last line to work out what the Run had already changed.
#
# Quiet where set -e would not be ending the Run, which is the only failure
# this reports:
#
#   - errexit is off, which is how the Loop reads a Session's own exit status.
#     assert_session_succeeded interprets that non-zero and names it better
#     than this could; a Run failure it is not.
#   - the failure is in a subshell. set -e has decided nothing there, the
#     failure may be one the caller means to handle - change_report returning
#     non-zero is read by its caller - and a report printed into a command
#     substitution would become the value the substitution was building.
#   - a report is already being written. Nothing is gained by reporting the
#     reporting, and abort_run's exit status is the one the Run should end on.
unexpected_failure() {
  local status="$1" options="$2"
  local line="${BASH_LINENO[0]}" where="${FUNCNAME[1]:-main}"
  local command="${BASH_COMMAND:-}" reason

  if [[ "$options" != *e* ]]; then
    return 0
  fi
  if (( BASH_SUBSHELL > 0 )); then
    return 0
  fi
  if (( FAILURE_REPORTED )); then
    exit "$EXIT_FAILED"
  fi
  FAILURE_REPORTED=1

  reason="an unexpected failure ended the Run: exit $status at $0:$line"
  reason+=" (in $where), running '$(printf '%.80s' "$command")'"
  if [[ -n "$CYCLE_BRANCH" ]]; then
    abort_run "$CYCLE_ISSUE" "$CYCLE_BRANCH" "$reason"
  fi

  # Before the first cycle, or between two of them: either way this failure has
  # no branch and no pull request of its own to name.
  log ""
  log "**************************"
  log "FAILED! $reason"
  log "**************************"
  log ""
  log "No Issue cycle was in flight, so this failure leaves no branch and no"
  log "pull request of its own behind it: whatever the Run had already"
  log "finished stays as it was finished."
  if [[ -n "$RUN_LOG" ]]; then
    log "  run log:     $RUN_LOG"
  fi
  exit "$EXIT_FAILED"
}

# The Archive is produced from the Session's own file, so a Session that wrote
# no such file cannot be Archived at all. Checked before the merge so the
# failure does not arrive after an Issue that cannot be archived was merged.
require_session_file() {
  local number="$1" branch="$2"
  if [[ -z "$SESSION_FILE" || ! -f "$SESSION_FILE" ]]; then
    abort_run "$number" "$branch" \
      "the Session wrote no session file, so its reasoning could not be Archived"
  fi
}

# Success is asserted from observable repository state only - a zero exit, at
# least one commit on the branch ahead of the base branch, a clean working tree
# - never from the agent's own account of what it did. A Session that claims
# success and produced nothing therefore fails.
assert_session_succeeded() {
  local number="$1" branch="$2" status="$3" ahead dirty

  # timeout(1) reports 124 when it terminated the Session, and 137 when the
  # Session had to be SIGKILLed after that. 137 can also mean an external or
  # out-of-memory kill, so it is reported as a kill rather than guessed at.
  case "$status" in
    124) abort_run "$number" "$branch" \
           "the Session exceeded its ${LOOP_SESSION_TIMEOUT}s timeout and was terminated" ;;
    137) abort_run "$number" "$branch" \
           "the Session was killed ${LOOP_SESSION_TIMEOUT}s into its timeout, or by something external" ;;
    0) ;;
    *) abort_run "$number" "$branch" "the Session failed with exit status $status" ;;
  esac

  if ! dirty="$(git status --porcelain)"; then
    abort_run "$number" "$branch" "could not read the working tree state after the Session"
  fi
  if [[ -n "$dirty" ]]; then
    abort_run "$number" "$branch" "the Session left the working tree dirty ($(dirty_summary "$dirty"))"
  fi

  # Counted against the branch rather than HEAD: the branch is what gets pushed
  # and reviewed, so a Session that committed there has produced work even if it
  # left HEAD somewhere else.
  if ! ahead="$(git rev-list --count "$LOOP_BASE_BRANCH..$branch")"; then
    abort_run "$number" "$branch" "could not count the commits on $branch"
  fi
  if [[ "$ahead" -eq 0 ]]; then
    abort_run "$number" "$branch" "the Session produced no commit on $branch ahead of $LOOP_BASE_BRANCH"
  fi

  # The Archive is produced from the Session's own file. Without it there is
  # nothing to export, so the failure belongs here - before the merge - rather
  # than after an Issue that could never be archived.
  require_session_file "$number" "$branch"

  log "verified: $ahead commit(s) ahead of $LOOP_BASE_BRANCH on $branch, clean working tree, exit 0"
}

# What the Session actually changed, taken from the branch the Loop is about to
# push - the commits on it and the diff they made - and not from how the Session
# described its work, for the same reason success is taken from the repository:
# the agent's own account is never the evidence (ADR-0001, ADR-0002). The
# commit messages are part of what the branch records; nothing here comes from
# the Session's transcript. The pull request body and the Issue's closing comment
# both carry the report, so a reader of either knows what changed without
# opening the diff.
#
# Prints Markdown on standard output. A list longer than the caps above is
# summarised, and a binary file - whose line counts git reports as '-' - is
# listed as binary and counted in the header, so the header's line totals are
# never read as covering every file listed. A read that fails returns non-zero
# with the reason on standard error, which the caller turns into the abort: this
# is called for its output, so a failure reported on standard output would be
# swallowed by the substitution that captured it.
change_report() {
  local branch="$1"
  local commits numstat entry sha subject added deleted file detail header
  local total_commits=0 shown_commits=0 hidden_commits=0
  local total_files=0 shown_files=0 hidden_files=0 insertions=0 deletions=0
  local binary_files=0
  local commits_md="" files_md=""

  # Hash and subject as two tab-separated fields, one commit per line, rather
  # than the human-readable --oneline: the report is built from fields, so a
  # subject that happens to look like the format must not parse as one.
  if ! commits="$(git log --pretty=tformat:'%h%x09%s' "$LOOP_BASE_BRANCH..$branch" 2>&1)"; then
    note "error: could not read $branch's commits for the change report: $commits"
    return 1
  fi
  while IFS=$'\t' read -r sha subject; do
    # A line that does not start with a hash is not a commit - a warning git
    # printed on standard error, folded in above - so it is skipped rather than
    # reported as one, exactly as the Blockers read skips output that is not an
    # Issue number. The file read below skips on its own field for the same
    # reason.
    [[ "$sha" =~ ^[0-9a-f]{4,}$ ]] || continue
    total_commits=$(( total_commits + 1 ))
    if (( shown_commits < CHANGE_REPORT_MAX_COMMITS )); then
      printf -v entry -- '- `%s` %s\n' "$sha" "$subject"
      commits_md+="$entry"
      shown_commits=$(( shown_commits + 1 ))
    else
      hidden_commits=$(( hidden_commits + 1 ))
    fi
  done <<<"$commits"

  if ! numstat="$(git diff --numstat "$LOOP_BASE_BRANCH..$branch" 2>&1)"; then
    note "error: could not read $branch's changed files for the change report: $numstat"
    return 1
  fi
  while IFS=$'\t' read -r added deleted file; do
    [[ -n "$file" ]] || continue
    total_files=$(( total_files + 1 ))
    if [[ "$added" =~ ^[0-9]+$ && "$deleted" =~ ^[0-9]+$ ]]; then
      insertions=$(( insertions + added ))
      deletions=$(( deletions + deleted ))
      detail="+$added, -$deleted"
    else
      detail="binary"
      binary_files=$(( binary_files + 1 ))
    fi
    if (( shown_files < CHANGE_REPORT_MAX_FILES )); then
      printf -v entry -- '- `%s` (%s)\n' "$file" "$detail"
      files_md+="$entry"
      shown_files=$(( shown_files + 1 ))
    else
      hidden_files=$(( hidden_files + 1 ))
    fi
  done <<<"$numstat"

  printf '### What changed\n\n'
  printf '**Commits** (%s on `%s` ahead of `%s`)\n' "$total_commits" "$branch" "$LOOP_BASE_BRANCH"
  printf '%s' "$commits_md"
  (( hidden_commits == 0 )) || printf -- '- ... and %s more commit(s)\n' "$hidden_commits"
  header="$(printf '%s file(s), +%s, -%s' "$total_files" "$insertions" "$deletions")"
  if (( binary_files > 0 )); then
    header+=", $binary_files binary"
  fi
  printf '\n**Files changed** (%s)\n' "$header"
  printf '%s' "$files_md"
  (( hidden_files == 0 )) || printf -- '- ... and %s more file(s)\n' "$hidden_files"
}

# Whether a check's status - or a run's conclusion - is a red one: failed
# rather than passed or still going. The rollup reports it in upper case and
# `gh run list` in lower, so the set is written once here and compared in one
# case.
is_red_status() {
  case "${1,,}" in
    failure|timed_out|cancelled|action_required|startup_failure|stale|error) return 0 ;;
  esac
  return 1
}

# Re-run only the failed jobs of the branch's red GitHub Actions runs, printing
# the run ids it re-ran. It fails - printing why - when nothing can be re-run,
# so the caller can report a red it could not re-run instead of silently calling
# it a regression. A run that has not concluded has no failed jobs to re-run;
# a check with no Actions run at all is not something `gh run rerun` can reach.
#
# Only a workflow's newest run belongs to the pull request's head: an older
# failed run is a superseded attempt, and re-running it would spend CI on work
# the head never asked for. gh lists runs newest first.
rerun_failed_checks() {
  local branch="$1" listing id workflow state conclusion output refused_detail
  local -a candidates=() re_ran=() refused=()
  local -A newest=()

  if ! listing="$(gh run list --branch "$branch" --limit "$CI_RERUN_LOOKBACK" \
        --json databaseId,workflowName,status,conclusion \
        --jq '.[] | [(.databaseId|tostring), (.workflowName // ""), (.status // ""), (.conclusion // "")] | @tsv' 2>&1)"; then
    printf 'could not list the Actions runs on %s: %s' "$branch" \
      "$(printf '%s' "$listing" | tr '\n' ' ')"
    return 1
  fi

  while IFS=$'\t' read -r id workflow state conclusion; do
    [[ -n "$id" ]] || continue
    if [[ -n "${newest[$workflow]:-}" ]]; then
      continue
    fi
    newest[$workflow]=1
    [[ "$state" == "completed" ]] || continue
    if is_red_status "$conclusion"; then
      candidates+=("$id")
    fi
  done <<<"$listing"

  if (( ${#candidates[@]} == 0 )); then
    printf 'no completed, failed GitHub Actions run at the head of %s' "$branch"
    return 1
  fi

  for id in "${candidates[@]}"; do
    if output="$(gh run rerun "$id" --failed 2>&1)"; then
      re_ran+=("$id")
    else
      refused_detail="$(printf '%s' "$output" | tr '\n' ' ')"
      refused+=("$id ($refused_detail)")
      note "note: could not re-run the failed checks of run $id: $refused_detail"
    fi
  done

  if (( ${#re_ran[@]} == 0 )); then
    printf 'GitHub refused to re-run the failed checks: %s' "${refused[*]}"
    return 1
  fi

  printf '%s' "${re_ran[*]}"
}

# CI is watched to conclusion against its own bounded wait that is deliberately
# separate from the Session timeout: a wedged pipeline must not spend the
# agent's budget, and the agent's budget must not bound the pipeline. The rollup
# is read from the pull request, so checks from any source count - GitHub Actions,
# or anything else that reports a status - rather than only the checks of one
# forge feature.
#
# A red check is re-run once by default before the Loop calls it a regression:
# only the failed jobs of the branch's concluded Actions runs are re-run, the
# same rollup is read again, and the wait's clock is never reset - so
# LOOP_CI_TIMEOUT still bounds the whole wait, re-run included. Nothing
# re-runnable - no Actions run on the branch, a run that has not concluded, or an
# API refusal - aborts on the first red just as LOOP_CI_RERUNS=0 does. A second
# red aborts with both reds in its reason, so a flaky check is recorded rather
# than absorbed. Returns once every check has passed.
watch_ci() {
  local number="$1" branch="$2" pr="$3"
  local started="$SECONDS" pairs entry status total pending remaining
  local reruns_total="$LOOP_CI_RERUNS" reruns_used=0 first_red="" re_ran_this_poll=0
  local rerun_output comment
  local -a failing=()

  log "ci:       watching $pr for up to ${LOOP_CI_TIMEOUT}s, in steps of ${CI_POLL_SECONDS}s, with $reruns_total re-run(s) of a red"

  while :; do
    if ! pairs="$(gh pr view "$pr" --json statusCheckRollup \
                --jq '(.statusCheckRollup // [])[] | [(.name // .context // "unnamed"), (.conclusion // .state // "PENDING")] | @tsv' 2>&1)"; then
      abort_run "$number" "$branch" "could not read $pr's CI status from GitHub: $pairs"
    fi

    total=0
    pending=0
    failing=()
    while IFS=$'\t' read -r entry status; do
      [[ -n "$entry" || -n "$status" ]] || continue
      total=$(( total + 1 ))
      case "$status" in
        SUCCESS|NEUTRAL|SKIPPED) ;;
        *)
          if is_red_status "$status"; then
            failing+=("$entry ($status)")
          else
            pending=$(( pending + 1 ))
          fi
          ;;
      esac
    done <<<"$pairs"

    # A red check is re-run once before it counts as a regression, so a
    # configuration hiccup or a flaky test does not end the Batch. The re-run is
    # recorded on the pull request as well as in the Run log: a genuinely flaky
    # check should leave a trace, not be absorbed. Once the bound is spent, the
    # red ends the Run rather than the Loop sitting out the timeout.
    re_ran_this_poll=0
    if (( ${#failing[@]} )); then
      if (( reruns_used < reruns_total )); then
        if rerun_output="$(rerun_failed_checks "$branch")"; then
          reruns_used=$(( reruns_used + 1 ))
          [[ -n "$first_red" ]] || first_red="${failing[*]}"
          re_ran_this_poll=1
          log "ci:       $pr is red (${failing[*]}); re-ran the failed checks of run(s) $rerun_output - attempt $reruns_used of $reruns_total"
          comment="$(printf 'The Agentic Pi Loop re-ran the failed CI checks on this pull request (attempt %s of %s).\n\n- check(s): %s\n- run(s): %s\n\nThe wait is still bounded by `LOOP_CI_TIMEOUT`. Once the re-run bound is spent, a red aborts the Run, and its reason names the reds from before and after the re-run.\n' \
            "$reruns_used" "$reruns_total" "${failing[*]}" "$rerun_output")"
          gh pr comment "$pr" --body "$comment" >/dev/null 2>&1 \
            || note "note: could not comment the re-run on $pr - the Run log has it"
        else
          abort_run "$number" "$branch" \
            "CI failed on $pr: ${failing[*]} - could not re-run the failed checks: $rerun_output"
        fi
      elif (( reruns_used > 0 )); then
        abort_run "$number" "$branch" \
          "CI failed on $pr after re-running the failed checks ($reruns_used re-run(s)): ${failing[*]} (the first red was: $first_red)"
      else
        abort_run "$number" "$branch" "CI failed on $pr: ${failing[*]}"
      fi
    fi

    if (( total == 0 )); then
      # No checks configured is a pass: a Target repo without CI must still be
      # usable. A check can trail the pull request by a moment, though, so the
      # absence is confirmed over a grace period rather than believed on sight.
      if (( SECONDS - started >= CI_NO_CHECKS_GRACE )); then
        log "ci:       no checks are configured for this Target repo - treating $pr as passing"
        return 0
      fi
    elif (( pending == 0 && re_ran_this_poll == 0 )); then
      log "ci:       $pr passed all $total check(s)"
      return 0
    fi

    if (( SECONDS - started >= LOOP_CI_TIMEOUT )); then
      abort_run "$number" "$branch" \
        "CI on $pr did not conclude within ${LOOP_CI_TIMEOUT}s ($pending of $total check(s) still pending)"
    fi

    # Sleep the shorter of the poll interval and what is left of the wait, so
    # the CI timeout is a real bound and not one poll longer than it.
    remaining=$(( LOOP_CI_TIMEOUT - (SECONDS - started) ))
    if (( remaining > CI_POLL_SECONDS )); then
      remaining=$CI_POLL_SECONDS
    fi
    if (( remaining > 0 )); then
      sleep "$remaining"
    fi
  done
}

# The merge a developer would perform by hand: a squash merge that deletes the
# branch on both sides, so history stays linear and no stale branch accumulates.
# --auto is never passed and --admin is never passed, so a repository that
# refuses the merge - branch protection, a required review, a conflict - refuses
# the Loop with it, and that refusal fails the Issue cycle rather than being
# worked around.
merge_issue_pr() {
  local number="$1" branch="$2" pr="$3" state remote_head

  # The pull request is asked its state before the merge is attempted, so a merge
  # that already happened is recognised rather than attempted again - which is
  # what makes this stage safe to perform twice by a Resume.
  if ! state="$(gh pr view "$pr" --json state --jq .state 2>/dev/null)"; then
    state="unknown"
  fi
  if [[ "$state" == "MERGED" ]]; then
    log "merged:   $pr was already merged - continuing without merging it again"
  else
    if ! gh pr merge "$pr" --squash --delete-branch; then
      # The command can fail after the merge itself has gone through, because
      # deleting the branch is the second half of it, so what is read back
      # decides which reason is the true one.
      if ! state="$(gh pr view "$pr" --json state --jq .state 2>/dev/null)"; then
        state="unknown"
      fi
      if [[ "$state" == "MERGED" ]]; then
        abort_run "$number" "$branch" "$pr merged, but deleting its branch failed"
      fi
      abort_run "$number" "$branch" \
        "GitHub refused to squash-merge $pr (branch protection, a required review, or a conflict)"
    fi
    log "merged:   $pr (squash merge)"
  fi

  # gh deletes the local branch alongside the remote one, but deletion on both
  # sides is the point of the flag, so the result is checked rather than trusted.
  if branch_exists_locally "$branch"; then
    if ! git branch -D "$branch" >/dev/null; then
      abort_run "$number" "$branch" "$pr merged, but the local branch '$branch' could not be deleted"
    fi
  fi
  # The remote is asked directly, because a remote-tracking ref can still be
  # there when nothing has pruned it - and a remote that cannot be asked is
  # reported as exactly that rather than read as "the branch is gone".
  if ! remote_head="$(git ls-remote --heads origin "$branch" 2>&1)"; then
    abort_run "$number" "$branch" "could not ask origin whether '$branch' was deleted: $remote_head"
  fi
  if [[ -n "$remote_head" ]]; then
    abort_run "$number" "$branch" "$pr merged, but '$branch' still exists on origin"
  fi
  log "branches: '$branch' deleted locally and on origin"
}

# "Merged and closed" is a checked fact, not a conclusion drawn from the merge
# command's success: the closing reference in the pull request body is the
# mechanism, and the Issue's own state is what is read back to confirm it.
verify_issue_closed() {
  local number="$1" branch="$2" pr="$3" state="" attempt=0

  while (( attempt < CLOSE_VERIFY_TRIES )); do
    if ! state="$(gh issue view "$number" --json state --jq .state 2>&1)"; then
      abort_run "$number" "$branch" "could not read Issue #$number's state after the merge: $state"
    fi
    if [[ "$state" == "CLOSED" ]]; then
      log "verified: #$number is closed"
      return 0
    fi
    # GitHub closes an Issue named by the merge alongside the merge itself,
    # which can trail the merge command by a moment.
    attempt=$(( attempt + 1 ))
    if (( attempt < CLOSE_VERIFY_TRIES )); then
      sleep "$CLOSE_VERIFY_DELAY"
    fi
  done

  abort_run "$number" "$branch" \
    "$pr merged, but #$number is still ${state:-open} - the closing reference in the pull request body did not close it"
}

# The squash merge happened on GitHub, so the local base branch is behind it.
# Fetching and fast-forwarding keeps the next Issue cycle branching from the
# merged trunk rather than a stale one. History is never rewritten to get
# there: a base branch that has diverged is reported rather than moved.
sync_base_branch() {
  local number="$1" branch="$2"

  if ! git fetch origin "$LOOP_BASE_BRANCH"; then
    abort_run "$number" "$branch" \
      "the merge succeeded, but fetching $LOOP_BASE_BRANCH from origin failed"
  fi
  if ! git merge --ff-only FETCH_HEAD; then
    abort_run "$number" "$branch" \
      "$LOOP_BASE_BRANCH could not be fast-forwarded to origin/$LOOP_BASE_BRANCH - resolve the divergence by hand"
  fi
  log "base:     $LOOP_BASE_BRANCH fast-forwarded to the merge"
}

# ---------------------------------------------------------------------------
# The Archive
# ---------------------------------------------------------------------------

# The HTML Archive's name: the Issue number, a slug of its title, and the UTC
# moment of the export, so Archives identify their Issue at a glance and sort
# chronologically within it.
archive_name_for() {
  local number="$1" title="$2" stamp="$3" slug
  slug="$(slugify "$title")"
  if [[ -n "$slug" ]]; then
    printf 'issue-%s-%s-%s.html' "$number" "$slug" "$stamp"
  else
    printf 'issue-%s-%s.html' "$number" "$stamp"
  fi
}

# The Session's statistics, read from its own file rather than from anything the
# agent said. The totals mirror what pi's own Session Info reports: every
# assistant and tool-result usage, plus usage entries that belong to no message
# (a compaction summary, say), with the prompt volume split into cached and
# uncached. Node is the JSON runtime pi already requires, so this adds no tool a
# Target repo would have to install.
#
# Prints one tab-separated line: total messages, user, assistant, tool calls,
# tool results, input (prompt) tokens, cached, uncached, output, total tokens,
# and cost. A file that cannot be read or parsed fails rather than yielding a
# number the Loop would then report as fact.
session_stats() {
  local file="$1"
  node --input-type=module - "$file" <<'NODE'
import { readFileSync } from "node:fs";

const lines = readFileSync(process.argv[2], "utf8").split("\n");

let totalMessages = 0;
let userMessages = 0;
let assistantMessages = 0;
let toolCalls = 0;
let toolResults = 0;
let input = 0;
let output = 0;
let cacheRead = 0;
let cacheWrite = 0;
let cost = 0;

// Every field pi's own totals rely on must be there and be a number. A field
// that is missing or malformed fails the read rather than being counted as
// zero, because a defaulted zero would be a fabricated statistic.
function addUsage(usage, lineNumber) {
  if (usage === undefined || usage === null) {
    throw new Error(`line ${lineNumber}: usage is missing`);
  }
  const fields = [
    ["input", usage.input],
    ["output", usage.output],
    ["cacheRead", usage.cacheRead],
    ["cacheWrite", usage.cacheWrite],
    ["cost.total", usage.cost?.total],
  ];
  for (const [name, value] of fields) {
    if (typeof value !== "number" || !Number.isFinite(value)) {
      throw new Error(`line ${lineNumber}: usage ${name} is not a number`);
    }
  }
  input += usage.input;
  output += usage.output;
  cacheRead += usage.cacheRead;
  cacheWrite += usage.cacheWrite;
  cost += usage.cost.total;
}

for (let index = 0; index < lines.length; index += 1) {
  const line = lines[index].trim();
  if (line === "") continue;
  let entry;
  try {
    entry = JSON.parse(line);
  } catch {
    throw new Error(`line ${index + 1} is not JSON`);
  }
  if (entry.type === "usage") {
    addUsage(entry.usage, index + 1);
  } else if ((entry.type === "branch_summary" || entry.type === "compaction") && entry.usage) {
    addUsage(entry.usage, index + 1);
  }
  if (entry.type !== "message") continue;
  const message = entry.message ?? {};
  totalMessages += 1;
  if (message.role === "user") {
    userMessages += 1;
  } else if (message.role === "toolResult") {
    // A tool result carries usage only when it was billed separately, which is
    // how pi totals them too.
    toolResults += 1;
    if (message.usage) {
      addUsage(message.usage, index + 1);
    }
  } else if (message.role === "assistant") {
    assistantMessages += 1;
    if (Array.isArray(message.content)) {
      toolCalls += message.content.filter((block) => block.type === "toolCall").length;
    }
    addUsage(message.usage, index + 1);
  }
}

const promptTokens = input + cacheRead + cacheWrite;
const totalTokens = input + output + cacheRead + cacheWrite;
const values = [
  totalMessages,
  userMessages,
  assistantMessages,
  toolCalls,
  toolResults,
  promptTokens,
  cacheRead,
  input + cacheWrite,
  output,
  totalTokens,
  cost.toFixed(3),
];
for (const value of values) {
  if (!Number.isFinite(Number(value))) {
    throw new Error(`statistic is not a finite number: ${value}`);
  }
}
process.stdout.write(`${values.join("\t")}\n`);
NODE
}

# Export the Session file to HTML with pi, after the Session has ended - the
# headless equivalent of /export inside an interactive Session. This is the
# Session's own file being read, never the pull request's diff.
export_session_html() {
  local number="$1" branch="$2" output="$3" result

  if ! result="$(pi --export "$SESSION_FILE" "$output" 2>&1)"; then
    abort_run "$number" "$branch" \
      "could not export the Session file $SESSION_FILE to $output: $result"
  fi
  # A successful exit with nothing written is not an Archive: the file is the
  # deliverable, so its presence and size are checked rather than assumed.
  if [[ ! -s "$output" ]]; then
    abort_run "$number" "$branch" \
      "pi reported a successful export, but no HTML was written to $output"
  fi
}

# The statistics cross from Node to bash as one tab-separated record, so the
# shape is checked before any value of it is written into the Target repo. A
# warning on stderr, a missing field or a value that is not a number is a
# failure to read the Session, never a statistic to publish.
validate_stats() {
  printf '%s\n' "$1" | awk -F'\t' '
    NF != 11 { exit 1 }
    { for (i = 1; i <= NF; i++) if ($i !~ /^[0-9]+(\.[0-9]+)?$/) exit 1 }
  '
}

# Append one statistics entry to the single session-info document, so cost and
# effort compare across Issues in one place. Interactive-terminal-only state
# cannot be reconstructed from a Session file, so it is recorded as not
# recorded rather than invented.
append_session_info() {
  local number="$1" title="$2" branch="$3" stamp="$4" archive_rel="$5" stats="$6"
  local info_file="$TARGET_REPO/$SESSION_INFO_FILE"
  local total user assistant calls results prompt_tokens cached uncached output total_tokens cost pct

  IFS=$'\t' read -r total user assistant calls results prompt_tokens cached uncached output total_tokens cost <<<"$stats"

  pct="$(awk -v cached="$cached" -v prompt="$prompt_tokens" \
    'BEGIN { if (prompt > 0) printf "%.1f", (cached / prompt) * 100; else printf "0.0" }')"

  # Separate this entry from the one before it, ending a previous entry that
  # lacks a final newline. A fresh document starts with this entry's heading.
  if [[ -s "$info_file" ]]; then
    if [[ "$(tail -c 1 "$info_file" | od -An -tx1 | tr -d ' \n')" == "0a" ]]; then
      printf '\n' >>"$info_file"
    else
      printf '\n\n' >>"$info_file"
    fi
  fi

  {
    printf '## #%s — %s (%s, %s)\n\n' "$number" "$title" "$branch" "$stamp"
    printf 'Session exported to: %s\n\n' "$archive_rel"
    printf 'Session Info\n'
    printf 'File: %s\n' "$SESSION_FILE"
    printf 'ID: %s\n' "$SESSION_ID"
    printf '\nMessages\n'
    printf 'Total: %s\n' "$total"
    printf 'User: %s\n' "$user"
    printf 'Assistant: %s\n' "$assistant"
    printf 'Tools: %s calls, %s results\n' "$calls" "$results"
    printf '\nTokens\n'
    printf 'Input: %s\n' "$prompt_tokens"
    printf '  Cached: %s (%s%%)\n' "$cached" "$pct"
    printf '  Uncached: %s\n' "$uncached"
    printf 'Output: %s\n' "$output"
    printf 'Total: %s\n' "$total_tokens"
    printf '\nCache Warming\n'
    printf 'Mode: unknown\n'
    printf 'Status: not recorded (headless run)\n'
    printf '\nCost\n'
    printf 'Total: $%s\n' "$cost"
  } >>"$info_file" || {
    abort_run "$number" "$branch" \
      "could not append #$number's statistics entry to $SESSION_INFO_FILE"
  }

  log "session info: appended #$number's entry to $SESSION_INFO_FILE"
}

# Commit the Archive and the statistics entry on the base branch and push them,
# as one documentation commit labelled for the Issue. They are committed only
# now - after the merge - so no pull request ever carries the transcript of the
# Session that produced it.
commit_archive() {
  local number="$1" branch="$2" title="$3" archive_rel="$4" message current

  printf -v message 'docs(#%s): archive the Session for #%s %s' "$number" "$number" "$title"

  # The documentation commit belongs on the base branch. Anything else would
  # push the Archive somewhere the merge never reached.
  current="$(git -C "$TARGET_REPO" symbolic-ref --short -q HEAD || true)"
  if [[ "$current" != "$LOOP_BASE_BRANCH" ]]; then
    abort_run "$number" "$branch" \
      "the documentation commit would land on '${current:-detached HEAD}', not $LOOP_BASE_BRANCH"
  fi

  # Paths are relative to the Target repo's root, not to wherever the Loop was
  # invoked from, so both halves of the Archive land in their own area either
  # way.
  if ! git -C "$TARGET_REPO" add -- "$archive_rel" "$SESSION_INFO_FILE"; then
    abort_run "$number" "$branch" \
      "the Archive was written, but staging it for the documentation commit failed"
  fi
  if ! git -C "$TARGET_REPO" commit -m "$message" -- "$archive_rel" "$SESSION_INFO_FILE"; then
    abort_run "$number" "$branch" \
      "the Archive was staged on $LOOP_BASE_BRANCH, but the documentation commit failed"
  fi
  if ! git -C "$TARGET_REPO" push origin "$LOOP_BASE_BRANCH"; then
    abort_run "$number" "$branch" \
      "the Archive is committed on $LOOP_BASE_BRANCH, but pushing the documentation commit failed"
  fi

  log "docs:     committed and pushed $archive_rel"
}

# Whether this Issue's Session is already Archived on the base branch: an HTML
# transcript named for the Issue is in the committed tree. Only a Resume reads
# this, and that is the point - an archive stage whose commit went through before
# the record was confirmed must not commit a second transcript and a second
# statistics entry for the same Session when it is performed again.
issue_already_archived() {
  local number="$1" listing
  listing="$(git -C "$TARGET_REPO" ls-tree -r --name-only "$LOOP_BASE_BRANCH" -- "$ARCHIVE_DIR" 2>/dev/null)" || return 1
  [[ "$listing" == *"issue-$number-"* ]]
}

# Whether a closed Issue's record has nothing left to finish. `done` is the
# record's own word that every stage through the Archive was confirmed; `archive`
# needs the repository to confirm it, because the archive stage commits the
# transcript before the record is marked. Either way the record is stale, and the
# caller clears it rather than working it.
closed_issue_has_nothing_left() {
  local number="$1" point="$2"
  [[ "$point" == "done" ]] && return 0
  [[ "$point" == "archive" ]] && issue_already_archived "$number"
}

# The Archive stage: export the finished Session to HTML, append its statistics
# entry, and commit both on the base branch. The archive and documentation areas
# are created when they are missing; the names carry the Issue and a UTC
# timestamp.
archive_issue_session() {
  local number="$1" title="$2" branch="$3"
  local stamp name archive_rel archive_abs stats

  if [[ -n "${RESUME_POINT[$number]:-}" ]] && issue_already_archived "$number"; then
    log "archive:  #$number's Session is already archived on $LOOP_BASE_BRANCH - nothing to do"
    return 0
  fi

  require_session_file "$number" "$branch"

  if ! mkdir -p "$TARGET_REPO/$ARCHIVE_DIR"; then
    abort_run "$number" "$branch" \
      "could not create the archive area '$ARCHIVE_DIR' in the Target repo"
  fi
  if ! mkdir -p "$TARGET_REPO/$DOCS_DIR"; then
    abort_run "$number" "$branch" \
      "could not create the documentation area '$DOCS_DIR' in the Target repo"
  fi

  stamp="$(date -u +%Y-%m-%dT%H-%M-%SZ)"
  name="$(archive_name_for "$number" "$title" "$stamp")"
  archive_rel="$ARCHIVE_DIR/$name"
  archive_abs="$TARGET_REPO/$archive_rel"

  export_session_html "$number" "$branch" "$archive_abs"
  log "archive:  $archive_rel"

  # Only standard output is the statistic record: standard error stays on the
  # terminal and in the Run log, so a warning can never become a number.
  if ! stats="$(session_stats "$SESSION_FILE")"; then
    abort_run "$number" "$branch" \
      "could not read the Session's statistics from $SESSION_FILE (see $RUN_LOG)"
  fi
  if ! validate_stats "$stats"; then
    abort_run "$number" "$branch" \
      "the Session's statistics were not a record of 11 numbers: '$stats'"
  fi
  append_session_info "$number" "$title" "$branch" "$stamp" "$archive_rel" "$stats"

  commit_archive "$number" "$branch" "$title" "$archive_rel"
}

# Whether this attempt performs a stage: everything from the Resume point on,
# and for a fresh cycle everything. A stage before the Resume point was confirmed
# done by the record, so performing it again would be starting the cycle over
# rather than continuing it - and it is the Session that would be spent twice.
stage_is_due() {
  local from start
  from="$(stage_index "$1")" || return 0
  start="$(stage_index "${CYCLE_START_STAGE:-branch}")" || return 0
  (( from >= start ))
}

# The Issue cycle's work for one Issue: branch from the base branch, run
# exactly one Session against it, verify what the Session actually produced,
# then push, comment and open the pull request that closes the Issue, watch CI,
# merge what is green, and confirm the Issue closed. The Loop owns the git and
# forge flow; the Session is told to stay out of it. The Archive follows the
# merge, on the base branch, so it never travels inside the pull request.
#
# Every stage is written to the Issue's resume record before it acts and
# confirmed after it, so a Run that dies anywhere leaves a record naming the
# stage to continue from, and a re-run of the same command line Resumes this
# Issue there rather than working its cycle again.
run_issue_cycle() {
  local number="$1" branch="${BRANCHES[$number]}" title="${TITLES[$number]}"
  local comment pr_body pr_url="" report=""
  # The stage the record stopped at, read before this attempt is written
  # write-ahead over it: whether any Session has run on this Issue is decided
  # from where the previous attempt stopped, and RESUME_STAGE stops saying that
  # the moment the attempt below names the stage it is about to act on.
  local record_stage="${RESUME_STAGE[$number]:-}"

  # A failure report names the cycle it came from, so the cycle publishes
  # itself before any of its work runs.
  CYCLE_ISSUE="$number"
  CYCLE_BRANCH="$branch"
  # A fresh cycle starts at the branch; a resumed one at the Resume point its
  # record names. The stages before that are skipped rather than repeated.
  CYCLE_START_STAGE="${RESUME_POINT[$number]:-branch}"

  # Nothing about the previous Issue's Session may leak into this one's
  # reporting, least of all its file paths.
  SESSION_ID=""
  SESSION_DIR=""
  SESSION_FILE=""
  SESSION_RAW=""
  SESSION_STATUS=0
  ISSUE_PR_URL=""

  log ""
  log "==========================="  
  log "===== Issue #$number: $title"
  log "branch:   $branch"
  log "Issue started: $(date +"%A %d %B %Y %H:%M:%S")"
  if (( ${FINISHING_ISSUES[$number]:-0} )); then
    # The merge already closed this Issue and the branch is gone: only the last
    # stages are left, so the header says what the cycle will not do.
    log "finishing: continuing from the '$(resume_point_label "$CYCLE_START_STAGE")' stage - no branch, no pull request, no Session"
  elif [[ -n "${RESUME_POINT[$number]:-}" ]]; then
    log "resume:   continuing from the '$(resume_point_label "$CYCLE_START_STAGE")' stage"
  fi

  # The attempt is counted in the record, and written write-ahead like every
  # stage: a Run killed before its first stage still leaves a record naming what
  # it was about to do.
  resume_record_start_attempt "$number" "$branch"

  if stage_is_due branch; then
    resume_record_begin_stage "$number" "$branch" branch
    if branch_exists_locally "$branch"; then
      # The branch stage is written write-ahead, so a Run killed between making
      # the branch and confirming it leaves this stage in progress - and the
      # branch it already made is then the one to continue on, not a reason to
      # refuse.
      if ! git checkout "$branch"; then
        abort_run "$number" "$branch" "could not check out the branch '$branch' the interrupted attempt left"
      fi
      log "resume:   the branch '$branch' was already there - reusing it"
    else
      # Branching from the base branch keeps the pull request carrying this
      # Issue's work and nothing else.
      if ! git checkout -b "$branch" "$LOOP_BASE_BRANCH"; then
        abort_run "$number" "$branch" "could not create branch '$branch' from '$LOOP_BASE_BRANCH'"
      fi
    fi
    resume_record_done_stage "$number" "$branch" branch
  elif [[ "$CYCLE_START_STAGE" == "session" ]]; then
    # A Resume that lands in the Session continues on the branch the interrupted
    # attempt left rather than creating it again: the work already on it, and the
    # agent's context, are the point of continuing.
    if ! git checkout "$branch"; then
      abort_run "$number" "$branch" "could not check out the branch the interrupted attempt left, '$branch'"
    fi
    log "resume:   reusing the branch '$branch' the interrupted attempt left"
  fi

  if stage_is_due session; then
    # Which Session this is depends on what the record held before this attempt
    # was written over it, so the record's own stage is read at the top of the
    # cycle and used here rather than re-read.
    local previous_session="${RESUME_SESSION[$number]:-}"
    local continue_file="" prompt
    resume_record_begin_stage "$number" "$branch" session
    continue_file="$(session_to_continue "$previous_session")"
    if [[ -z "$continue_file" && "$record_stage" == "session" ]]; then
      # A Session that was interrupted and left no file to continue is not a
      # refusal: the Session starts fresh, carrying a handover note that names
      # the branch, the transcript that is not there and the work already
      # committed, so committed work is not stranded by a missing file.
      if [[ -n "$previous_session" ]]; then
        note "note: the Session file the record names is gone or empty ($previous_session) - starting a fresh Session with a handover note"
      else
        note "note: the record names no Session file to continue - starting a fresh Session with a handover note"
      fi
    fi
    prompt="$(session_start_prompt "$number" "$title" "$branch" "$previous_session" "$record_stage" "${RESUME_POINT[$number]:-}")"
    run_session "$number" "$title" "$branch" "$continue_file" "$prompt"
    # The Session's file is what a Resume continues from and what the Archive is
    # produced from, so it is written into the record before the success
    # assertion: a Session that timed out or failed still leaves the record
    # naming the file a Resume has to continue. A run that wrote no file leaves
    # whatever the record named - the transcript of the attempt this one took
    # over from - in place.
    if [[ -n "$SESSION_FILE" ]]; then
      resume_record_set_session "$number" "$SESSION_FILE"
      resume_record_write_or_abort "$number" "$branch"
    fi
    assert_session_succeeded "$number" "$branch" "$SESSION_STATUS"
    resume_record_done_stage "$number" "$branch" session
  else
    # The work is already committed on the branch, so no Session is spent: the
    # record names the file the Archive will be produced from.
    SESSION_FILE="${RESUME_SESSION[$number]:-}"
    if [[ -n "$SESSION_FILE" ]]; then
      SESSION_ID="$(basename "$SESSION_FILE" .jsonl)"
    fi
    log "resume:   the Session's work is already committed on $branch - no Session is spent"
  fi

  # Read what changed while the branch still holds it: the merge deletes the
  # branch, and the report has to survive into the comment that follows the
  # merge. A Resume past the merge has no branch to read, and posts no such
  # comment either.
  if branch_exists_locally "$branch"; then
    if stage_is_due report; then
      resume_record_begin_stage "$number" "$branch" report
    fi
    if ! report="$(change_report "$branch")"; then
      abort_run "$number" "$branch" \
        "could not read what the Session changed on $branch for the change report (see $RUN_LOG)"
    fi
    if stage_is_due report; then
      resume_record_done_stage "$number" "$branch" report
    fi
  fi

  if stage_is_due push; then
    resume_record_begin_stage "$number" "$branch" push
    if ! git push --set-upstream origin "$branch"; then
      abort_run "$number" "$branch" \
        "the work is committed, but pushing '$branch' to origin failed"
    fi
    resume_record_done_stage "$number" "$branch" push
  fi

  if stage_is_due pull-request; then
    resume_record_begin_stage "$number" "$branch" pull-request

    # The pull request is looked for before it is opened, because a creation
    # whose reply was lost - a killed Run, a network fault - has to be found by
    # the re-run rather than opened a second time. That reply is also why the
    # comment belongs to the creation alone: a pull request already on the
    # branch has already had its Session announced, and announcing it again
    # would be a second comment about work that has not changed.
    if pr_url="$(find_open_pr_for_branch "$branch")"; then
      log "resume:   the open pull request $pr_url for '$branch' was already there - reusing it"
    else
      comment="$(printf 'The Agentic Pi Loop has finished its Session on this Issue and is opening the pull request that closes it.\n\n- branch: `%s`\n- run log: `%s`\n' \
        "$branch" "$RUN_LOG")"
      gh issue comment "$number" --body "$comment" >/dev/null 2>&1 \
        || note "note: could not comment the Session's completion on #$number"

      # The pull request says what changed as well as what it closes, so a
      # reviewer reads the commits and the files they touched without leaving
      # the page.
      pr_body="$(printf 'Closes #%s\n\nWorked by the Agentic Pi Loop: one headless pi Session on branch `%s`, with the change committed and the working tree left clean.\n\n%s\n' \
        "$number" "$branch" "$report")"
      if ! pr_url="$(gh pr create --base "$LOOP_BASE_BRANCH" --head "$branch" \
                         --title "$title" --body "$pr_body")"; then
        abort_run "$number" "$branch" \
          "the branch was pushed, but GitHub refused to open the pull request"
      fi
    fi
    # From here on a failure leaves the pull request behind, so the failure
    # report and its comment name it.
    ISSUE_PR_URL="$pr_url"
    resume_record_set_pr "$number" "$pr_url"
    resume_record_done_stage "$number" "$branch" pull-request
    log "pull request: $pr_url"
  else
    # A Resume past this stage continues on the pull request the record names.
    # A finished cycle has no pull request to look for: the merge closed it, and
    # the record already names it.
    pr_url="${RESUME_PR[$number]:-}"
    if [[ -z "$pr_url" ]] && ! (( ${FINISHING_ISSUES[$number]:-0} )); then
      pr_url="$(find_open_pr_for_branch "$branch")" || true
    fi
    ISSUE_PR_URL="$pr_url"
    log "pull request: ${pr_url:-unknown}"
  fi

  # Back to the trunk before the wait, so the long part of the cycle does not
  # sit on the Issue's branch - and so the next Issue cycle branches from the
  # base branch too.
  if ! git checkout "$LOOP_BASE_BRANCH"; then
    abort_run "$number" "$branch" \
      "the pull request is open, but returning the worktree to $LOOP_BASE_BRANCH failed"
  fi

  if stage_is_due ci; then
    resume_record_begin_stage "$number" "$branch" ci
    watch_ci "$number" "$branch" "$pr_url"
    resume_record_done_stage "$number" "$branch" ci
  fi

  if stage_is_due merge; then
    resume_record_begin_stage "$number" "$branch" merge
    merge_issue_pr "$number" "$branch" "$pr_url"
    resume_record_done_stage "$number" "$branch" merge
  fi

  if stage_is_due verify; then
    resume_record_begin_stage "$number" "$branch" verify
    verify_issue_closed "$number" "$branch" "$pr_url"
    resume_record_done_stage "$number" "$branch" verify

    comment="$(printf 'The Agentic Pi Loop merged this Issue.\n\n- pull request: %s\n- merge: squash, branch `%s` deleted locally and on origin\n- run log: `%s`\n' \
      "$pr_url" "$branch" "$RUN_LOG")"
    if [[ -n "$report" ]]; then
      comment+="$(printf '\n%s\n' "$report")"
    fi
    gh issue comment "$number" --body "$comment" >/dev/null 2>&1 \
      || note "note: could not comment the merge on #$number"
  fi

  # The base branch has to hold the merge before the Archive can be committed
  # on top of it, so the fast-forward comes first and the documentation commit
  # follows on the merged trunk.
  if stage_is_due sync; then
    resume_record_begin_stage "$number" "$branch" sync
    sync_base_branch "$number" "$branch"
    resume_record_done_stage "$number" "$branch" sync
  fi

  if stage_is_due archive; then
    resume_record_begin_stage "$number" "$branch" archive
    archive_issue_session "$number" "$title" "$branch"
    resume_record_done_stage "$number" "$branch" archive
  fi

  # The cycle is done, so the record is left marked done rather than deleted:
  # "has this Issue been run before?" stays answerable from the log area.
  resume_record_finish_cycle "$number" "$branch"

  # A failure from here is the Run's, not this Issue's.
  CYCLE_ISSUE=""
  CYCLE_BRANCH=""
  log "Issue ended: $(date +"%A %d %B %Y %H:%M:%S")"  
  log "==========================="    
}

# An Issue cycle for every Issue Preflight accepted, in the order Preflight
# decided - which is the order given, except where a Blocker had to run first.
# Each Issue gets its own Session, and a failure anywhere aborts the Run, so
# nothing after it is attempted.
run_batch() {
  local number

  log ""
  log "***************************************************"   
  log "Run Batch"
  log "***************************************************"     
  log ""
  log "preflight:   passed"
  log "base branch: $LOOP_BASE_BRANCH"
  if ((${#RANGES[@]})); then
    log "ranges:      $(range_summary)"
  fi
  if ((${#SKIPPED_RANGE_NUMBERS[@]})); then
    log "skipped:     $(skipped_range_summary)"
  fi

  if ((${#WILL_RUN[@]} == 0)); then
    if ((${#SKIPPED_RANGE_NUMBERS[@]})); then
      log "nothing to work: every listed Issue is closed, or a number only a range named that no Issue answers (exit $EXIT_OK)."
    else
      log "nothing to work: every listed Issue is already closed (exit $EXIT_OK)."
    fi
    log "******************************************************************************************************"
    exit "$EXIT_OK"
  fi

  if (( REORDERED )); then
    log "Issue cycles to run: ${#WILL_RUN[@]}, reordered so each Blocker runs first:"
  else
    log "Issue cycles to run: ${#WILL_RUN[@]}, in the order given:"
  fi
  for number in "${WILL_RUN[@]}"; do
    if (( ${FINISHING_ISSUES[$number]:-0} )); then
      log "  #$number ${TITLES[$number]}  (finishing from '$(resume_point_label "${RESUME_POINT[$number]}")': no branch, no pull request, no Session)"
    elif [[ -n "${RESUME_POINT[$number]:-}" ]]; then
      log "  #$number ${TITLES[$number]}  ->  ${BRANCHES[$number]}  (resuming from '$(resume_point_label "${RESUME_POINT[$number]}")')"
    else
      log "  #$number ${TITLES[$number]}  ->  ${BRANCHES[$number]}"
    fi
  done

  for number in "${WILL_RUN[@]}"; do
    run_issue_cycle "$number"
  done

  log ""
  log "done: ${#WILL_RUN[@]} Issue cycle(s) complete. Each Issue is merged and"
  log "closed, with its branch deleted locally and on origin and its Session"
  log "archived into $ARCHIVE_DIR, its statistics into $DOCS_DIR (exit $EXIT_OK)."
  log ""     
  log "******************************************************************************************************"
  exit "$EXIT_OK"
  
}

# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

main() {
  # First, so that even a failure in the argument checks is reported rather
  # than left to end the Run on set -e's own terms.
  arm_failure_report

  validate_args "$@"
  if ((${#REFUSAL_WHY[@]})); then
    flush_refusals
  fi

  establish_repo_context
  setup_log_area

  log "******************************************************************************************************"
  log "***************************************************"
  log "Time:    $(date -u '+%Y-%m-%d %H:%M:%S')"  
  log "Run:     $RUN_ID"
  log "Log:     $RUN_LOG"
  log "Invoked: $0 $*"
  log "***************************************************"
  log ""

  collect_batch "$@"

  # The resume records are read before Preflight's repository checks, so a check
  # that has to name an interrupted Issue can - and the header can name every
  # Issue this Run will Resume and the Resume point it will continue from.
  sweep_resume_records
  if ((${#REFUSAL_WHY[@]} == 0)); then
    announce_resumes
  fi

  preflight_environment
  preflight_repository
  if ((${#REFUSAL_WHY[@]})); then
    flush_refusals
  fi

  preflight_issues
  if ((${#REFUSAL_WHY[@]})); then
    flush_refusals
  fi

  run_batch
}

# Sourced rather than executed, the file stops here: the Loop's functions are
# defined and nothing is run, so a throwaway harness can exercise one of them -
# the CI wait, say - against a stubbed forge without a whole Run.
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  main "$@"
fi
