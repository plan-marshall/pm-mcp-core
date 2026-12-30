envelope_version=1
sender_type=plan
sender_id=rb-cl-120-a-new-tree-a-short-disk-and-a-process-that-stays
epic=pm-mcp-core-closure
kind=landing
created=2026-12-30T15:57:32Z

```landing-facts
schema=landing-facts/1
plan_id=rb-cl-120-a-new-tree-a-short-disk-and-a-process-that-stays
epic=pm-mcp-core-closure
pr=#1365
merge_state=merged
cleanup_owed=false
deliverables_total=5
deliverables_done=5
total_tokens=unknown
harness=claude
model=claude-opus-5-6
effort=not-named
plugin_version=0.1.2361
steps=setup:done,implement:done,build-gate:done,self-review:clear,pr:done,reviews:done,merge:done
unresolved_review_threads=0
review_body_findings_total=1
review_body_findings_handled=1
sonar_open_new_issues=0
```

# Landing PLAN-CL-120: a new tree, a short disk and a process that stays

## Standing rules

Revision s6 (2026-12-22). Applied: R02 R05 R06 R07 R08 R10 R11 R12 R13 R14 R15 R18 R19 R20 R24.

## Deliverables

All five are on `main`, every "Done when" is met as written. Three pull requests, because of the limit of 100 files:

- #1351 (`dbc559af7`): deliverable 1 (bounded wait for a killed process, occupied trees), 2 (short disk), 3 (`prepare`). Deletes PM-WATCH-JOB-55, reduces PM-WATCH-EXT-51 to standalone packages and language servers.
- #1359 (`59d9b712a`): deliverable 4 (`tree_setup`).
- #1365 (`614279637`): deliverable 5 (planning tree, branch at `main_sha`). Narrows PM-WATCH-FS-7 to the readers of the tree and `sync-baseline`.

The spec settled a cut after deliverable 3; the further cut after 4 followed from the file limit.

ADRs: runtime-job/042 to 047, runtime-start/038, core-config/020, core-build/025, core-store/180 and 181, workflow-execute/003.

`prepare` is built for the package at the root only: `build.package_templates` was not on `main` at Setup 1. The part for standalone packages stays with the plan of the epic `pm-mcp-core-architecture`.

The row of the package `worktree-build-and-wait-gaps` stays `open` (PLAN-CL-121).

## Hypotheses

- A removal of a worktree names the tree in its arguments: CONFIRMED, `SubprocessJobRunner` (`worktreeTargets`, `positionals`; base `:889`). A form that cannot be placed is refused while a tree of the project is occupied.
- A record left `queued` by a held job is settled by the recovery like one of a drain: CONFIRMED, `JobRecoveryStep.java:412`.

## Findings

