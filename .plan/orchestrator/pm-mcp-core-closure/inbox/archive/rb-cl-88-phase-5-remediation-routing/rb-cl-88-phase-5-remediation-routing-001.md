envelope_version=1
sender_type=plan
sender_id=rb-cl-88-phase-5-remediation-routing
epic=pm-mcp-core-closure
kind=landing
created=2026-12-25T17:14:47Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-88-phase-5-remediation-routing
epic=pm-mcp-core-closure
pr=#1240
merge_state=merged
cleanup_owed=false
deliverables_total=8
deliverables_done=8
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=2
review_body_findings_handled=2
sonar_open_new_issues=0
```

# PLAN-CL-88: Phase 5 remediation routing

Merged through the merge queue as `191407f81` (PR #1240, head `8329ae4b3`, 98 files).

## Standing rules

Revision s6 (2026-12-22): R02, R05, R06, R07, R08, R10, R11, R12, R14, R15, R18, R19, R20, R24.

R10: the classes of deliverables 1 to 4 did not exist at the merge base. Failing runs on the unfixed code: deliverables 5 and 7 log
`292dfb5b…` (15 of 21 gathering tests, 5 of 6 failure classes, 2 added-lines tests), deliverable 8 log `873a4fdb…` (12 of
13), the engine step `5d684b1a…` (2 of 7), the review fixes `maven-2026-12-25-133659.log` (4 tests).

## Deliverables

All eight are in PR #1240. With a choice the spec left open:

- **2.** One allocation is one deliverable chain and one envelope. The caller hands in skills, commands and the carrying
  deliverable, and stores the envelope id in the allocating transaction.
- **4.** An earlier commit is recognised by `HEAD` before the call carrying the call's message. Its rows are owed whatever
  the repeated call ends with, a step-out included. `PM-WATCH-STORE-48` is narrowed to `finalize.reenter-execute`, not
  deleted: nothing here writes the cause `finalize`.
- **6.** `MergeDecisionOutcome` stays and ADR 026 is amended; the duplicate `BudgetOutcome` is removed. `PM-WATCH-DSL-31`
  stays deleted, its guard is covered by tests.
- **8.** Schema validity of a gap record is shown in two steps, because `pm-workflow` has no validator and no dependency
  was added.

Packages: the finished first task of `remediation-units` and of `re-planning` is removed. `phase-sub-workflows` has no
open task (see Residue).

## Hypotheses

- The commit decision is one function with the message mode as input: confirmed, `ChainTailCommit.java:211`. Its
  `deliverableId` is now absent for an interactive commit that belongs to no deliverable.
- The task writer offers a batch in one transaction: confirmed, `PlanTaskWriter.java:56`, used at
  `AllocateRemediation.java:162`; the envelope is a member of the task.
- `execute.route-build-cause` admits `deliverable` and `sweep` only: confirmed, `RouteBuildCause.java:36`. Another cause is
  refused with `guard_indeterminate` and stays set.

## Findings

- `sonar_open_issues`: 0 at the final head, quality gate OK, new coverage 95.8 %. Five findings on the way (3 of S5778,
  2 of S1192), fixed.
- CodeRabbit: 9 inline findings, 2 of them major, all fixed. The end of a fix chain was read from the order of the plan
  and missed beside an unfinished task of the deliverable; a step-out lost the ledger rows of an unrecorded earlier commit.
- Two findings in its review body are answered without a code change. `review-gate` counted 0 of them.
  1. The operator's acceptance of a credential-shaped line holds when only the secret on that line changes. This follows
     from deliverable 7 ("the same digest in every key") and is stated in ADR `workflow-finalize/013`. **To decide by the
     epic.**
  2. The reader refuses failure envelopes with kinds the schema never listed: pre-1.0, no shims.
- Sourcery refused the size of the change.

## Decisions taken without asking

- Surface beyond the spec: `MarkersStep` (the same raw-line digest), `WorkflowStatusStore` and `WorkflowEngine` (an engine
  write kept no gap a primitive had staged), `PlanTaskRecord`, `TaskDerivation`, `RevisionGuards`, `DecisionLog` and
  `ChatReadBack` (task numbers without an upper limit, identifiers with ASCII digits in every locale).
- `remediation_cause` stays set after `exhausted` and `stepped_out` until the next entry. The schema description ("in
  flight") stays byte-stable; Store Schemas 02 says it.
- CodeRabbit reviewed `14e681230`. No reviewer saw the commits after it: the review fixes, three merges of `main`, the
  Sonar fix and the package documents.
- Executor 0.1.2311, lane 0.1.2316.

## Questions asked

One, at 15:45 UTC on 2026-12-25. Every build had failed since 15:20, in the merge queue too: `git-core` `0.1.0-SNAPSHOT`
build 79 no longer accepts a directory below a repository's root, and `GitWithheldFiles` passed one. The user answered "fix
it". PR #1248 was made and reviewed, and closed unmerged when PR #1241 merged the same repair first.

## Residue

- `doc/plans/phase-sub-workflows.adoc` is to be deleted and its index row set to `done`, together with the links to it in
  the ADRs `workflow-ast/005`, `workflow-plan/030` and `workflow-plan/031` (`AdrLinkTargetsTest` fails otherwise). It
  would have made this pull request 102 files.
- `GitWithheldFilesTest` has no test for a linked worktree below a project root that lies below its repository's root.
  PR #1248 had one (`e38450c62`, `listsWorktreesBelowAFurtherRoot`).
- A `SNAPSHOT` of an outside library can stop every branch and the merge queue at once (ADR `provider-git/017`).
- The callers in `plan-marshall-mcp` are registered in `owed-outside.adoc`.
