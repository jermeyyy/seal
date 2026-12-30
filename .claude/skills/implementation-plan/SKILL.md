---
name: implementation-plan
description: Seal implementation-plan format and delegation brief templates - plan structure saved in plans/, per-task model tier (developer-lite/developer/developer-pro), acceptance criteria, verification commands, status tracking, and the self-contained task brief used when delegating to worker agents. Use when writing or executing a plan.
---

# Implementation plans and delegation briefs

## Plan file

Save as `plans/NN-<kebab-slug>.md`, using the next free number (start at `01`). Reference README sections,
CHANGELOG versions and earlier plans instead of copying them.

```markdown
# Plan NN: <Feature / refactoring name>

## Overview
<2–4 sentences: what and why; link to README sections, issues or PRs>

## Requirements (validated with user)
- <requirement>   ← each one confirmed in HITL
## Out of scope
- <explicit exclusions>

## Technical approach
<decisions + rationale; options rejected and why; affected modules>

## Public API impact
- New/changed public declarations and changed defaults
- Compatibility: source/binary compatible? breaking → migration notes for CHANGELOG
- Docs to update: README, site pages

## Phases and tasks

### Phase 1: <name>  — exit criteria: <observable outcome>
#### 1.1 <task title>
- **Tier:** developer-lite | developer | developer-pro (developer-pro needs a one-line reason why medium-effort `developer` isn't enough)
- **Files:** `path/A.kt` (modify), `path/B.kt` (new)   ← the file-ownership set; parallel tasks must not overlap
- **Pattern to copy:** `path/Example.kt`
- **Depends on:** — | 1.x
- **Parallel:** wave A | after 1.x | worktree (why)
- **Acceptance criteria:**
  - [ ] <behaviour>
  - [ ] Tests: <what is covered>
- **Verify:** `.claude/scripts/gradlew-serial :seal-core:jvmTest` (+ iOS/wasmJs compile, demo build as needed)

### Phase 2: …

## Verification at phase end
- reviewer on phase diff; docs-writer for docs/CHANGELOG when public behaviour changed; manual steps for the user where a device or a live server is needed

## Risks & mitigations
- <risk> → <mitigation>

## Open questions
- <question> (owner)

## Status
| Task | Tier | Status | Notes |
|---|---|---|---|
| 1.1 | developer-lite | todo/in progress/done/blocked | |

## Dispatch board
Phase 1 base: `<sha>`
| Wave | Task | Agent (tier) | Agent id | Isolation | Status | Started | Result |
|---|---|---|---|---|---|---|---|
| A | 1.1 | developer-lite (Sonnet) | <id> | shared | running/done/blocked/failed/stopped/awaiting-integration/merged | 14:05 | DONE · tests PASS |
```

Tier rules: see the architect's model-routing table. Documentation-only tasks go to `docs-writer`. Otherwise a task is `developer-lite` only if all of these hold:
≤3 files, one module, a concrete pattern to copy, and no open design decisions. A task is `developer-pro` only if it
meets the architect's `developer-pro` criteria (genuinely complex, or `developer` failed it twice); everything else is
`developer`.

### Planning for parallel execution

- Shape tasks so **file sets are disjoint**. Split by module or feature, not by layer across features.
- Group tasks into **waves**:
  - Wave A: producers (models, parsers, core API), independent leaf work.
  - Wave B: consumers (verification, policies, platform integrations, `seal-ktor`, demo).
  - Last: a small **wiring** task that owns the hotspot files (see the architect's list).
- No more than 3 code-writing tasks per wave run at the same time. Read-only exploration can fan out freely.
- Mark a task `worktree` only if it's risky or experimental, or has to overlap with a concurrent task. Worktrees
  start from the committed `HEAD` and need a cold build.

### Dispatch board rules

- The board is the **source of truth for worker status**. It survives context compaction and session restarts.
- Update it when you launch a worker, and on every notification (status, one-line result).
- Record the **agent id** returned at launch; you need it to resume, steer or stop that worker.
- After a session restart, treat every `running` row as unknown. Check it in `/tasks` if the
  id is still valid; otherwise mark it `stopped`, inspect `git status`/`git diff` for partial work, and re-dispatch.

## Task brief (send to a worker; it must stand on its own)

```
[TASK <plan#>.<task#>]: <one-line imperative goal>

Context:
- Why: <reason / user value>
- Fits into: <module, flow, related tasks already done>
- Public API: <exact signatures to add/change, or "no public API change">
- Decisions already made: <bullets; include rejected alternatives if relevant>
- Plan: plans/NN-<slug>.md §<task> (read it)

Files (you own ONLY these; other workers may be editing the repo concurrently):
- <path> – <change>
Pattern to copy: <path:line-range or symbol>
Skills to load: <kmp-testing | …>
Workspace: shared tree | isolated worktree (commit on your branch when done; report branch + SHA)

Acceptance criteria:
- [ ] <criterion>
- [ ] KDoc on new public API (if any)
- [ ] Verify: <exact gradlew-serial commands> pass

Constraints: no new dependencies; no unrelated refactors; no state-changing git in the shared tree; Gradle only
via .claude/scripts/gradlew-serial.
Return: the report format from your agent definition.
```

## Exploration brief (explorer)

```
[EXPLORE]: <topic>
Questions:
1. <specific question>
Scope: <dirs/modules>; ignore build/
Return: answers with path:line evidence + "Patterns to copy".
```

## Review brief (reviewer)

```
[REVIEW]: Phase <n> of plans/NN-<slug>.md
Diff: git diff <base-sha>   (or: uncommitted changes)
Focus: <risky areas, e.g. verification logic, input bounds, public API delta>
Return: verdict + findings in your report format.
```

## Docs brief (docs-writer)

```
[DOCS <plan#>.<task#>]: <what to document>
Change being documented: <summary + commit/diff or files>
Sources of truth: <code paths, KDoc, tests>
Files (you own ONLY these): docs/site/src/pages/Guides/<Page>/<Page>.tsx, CHANGELOG.md [Unreleased], README.md §<section>
Agreed structure: <sections/outline confirmed with the user, if any>
Verify: cd docs/site && npm run build && npm run lint
Return: your report format (incl. code/doc mismatches and visual-check URLs).
```
