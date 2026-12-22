envelope_version=1
sender_type=plan
sender_id=rb-cl-47-task-diff-record
epic=pm-mcp-core-closure
kind=landing
created=2026-12-22T21:27:58Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-47-task-diff-record
epic=pm-mcp-core-closure
pr=#1169
merge_state=merged
cleanup_owed=false
deliverables_total=6
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-fable-5-2
effort=unknown
plugin_version=0.1.2311
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=5
review_body_findings_handled=5
sonar_open_new_issues=0
```

# Landing PLAN-CL-47: the task diff record

Merged: pm-mcp-core #1169 as `1b7a4615d` (2026-12-22 21:23 UTC, merge queue), final head `8d14c4f6d`.
Documentation: plan-marshall-documentation #280 as `8e18e3b84` (the link to the deleted `PM-WATCH-STORE-11`).
Worktree removed, branch pruned locally and on the remote, main checkout at `origin/main`.

## Standing rules

Revision s5 (2026-12-17). Rules of the spec: R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R19, R20.
The run was `/land-spec` with no effort named. Executor 0.1.2311; at the end `executor-skew` answered `skew` with lane
0.1.2312 (last number, distance 1); at setup it answered `match`.

## Deliverables

All in #1169.

1. Snapshot and paths changed since the previous task: done. `TaskSnapshot`, `TaskSnapshotCapture`,
   `WorktreeGitRead.contentDigests`, `snapshot {start,end}` in the task record and its schema.
2. Non-empty diff and boundary check: done. `TaskBoundaryCheck`, `ProtectedDiffAcceptance`; refusal
   `footprint_violation`, empty diff `invalid_link_args`/`empty_diff`.
3. Independent re-run of the declared verification: done against a double. `TaskSubmitVerification`, primitive
   `build.verify-task`. "Another verb" is met by form.
4. Task diff record in the accepting transaction and `change_attribution`: done. `PlanTaskWriter.complete`,
   `ChangeLedgerRecord.taskDiff`, `ChangeAttribution`; one `ScopeTransaction` (task, ledger, references).
5. Unplanned changes with provenance: **partly**. `UnplannedChanges` stages the set with its task; the round
   provenance is not built, because PLAN-CL-85 (the `remediation` member of the ledger row) has not landed.
6. Protected-path matcher (leftovers of PLAN-CL-53): done. A protected directory's own path, lexical normalisation,
   both readings of a backslash; `FootprintBoundary` facts and tests.

Met by form or against doubles only, as the pull request body says: the red state of D1 to D5 is a compile failure,
not a failing run id; D6 has failing runs (`bcc206b0`, `9b318973`). The adapter of `WorktreeGitRead` with
`contentDigests`, the wiring of `SubprocessJobRunner` and the `PrimitiveJobs` mapping are owed to plan-marshall-mcp.
The start snapshot has no production caller; sequencing is the caller's.

## Hypotheses

- "The accepting transaction can append the ledger row and the status change atomically through the existing
  scope-store lock": CONFIRMED. `ChangeLedger.append(ScopeTransaction, row)` (`ChangeLedger.java:64`) and the task
  record's `transaction.replace` stage into one `ScopeTransaction`.
- Premise corrected: PLAN-CL-85 was taken as landed for the round provenance; it is not
  (`change-ledger-record.schema.json` has no `remediation` member).

## Findings

- sonar_open_issues: 0 (issues and hotspots, read at the final head `8d14c4f6d`, `count_status: confirmed`).
  Quality gate OK, 96.3 % coverage on new code. Three findings on the way, all fixed, none dismissed: `java:S1192`
  and `java:S2789` (`703d641d5`), `java:S8491` (`4c3e10d48`).
- Gates at `8d14c4f6d`: `verify -Ppre-commit` (job `f62bf1c0`), `verify` (`ac0744f8`), `verify -Pcoverage`
  (`e371061c`), `verify -Pintegration-tests -pl pm-core -am` (21 tests) green; all pull request checks green; the
  merge-group run 51171211127 green.
- Review: CodeRabbit reviewed `703d641d5`: 4 inline threads, all answered and resolved; 5 findings in the review
  body, all answered in a comment. `review-gate` counted 0 body findings (it parsed none); my count is 5.
- Upstream: `de.cuioss:git-core` `0.1.0-SNAPSHOT` build 63 (2026-12-22 16:23 UTC) serves a working repository's git
  directory in `readFile` itself. `JGitOperationsTreeTest.largeBlobOnTheCommonDirectoryIsRefused` failed with it in
  CI at `ea7df93f9`. Fixed here in `40af01a3a` (the test expects the library's detail; the refusal no longer names
  the path). `readFileOfWorkingRepository` in `JGitOperations` is now reached only when the library answers
  `NOT_A_REPOSITORY`; whether it is dead code is not examined.
- CI failed twice on Maven Central answering 429 for the parent POM; a rerun and a later push passed.

## Decisions taken without asking

- Snapshot `{start,end}` of `TaskSnapshot` (`measured|unavailable`); the previous task is the one with the latest end
  snapshot; an unavailable snapshot completes the task with no row and attribution `unavailable`.
- Read-only profile is `verification`. Re-run: primitive `build.verify-task`, state `envelope.task.active`,
  arguments `verb`, `verb_2`…; judged over `ChangeLedgerRecord.Outcome`.
- Transaction order task, ledger, references. A removed task keeps its end snapshot. `TaskProtocol.java` untouched.
- `PM-WATCH-STORE-11` deleted, `PM-WATCH-PHASE-14` kept; `doc/plans/task-diff-record.adoc` deleted, index row `done`.
- `PathConfinement` classified "name too long" from the operating system's message, which failed on a host in
  another language; fixed in its own commit, needed for a green gate.
- Rewrites of the pre-commit gate in files of other plans: four commits of their own.
- Review fixes in `8666084bd`: `settle` knows the boundary verdict, the empty-diff refusal, a blank file name,
  `verification_command_invalid`, both readings of a backslash, over-long names counted per name.
- `main` was merged in four times; the last two merges (a skill file, then documents) each got a full gate round,
  as gate 6 is written.
- Commits no reviewer saw: `8666084bd`, `dd46f5029`, `ea7df93f9`, `40af01a3a`, `4c3e10d48` and the last three
  merges of `main`. The pull request carries `skip-bot-review` from `40af01a3a` on, by the operator's word.
- The documentation repository has no CI and no review bot; #280 was merged by squash after its link check
  (`BROKEN LINKS 0`, no undefined identifier) against `main` of the sibling repositories.

## Questions asked

- One: how to handle the test that the upstream snapshot broke. The operator chose to expect the library's refusal
  text, in its own commit in #1169, and to label the pull request `skip-bot-review`.

## Residue

- Round provenance of the unplanned changes (D5), after PLAN-CL-85.
- A restoration that a commit records in a later task's interval is attributed to that task (ADR core-store 145,
  known limit); it needs a read of the base revision (PLAN-CL-49).
- Two breach-kind enums: `TaskBoundaryCheck.Kind` and `FootprintBoundary.Kind`.
- An older reader refuses a task record that carries `snapshot` (format version stays 1, pre-1.0, by the spec).
- Untested path forms in `ProtectedPaths`: NTFS and HFS aliases, a drive prefix, a leading `/`.
- Open points of the deleted package file: the order of the own-call check and the granularity of `site`
  (PLAN-CL-48); `change_attribution` has no consumer yet.
- ADRs provider-git 018, 019 and 020 still describe the cache read of a working repository's git directory as an
  upstream request; upstream has delivered it. The fallback in `JGitOperations` may be removable.
- Expected surface not touched: `TaskProtocol.java`, `ChangeLedgerTest.java`, `workflow-task.adoc`.
- My mistake: a `git reset --soft origin/main` after `main` had moved; the branch was rebuilt on `69b8833f4` and
  `main` merged in. No work was lost.
- Runbook: the Javadoc left dangling by a method inserted below it (`java:S8491`) reached Sonar after the review;
  gate 6 makes a documents-only move of `main` cost a full gate round (about 30 minutes each, twice here).
