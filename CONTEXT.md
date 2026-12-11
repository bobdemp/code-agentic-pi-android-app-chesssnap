# Agentic Pi Loop

A shell tool that drives pi, headlessly, through one GitHub issue at a time — from implementation to a merged pull request — and archives what the session did.

## Language

**Loop**:
The tool itself: the runner that takes a list of Issues on the command line and works them one after another.
_Avoid_: script, driver, runner

**Run**:
One execution of the Loop over the Issues given on the command line.
_Avoid_: session, invocation

**Interrupted Run**:
A Run that ended without finishing its Batch, whether it failed or was killed, and so left at least one Issue cycle unfinished. A Run that Preflight refused is not one: nothing was attempted.
_Avoid_: crashed run, dead run, broken run

**Target repo**:
The repository the Loop is working in — the one its current directory belongs to, whose Issues are being worked and whose pull requests are being merged.
_Avoid_: project, workspace, checkout

**Issue**:
A GitHub issue: the unit of work a Run consumes.
_Avoid_: Ticket, card, task

**Issue cycle**:
The sequence the Loop performs for a single Issue, from its branch through to its Archive.
_Avoid_: job, iteration, step

**CI re-run**:
One bounded re-run of a pull request's failed checks before the Loop calls a red rollup a regression: only the failed jobs of the branch's concluded Actions runs are re-run, the same rollup is read again under the same CI wait, and the attempt is recorded in the Run log and on the pull request. A red after the re-run bound is spent aborts the Run; a red with nothing re-runnable aborts on the first. `LOOP_CI_RERUNS` bounds the count, and zero restores fail-fast.
_Avoid_: retry, flake retry, Resume

**Resume**:
To carry on an Issue cycle from the Resume point the previous Run reached, rather than starting the cycle again. A Run Resumes an Issue when its Resume record says the previous attempt was interrupted.
_Avoid_: restart, retry, recover, rerun

**Resume point**:
The stage of the Issue cycle a Resume continues from: the last stage the interrupted attempt is known to have finished.
_Avoid_: checkpoint, marker, step

**Resume record**:
The Loop's own record of how far an Issue cycle got and what it left behind, kept in the log area so a later Run can Resume it. A Resume proposes its Resume point from this record and confirms it against the repository and the forge.
_Avoid_: ledger, state file, journal, checkpoint file

**Handover note**:
The prompt a Resume gives a fresh Session when the Session file it would have continued is gone: it names the branch, the previous attempt's transcript and the work already committed, so a missing transcript strands no committed work. A Resume continues the same Session whenever its file is still there; the handover note is what it does instead of refusing.
_Avoid_: summary, brief, recap

**Finish**:
To Resume an Issue whose merge already closed it, so only the last stages of the cycle remain: the Issue's state read back, the base branch fast-forwarded to the merge, and the Archive committed. Finishing creates no branch, opens no pull request and starts no Session.
_Avoid_: complete, close out

**Preflight**:
The checks a Run performs before it starts work, whose purpose is to refuse a Run that cannot be carried out safely or in a meaningful order.
_Avoid_: validation, sanity check

**Batch**:
The Issues a Run was given on its command line, with ranges expanded and duplicates counted once.
_Avoid_: list, set

**Range**:
An ascending `start-end` argument on the command line, naming every Issue number in it, so a milestone - or a milestone whose numbering has gaps - can be named as one argument. A Range is expanded into the Batch before the Preflight checks that read the Batch; a descending Range, an over-wide one, and one whose bounds are longer than an Issue number's are all refused.
_Avoid_: span, interval

**Range-only number**:
A number a Range named that no Issue answers, so the Run notes it and carries on. A number an argument gave explicitly is not one: it refuses the Run when it does not exist. A read that failed for any other reason is not one either: it refuses the Run, because a Batch worked one Issue short without saying so is worse than a Run that stops.
_Avoid_: missing Issue, phantom Issue

**Blocked**:
An Issue whose open Blocker is not in the Batch. A Run refuses rather than work a Blocked Issue.
_Avoid_: dependent, waiting

**Blocker**:
Another Issue that must be closed before the Issue at hand can be worked.
_Avoid_: dependency, prerequisite

**Ordering edge**:
A Blocker that is in the Batch and blocks another Issue in the Batch: the Blocker runs first.
_Avoid_: dependency, link

**Batch order**:
The order a Run works its Batch: the order given, except that an Issue follows every open Blocker of it that is in the Batch.
_Avoid_: sequence, priority

**Ordering cycle**:
Ordering edges that no Batch order can satisfy, because every Issue in the cycle waits on another of them.
_Avoid_: deadlock, circular dependency

**Session**:
One pi conversation, covering exactly one Issue cycle, with its own working context. No two Issues ever share a Session.
_Avoid_: conversation, thread, chat

**Change report**:
What a Run publishes about the work a Session did: the commits on its branch and the diff they made, taken from the branch rather than from how the Session described its work. The Issue's closing comment and the pull request body carry it.
_Avoid_: summary, changelog, diff description

**Archive**:
The durable record of a Session: the exported transcript, committed into the area the Target repo keeps out of an agent's reading list, plus its statistics entry in the documentation area.
_Avoid_: export, dump, artifact
