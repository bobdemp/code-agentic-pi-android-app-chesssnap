# Project Instructions

## Environment

- Do not go out of the current working directory
- Do not consume any information from the local folder ignore_files.  This is files to keep in the repo that the AI agent should not use
- Do not remove any files in the docs/client_briefs folder

## Sub Agents

You are using Agentic PI. Sub-Agents that are available

scout: Fast local codebase recon: relevant files, entry points, data flow, risks.
researcher:	Web/docs research with sources and a concise research brief.
worker: Implementation work. Edits files, validates, escalates unapproved decisions instead of guessing.
reviewer: Code review and small fixes against the task/plan, tests, edge cases, and simplicity.
oracle: A second opinion before acting. Challenges assumptions without editing.
delegate: A lightweight general delegate that behaves close to the parent session.

### Running subagents

Launch subagents with the `subagent` tool, passing a workflowScript:

- Parallel pair: `return runs.all([{key, agent, task}, ...])`.
- Single run: `return runs.run('main', {agent, task})`.

`runs.all` returns a **positional array** of results — read them by index
(`reviews[i].output`), not by the `key` you assigned to each child. Prefer the
plain `subagent` tool over `subagent_gate`; the gate variant's contact
validation rejected the built-in `reviewer` and is unreliable for repo reviews.

## Agent skills

### Issue tracker

Issues are tracked as GitHub issues via the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Five canonical triage roles mapped to their label strings. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context layout: one `CONTEXT.md` + `docs/adr/` at the repo root. See `docs/agents/domain.md`.