- `sonar_open_issues`: 0 at the merge head of each pull request, quality gate OK each time (coverage of new code 94.1 %, 91.8 %, 97.3 %). Found and fixed on the way: 6 in #1351, 7 in #1359, 1 in #1365. None dismissed. A read after the merge answers `undecidable`; the counts are those measured before it.
- CodeRabbit: 21 threads in #1351, 20 in #1359, 5 in #1365, all answered and resolved; four of #1359 were kept as they are with a reason. One body finding (#1359), handled in `60de3369b`.
- Sourcery (optional) refused #1351 and #1359 for their size and #1365 for its monthly quota.
- Final gates `verify -Ppre-commit,coverage`: 32,377 tests (#1351), 33,383 (#1359), 33,433 (#1365), no failure, nothing rewritten. Integration tests at the last head: `pm-core` 24, `pm-runtime` 66.
- Failing first, at the merge base or with the guard off: D1 4 of 11, D2 9 of 103, D3 14 of 15, D4 6 of 114, D5 15 of 114. The fixes of the reviews were seen failing first as well; the figures are in the bodies of the pull requests.

## Decisions taken without asking

- The runner holds one queue for the short disk and for `prepare`; the sweep has a step of its own for the short disk.
- A worker or a probe refused for an occupied tree leaves no record; the next pass asks again.
- After a failed `tree_setup` a tree that may hold somebody's work is set aside in `.marshall/local/set-aside/` and not deleted. Nothing deletes it later but a person.
- The decision about the planning tree never reads the checkout. `base_not_fetched` goes into the `facts` of the status, and the fetch runs before the plan is locked.
- No attribution lines in commits and pull requests: the session forbids them.
- Executor behind the lane in the last number only: 0.1.2350 against 0.1.2360 at the start, 0.1.2361 against 0.1.2365 at the end.
- #1365 was opened before its long gate build, because #1361 was to merge first; the final gate ran after that merge.
- One rerun was used: run 52707561709 of #1359 (cause under Residue).
- Commits no full review saw: `958acf41b`, `6a587f8c9`, `f80d3ac8a`, `ae7856772` (#1351); `5564464bd` (its three fixes were confirmed in the threads) and the merge `f9ee56f0d` (#1359); `1623845d9` (its five fixes were marked as addressed in the threads), the rewrites of the gate and the merges `6765a1a08` and `bc56b6cbf` (#1365).

Deviations from the process: the trace matrix was written after the code of deliverables 1 to 4. Once I edited the plan worktree while my gate build ran in it; that result was discarded and the gate run again.

## Questions asked

None.

## Residue

The runs of the merge commits on `main` are green, the deploy of the `SNAPSHOT` included.

Outside the change:

- `BuildLogBoundsTest.boundsTheUnparsedEvidenceCopyOfALogAtTheCap` (`pm-core`) fails for some seeds (`-7556836886647963709`: 49 lines instead of 50; the session of #1361 met 48 with `-146769884484215078`). Cause: long random lines reach the 4096 byte cap of the excerpt before the fiftieth line. It cost #1359 a rerun and dropped #1361 from the merge queue once. Not repaired.
- Tests that failed or ran long under load only: `HostileMarkdownTest.manyOpenScopes` (limit of 5 s), `parserReceivesTheCutFact`, `ArchitectureQueriesImpactDriftTest` (bound of 3 s).

Limits of deliverables 1 to 3:

- Occupied trees are held in memory; ADR runtime-job/042 says what a restart loses.
- A held job on a disk that does not answer holds up the other held jobs until it answers.
- A job a pass is looking at when a drain ends the process keeps its `queued` record for the recovery. A `startWorker` that throws before its record is written leaves its launch files.
- A second cancel with the same cause after a failed recording is answered `true` again.
- On a file system without creation times the identity of a checkout rests on its inode; a checkout whose files were all written at the instant of its creation is prepared twice.
- Without a test of their own: the repeated look of a probe at an occupied tree, and the order of note and count in `OccupiedTrees`. That a drain outlasts the worst case is shown by the constants only.

Limits of deliverable 4:

- An edit made while the script or `prepare` runs, while the runtime is down, or in the few milliseconds after the end goes with the tree. Files put into a tree with the lock `initializing` are deleted unchecked.
- A git operation under way, an `index.lock` or an initialised submodule answers `tree_not_renewed`.
- A clock set back after the script and past its end again is not noticed. A `git worktree remove` or `move` right before a renewal, and a git job that names its tree by `--work-tree` or `--git-dir`, are not held off (reasoned, not run).
- An answer of the script above 16 MiB counts as none. The check by change time and the file names were not examined on macOS.

Limits of deliverable 5:

- A planning tree that cannot be removed is logged and left to the sweep. Until the assembly registers the sweep step, no planning tree is removed by the sweep.

Owed:

- To `plan-marshall-mcp`, in the rows of PLAN-CL-120 in `doc/plans/owed-outside.adoc`: among others the wiring of `DiskSpace` and `ShortDiskStep`, the adapters of `PlanWorktrees` and `BaseRefPort`, the call of the stamp in `init.classify`, the registration of the planning tree's sweep step.
- To the milestone exit: `prepare`, `tree_setup`, `disk_short` and the planning tree in the concept and user documentation.

What the runbook missed:

- `ci checks wait` and `ci checks status` answer `success` when only the review bots reported and no workflow ran, as on a conflict with `main`. The number of checks (2 instead of 22) shows it, and Sonar's `stale_analysis`.
