envelope_version=1
sender_type=plan
sender_id=rb-cl-118-a-role-that-stays-shut-and-an-epic-nobody-can-adopt
epic=pm-mcp-core-closure
kind=landing
created=2026-12-29T16:34:58Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-118-a-role-that-stays-shut-and-an-epic-nobody-can-adopt
epic=pm-mcp-core-closure
pr=#1334
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2350
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=9
review_body_findings_handled=9
sonar_open_new_issues=0
```

# Landing: PLAN-CL-118, a role that stays shut and an epic nobody can adopt

## Standing rules

Revision s6 (2026-12-22). Rules R02, R05, R06, R07, R08, R10, R11, R12, R13, R14, R15, R18, R19, R20, R24. Executor
0.1.2350, lane 0.1.2358 (a distance of 8, allowed).

## Deliverables

All five are met, in one pull request: #1334, merged as `1502f4716` (84 files). A second pull request, #1337
(`9e1cd2592`), repaired `main` before it; it is no part of the plan (see Questions asked).

1. The supervision pass tells the start-failure guard once of every worker that ended before its first call. The third
   holds the role and closes its queued tasks; a dead probe restarts the backoff; an owed close is made good after it.
   `PM-WATCH-DISP-81` is closed. Red before: 12 of 14 tests of the new classes.
2. The listing of worktrees reads `core.bare` in `config.worktree` of the common directory too; a file that cannot be
   read fails the listing. `WORKTREE_LOCKED` is asked again behind the first removal. Red before: 7 tests.
3. `settleTerminal` behind a tombstone answers empty. A deletion that failed or stopped is due again at the next job, for
   a plan and an epic, until its tombstone stands alone. An epic with its mark alone is adoptable: State Catalogue 09,
   ADR `workflow-epic/013` and the owed row say it, because no predicate for it is in this repository. Red before: 8.
4. Each offer of a disabled chat carries the detail beside the closed reason; both rows are in `owed-outside.adoc`. Red
   before: 18 tests.
5. An entry without a key no longer closes a catalogue file; an unknown record is refused `target_not_found`; a refused
   conflict carries the revision; a path that holds no regular file is refused before anything is staged; the machine
   configuration reads the providers under `locks/catalogues.lock`. `PM-WATCH-STORE-66` is closed. Red before: 27 tests
   of `pm-core`, 14 of `pm-runtime`.

The runs on `main` for the merge commit are green: Maven Build with the deploy of the `SNAPSHOT`, Integration Tests and
Scorecard. The worktree and the branch are removed; the main checkout is on `main` at `4b2c0ac2b` (#1333 followed
directly).

## Hypotheses

- "The git library in use does not read `core.bare` from `config.worktree`": confirmed by the failing test.
- "This repository holds a predicate for the adoption of an epic": refuted; the rule is the State Catalogue's and the
  assembly's.

## Findings

- `sonar_open_issues`: 0 open at the merged head `4361f1372`, quality gate OK, coverage of the new code 96.2 %. The first
  analysis listed 5 (`java:S3776`, `java:S3358`, 3 of `java:S6878`), all fixed, none dismissed.
- Builds: `verify -Ppre-commit,coverage` green with nothing rewritten, 32,112 tests; `verify -Pintegration-tests` of
  `pm-core` and `pm-runtime` green, 61 tests. Both
  ran in a second worktree with the same tree as the merged head.
- Review before the pull request by two fresh agents (code, security), both of which read the fixes again; a third fresh
  agent read the fixes of the CodeRabbit review. No blocker remained.
- CodeRabbit, one review, of `fa29f5d25`: 7 threads and 9 findings in the body. 14 of the 16 are fixed, 2 are kept with a
  reason: `settleTerminal` reports nothing behind a tombstone (the spec decides it), and the member lists of the worker
  guide stay beside their explanations. My count of the body findings and that of `review-gate` agree.
- Sourcery reviewed nothing: its allowance is used up.

## Decisions taken without asking

- Start failures: a worker silent before its first call counts, a lost one too (its registration ends `START_FAILED`).
  An instructed end before the first call counts nothing and declines the probe. A count that throws is not repeated;
  unknown faults are passed on after end and close. The audit line follows the count. A new refusal `task_closing`
  declines a start for a task whose close was decided. An interrupted or put-off close stays owed.
- `config.worktree` is read only with `extensions.worktreeConfig`, as git does.
- Deletion: the status goes last behind the tombstone; an unfinished deletion is due until the tombstone stands alone.
- Chat: `RoleState.of` is replaced by `RoutedRole.of` with the detail; the start guards have detail texts of their own; the
  refusal of `chat.open` has the fact `detail`; the refused turn is unchanged.
- Catalogue: the store of the machine configuration, not its codec, takes `catalogues` and settles; the codec loads
  under it. A conflict is answered before `target_not_found`. A staged pair whose target is occupied is kept and
  completed later; meanwhile the file is verified with the sidecar that waits. A linked level file is refused on read. A
  staging that cannot be read or deleted fails the read (ADR `core-catalogue/007`, `runtime-config/015`).
- Commits CodeRabbit did not see: `48b2ea20a`, `fba99dee7`, `17ca39b13`, `917d0c96e`, `06c93f398`, `3c1259742`, and the
  merges of `main` `da7da6df9`, `f346969d2`, `c01c4b5cf`, `4361f1372`. Its review counts as complete after the handling.
- Changed beyond the Expected Surface (R19). Deliverable 4: `state-catalogue.adoc`, `ChatRouting`,
  `workflow-primitive.adoc`, ADR `workflow-model/005`, the builder exceptions of `pm-workflow`, `doc/plans/README.adoc`.
  Deliverable 5: `ProviderCatalogue`, `CatalogueLoaderTest`, the guide of `runtime-config`, ADR `runtime-config/015`,
  `doc/ImplementationWatch.adoc`, `WorkerStartRefusal`, ADR `workflow-epic/019`, and in text only `ConfigFileKindPinTest`,
  `UnenforcedEgressAcceptance`, ADR `core-config/019`, `workflow-plan.adoc`.

## Questions asked

- #1335, a pull request with documentation only, broke `main`: Store Schemas 05 names the wait reasons `condition_hold`
  and `stalled`, which the code did not have. The user chose to add both to the code in a pull request of its own, before
  this one, and gave the word for the merge of #1337.

## Residue

- Of #1337: `plan-marshall-mcp` has to wire the part that records stalls; until then a stall is recorded only when a plan
  is cancelled from the stall itself (`owed-outside.adoc`). A stall that no read saw has no row (ADR `core-store/178`).
- The reason of a level file that cannot be read holds an absolute path; this is older than the plan.
- The refusal of an occupied path does not name a stopped write that waits.
- A finished close can be noted again, which costs one call on a closed task. A start that already waits can bring a
  worker for a task whose close has just finished.
- The fix of one security finding is proved by reading, not by a test of its own.
- A load without a lock could read a file as tampered while a write runs; no caller in this repository does that.
- A report can be lost in the window after a complete deletion; this predates the plan.
- Runbook: pull requests with documentation only skip the tests and broke `main` twice during this run (#1328, repaired
  by #1331; #1335, repaired by #1337). Each cost a round of all gates and several hours.
- Runbook: a second worktree with the state after the next merge let that merge be gated ahead.
