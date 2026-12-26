envelope_version=1
sender_type=plan
sender_id=rb-cl-107-leftovers-of-the-execute-and-speech-landings
epic=pm-mcp-core-closure
kind=landing
created=2026-12-26T10:40:28Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-107-leftovers-of-the-execute-and-speech-landings
epic=pm-mcp-core-closure
pr=#1243
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2326
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=13
review_body_findings_handled=13
sonar_open_new_issues=0
```

## Standing rules

Read completely at revision s6 (2026-12-22). Applied: R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R18, R19, R20, R24. R13 does not apply. The spec names Fable as the model; the run was started on `claude-opus-5-6`. The call named no effort; the operator set it to high near the end. The executor was 0.1.2311 and the lane 0.1.2316 at the start; the plugin is 0.1.2326 at the landing.

## Deliverables

One pull request, #1243, merged as d662d87ad. The tree of the merge commit is that of the verified head c3b1bff42.

1. An empty sweep is `all_green` only on a scope decision that builds nothing and leaves no path unclaimed (ADR `workflow-plan/042`).
2. An unclaimed path that no longer differs from the base holds no deliverable; one whose state cannot be read still counts (ADR `workflow-plan/042`, the bypass in `workflow-plan/044`).
3. Clearing the start-failure guard and a refused start cannot stop each other; a close that throws is made good by the next caller (ADR `runtime-worker/042`).
4. Secret files in submodules, untracked clones and linked worktrees below a root are listed; a vanished directory fails nothing; a failed listing is a counted start failure (ADR `provider-git/025`).
5. The length of the log at the hand-over separates two tasks (new ADR `runtime-worker/044`); a succeeded speech job with an error text for an unreadable recording is `transcription_failed`.

Every case of "Done when" was seen failing before its fix, except the controls. Builds at c3b1bff42: `verify -Ppre-commit` 28994 tests with nothing rewritten, `verify -Pcoverage` 28994, integration tests of `pm-core` 21 and `pm-runtime` 61, all green.

Owed by the assembly `plan-marshall-mcp`: four rows in `doc/plans/owed-outside.adoc` (the scope decision handed to the sweep; the paths that differ from the base; a prunable worktree in the adapter of `PlanWorktrees`; `stillHeld` asked in the queue transaction). Until they are wired, deliverables 1 to 3 have no effect in the daemon where they depend on them.

## Hypotheses

- JGit answers `GITLINK` for a directory with its own `.git`: CONFIRMED by `GitWithheldFilesTest.listsAnUntrackedClone` and `listsASubmodule`.
- `whisper-cli` ends with 0 on an unreadable recording: CONFIRMED in its source (`examples/cli/cli.cpp`) up to v1.9.4; from v1.9.5 it ends with 11.

## Findings

- R18: `sonar_open_issues` 0, no hotspot, quality gate OK, 94.8 % coverage of new code. Three findings of the first analysis were fixed; none was dismissed.
- CodeRabbit reviewed 54201631c, 56fe3e8cb and c9c598aad: 13 inline threads, all resolved, and 13 findings in the review bodies, all answered. Eleven were settled in code or text. Two were not changed, and CodeRabbit's summary still lists both as minor:
  - The listing reads the metadata of a nested repository where its `.git` pointer leads, also outside the project roots, as git does. It answers paths within the checkout only.
  - A nested checkout that cannot be read can hold a role. The plan asks that a failed listing counts.
- Six of the body findings, all of the first review, were overlooked in this run until `review-gate` counted 13 against an own count of 7. They were fixed in 20826fe04, or settled by d5cc9abec, before the merge.
- One read-only agent review before the pull request and one of the reworked hand-over; their findings were fixed, except the fault named first under Decisions.
- Sourcery reviewed nothing: its monthly quota was used up.

## Decisions taken without asking

- A fault outside the documented store failures in `closeUnavailable` still replaces the result of the start; the rules forbid the wide `catch`. The mark stays, so the close is made good.
- An unreadable speech error output fails the transcription also when a text was printed.
- Lines in doubt at a hand-over go to no task and are counted in a log record (`PM_RUNTIME-178`), not in a journal entry.
- What a worker writes after its submission stays with the closed task until its attempt closes; start-up lines go to the first task.
- A refused start of a `zero_tool` role is reported and never counted: such a worker makes no call that could clear the guard.
- A nested repository that JGit cannot read fails the listing.
- `anUnreadableTailKeepsTheAttemptOpen` was changed: its rule changed with deliverable 5.
- Renumbered in merges of `main`: ADR `runtime-worker/043` to 044, and the log records to `PM_RUNTIME-177` (tasks not closed) and `PM_RUNTIME-178` (lines of no task).
- No CodeRabbit review covers the commits after c9c598aad: d5cc9abec (its two inline fixes were confirmed in the threads), 20826fe04, the two commits that mark nullable test fields, and the merges of `main`.

## Questions asked

None.

## Residue

- `WorkerSupervisorStartTest.generationWithEndpointsStartsAndStopsProxy` failed once on c3b1bff42 (job f2bd30da: 1 of 7946) and passed in every later run of that head. It connects to the proxy's port after the close and expects a refusal; the connection succeeded. The test and the proxy are not from this plan. The likely cause is that the freed ephemeral port was in use again; that was not proven.
- The `SNAPSHOT` of `git-core` published on 2026-12-25 at 15:18Z broke the listing below a repository's root. Fixed here and on `main` by #1241.
- Runbook: the branch took 14 merges of `main`, and nearly each one cost another round of builds. Log-record identifiers clashed twice; the first clash merged without a conflict. Counting the body findings by hand missed six.
